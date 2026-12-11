// ECLIPSE — изолированный рантайм Luau для локального выполнения скриптов.
// Скрипты выполняются только внутри приложения: никакой связи с Roblox или другими процессами.
#pragma once

#include <atomic>
#include <cstddef>
#include <functional>
#include <string>

namespace eclipse {

enum class OutputLevel : int { Info = 0, Warn = 1, Error = 2 };

enum class RunStatus : int {
    Ok = 0,
    RuntimeError = 1,
    Timeout = 2,
    Cancelled = 3,
    OutOfMemory = 4,
    CompileError = 5,
    OutputLimit = 6,
};

/** Разрешения скрипта: по умолчанию доступно только безопасное ядро языка. */
struct Permissions {
    bool os = true;      // os.time / os.clock / os.date
    bool debug = false;  // библиотека debug (traceback, info)
    bool wait = true;    // wait()/task.wait() — пауза, учитывается в лимите времени
};

struct RunLimits {
    long timeLimitMs = 5000;
    size_t memoryLimitBytes = 32u * 1024u * 1024u;
    size_t maxOutputLines = 5000;
};

struct RunResult {
    RunStatus status = RunStatus::Ok;
    std::string message;     // текст ошибки (если есть)
    long elapsedMs = 0;
    size_t peakMemory = 0;
    size_t outputLines = 0;
};

using OutputSink = std::function<void(OutputLevel, const std::string&)>;

/** Проверка синтаксиса: пустая строка — ошибок нет, иначе «:строка: сообщение». */
std::string compileCheck(const std::string& source, const std::string& chunkName);

/** Выполнить скрипт в новом изолированном состоянии. Блокирует поток до завершения. */
RunResult run(const std::string& source, const std::string& chunkName, const RunLimits& limits,
              const Permissions& permissions, const OutputSink& sink, std::atomic<bool>* cancel);

/** Версия встроенного Luau. */
const char* luauVersion();

}  // namespace eclipse
