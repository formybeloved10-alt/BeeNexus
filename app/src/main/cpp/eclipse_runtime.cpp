#include "eclipse_runtime.h"

#include "lua.h"
#include "luacode.h"
#include "lualib.h"

#include <chrono>
#include <cstdlib>
#include <cstring>
#include <thread>

namespace eclipse {
namespace {

using Clock = std::chrono::steady_clock;

enum class StopReason { None, Timeout, Cancelled, Memory, Output };

struct Context {
    const RunLimits* limits = nullptr;
    const OutputSink* sink = nullptr;
    std::atomic<bool>* cancel = nullptr;
    Clock::time_point deadline;
    size_t used = 0;
    size_t peak = 0;
    size_t outputLines = 0;
    bool memoryExceeded = false;
    StopReason reason = StopReason::None;
};

// Распределитель памяти с жёстким лимитом: при превышении возвращает nullptr — Luau сообщит «not enough memory».
void* limitedAlloc(void* ud, void* ptr, size_t osize, size_t nsize) {
    auto* ctx = static_cast<Context*>(ud);
    if (ptr == nullptr) osize = 0;
    if (nsize == 0) {
        free(ptr);
        ctx->used -= osize;
        return nullptr;
    }
    if (nsize > osize && ctx->used - osize + nsize > ctx->limits->memoryLimitBytes) {
        ctx->memoryExceeded = true;
        return nullptr;
    }
    void* p = realloc(ptr, nsize);
    if (p != nullptr) {
        ctx->used = ctx->used - osize + nsize;
        if (ctx->used > ctx->peak) ctx->peak = ctx->used;
    }
    return p;
}

Context* ctxOf(lua_State* L) { return static_cast<Context*>(lua_callbacks(L)->userdata); }

// Проверка лимитов: вызывается из прерываний VM и из wait().
void checkLimits(lua_State* L, Context* ctx) {
    if (ctx->cancel != nullptr && ctx->cancel->load(std::memory_order_relaxed)) {
        ctx->reason = StopReason::Cancelled;
        luaL_error(L, "выполнение остановлено пользователем");
    }
    if (Clock::now() > ctx->deadline) {
        ctx->reason = StopReason::Timeout;
        luaL_error(L, "превышен лимит времени (%ld мс)", ctx->limits->timeLimitMs);
    }
}

void onInterrupt(lua_State* L, int gc) {
    if (gc >= 0) return;  // сборка мусора — не точка остановки
    Context* ctx = ctxOf(L);
    if (ctx == nullptr) return;
    // Если причина уже установлена, продолжаем бросать ошибку, даже если скрипт перехватил её через pcall.
    if (ctx->reason == StopReason::Timeout || ctx->reason == StopReason::Cancelled) {
        luaL_error(L, ctx->reason == StopReason::Timeout ? "превышен лимит времени" : "выполнение остановлено пользователем");
    }
    checkLimits(L, ctx);
}

std::string joinArgs(lua_State* L) {
    int n = lua_gettop(L);
    std::string out;
    for (int i = 1; i <= n; ++i) {
        size_t len = 0;
        const char* s = luaL_tolstring(L, i, &len);
        if (i > 1) out += '\t';
        out.append(s, len);
        lua_pop(L, 1);
    }
    return out;
}

int emit(lua_State* L, OutputLevel level) {
    Context* ctx = ctxOf(L);
    std::string text = joinArgs(L);
    if (ctx == nullptr || ctx->sink == nullptr) return 0;
    ctx->outputLines++;
    if (ctx->outputLines > ctx->limits->maxOutputLines) {
        ctx->reason = StopReason::Output;
        luaL_error(L, "слишком много вывода (больше %d строк)", (int)ctx->limits->maxOutputLines);
    }
    (*ctx->sink)(level, text);
    return 0;
}

int l_print(lua_State* L) { return emit(L, OutputLevel::Info); }
int l_warn(lua_State* L) { return emit(L, OutputLevel::Warn); }

int l_wait(lua_State* L) {
    Context* ctx = ctxOf(L);
    double seconds = luaL_optnumber(L, 1, 0.03);
    if (seconds < 0) seconds = 0;
    auto start = Clock::now();
    auto until = start + std::chrono::microseconds((long long)(seconds * 1e6));
    while (Clock::now() < until) {
        checkLimits(L, ctx);
        std::this_thread::sleep_for(std::chrono::milliseconds(5));
    }
    checkLimits(L, ctx);
    double elapsed = std::chrono::duration<double>(Clock::now() - start).count();
    lua_pushnumber(L, elapsed);
    return 1;
}

int l_tick(lua_State* L) {
    auto now = std::chrono::system_clock::now().time_since_epoch();
    lua_pushnumber(L, std::chrono::duration<double>(now).count());
    return 1;
}

// Сообщение об ошибке + стек вызовов.
int errorHandler(lua_State* L) {
    const char* msg = lua_tostring(L, 1);
    std::string text = msg != nullptr ? msg : "ошибка без сообщения";
    const char* trace = lua_debugtrace(L);
    if (trace != nullptr && *trace != 0) {
        // Строку с самим обработчиком из стека убираем — она пользователю не нужна.
        std::string clean;
        const char* p = trace;
        while (*p) {
            const char* e = strchr(p, '\n');
            std::string line = e ? std::string(p, e - p) : std::string(p);
            if (line.find("errorHandler") == std::string::npos && !line.empty()) clean += line + "\n";
            if (!e) break;
            p = e + 1;
        }
        if (!clean.empty()) {
            text += "\nСтек вызовов:\n";
            text += clean;
        }
    }
    lua_pushlstring(L, text.data(), text.size());
    return 1;
}

std::string compileToBytecode(const std::string& source, bool& ok) {
    lua_CompileOptions options = {};
    options.optimizationLevel = 1;
    options.debugLevel = 1;
    size_t size = 0;
    char* bytecode = luau_compile(source.data(), source.size(), &options, &size);
    std::string out(bytecode, size);
    free(bytecode);
    ok = !(size > 0 && out[0] == 0);
    return out;
}

void removeGlobal(lua_State* L, const char* name) {
    lua_pushnil(L);
    lua_setglobal(L, name);
}

}  // namespace

const char* luauVersion() { return "0.700"; }

std::string compileCheck(const std::string& source, const std::string& chunkName) {
    bool ok = false;
    std::string bytecode = compileToBytecode(source, ok);
    if (ok) return std::string();
    // В байткоде ошибки: первый байт 0, дальше текст вида ":строка: сообщение".
    return bytecode.substr(1);
}

RunResult run(const std::string& source, const std::string& chunkName, const RunLimits& limits,
              const Permissions& permissions, const OutputSink& sink, std::atomic<bool>* cancel) {
    RunResult result;
    bool ok = false;
    std::string bytecode = compileToBytecode(source, ok);
    if (!ok) {
        result.status = RunStatus::CompileError;
        result.message = bytecode.substr(1);
        return result;
    }

    Context ctx;
    ctx.limits = &limits;
    ctx.sink = &sink;
    ctx.cancel = cancel;

    lua_State* L = lua_newstate(limitedAlloc, &ctx);
    if (L == nullptr) {
        result.status = RunStatus::OutOfMemory;
        result.message = "не хватает памяти для запуска рантайма";
        return result;
    }
    lua_callbacks(L)->userdata = &ctx;

    luaL_openlibs(L);
    if (!permissions.os) removeGlobal(L, "os");
    if (!permissions.debug) removeGlobal(L, "debug");

    lua_pushcfunction(L, l_print, "print");
    lua_setglobal(L, "print");
    lua_pushcfunction(L, l_warn, "warn");
    lua_setglobal(L, "warn");
    lua_pushcfunction(L, l_tick, "tick");
    lua_setglobal(L, "tick");
    if (permissions.wait) {
        lua_pushcfunction(L, l_wait, "wait");
        lua_setglobal(L, "wait");
        lua_createtable(L, 0, 1);
        lua_pushcfunction(L, l_wait, "wait");
        lua_setfield(L, -2, "wait");
        lua_setglobal(L, "task");
    }

    // Песочница: глобальные таблицы только для чтения, у скрипта своё окружение.
    luaL_sandbox(L);
    lua_State* T = lua_newthread(L);
    luaL_sandboxthread(T);

    std::string chunk = "=" + chunkName;
    if (luau_load(T, chunk.c_str(), bytecode.data(), bytecode.size(), 0) != 0) {
        result.status = RunStatus::CompileError;
        const char* m = lua_tostring(T, -1);
        result.message = m != nullptr ? m : "не удалось загрузить скрипт";
        lua_close(L);
        return result;
    }

    // Обработчик ошибок под функцией скрипта.
    lua_pushcfunction(T, errorHandler, "errorHandler");
    lua_insert(T, -2);

    auto start = Clock::now();
    ctx.deadline = start + std::chrono::milliseconds(limits.timeLimitMs);
    lua_callbacks(L)->interrupt = onInterrupt;

    int status = lua_pcall(T, 0, 0, 1);
    result.elapsedMs = (long)std::chrono::duration_cast<std::chrono::milliseconds>(Clock::now() - start).count();

    if (status != LUA_OK) {
        const char* m = lua_tostring(T, -1);
        result.message = m != nullptr ? m : "ошибка";
        if (ctx.reason == StopReason::Timeout) result.status = RunStatus::Timeout;
        else if (ctx.reason == StopReason::Cancelled) result.status = RunStatus::Cancelled;
        else if (ctx.reason == StopReason::Output) result.status = RunStatus::OutputLimit;
        else if (ctx.memoryExceeded || status == LUA_ERRMEM) result.status = RunStatus::OutOfMemory;
        else result.status = RunStatus::RuntimeError;
    }
    result.peakMemory = ctx.peak;
    result.outputLines = ctx.outputLines;
    lua_callbacks(L)->interrupt = nullptr;
    lua_close(L);
    return result;
}

}  // namespace eclipse
