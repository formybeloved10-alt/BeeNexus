// JNI-мост: Kotlin (com.eclipse.core.runtime.LuauNative) ↔ eclipse::run.
// Строки передаются байтами UTF-8: вывод Luau может содержать произвольные байты.
#include <jni.h>

#include <atomic>
#include <string>

#include "eclipse_runtime.h"

namespace {
std::atomic<bool> g_cancel{false};

std::string fromBytes(JNIEnv* env, jbyteArray arr) {
    if (arr == nullptr) return std::string();
    jsize n = env->GetArrayLength(arr);
    std::string s(static_cast<size_t>(n), '\0');
    if (n > 0) env->GetByteArrayRegion(arr, 0, n, reinterpret_cast<jbyte*>(&s[0]));
    return s;
}

jbyteArray toBytes(JNIEnv* env, const std::string& s) {
    jbyteArray arr = env->NewByteArray(static_cast<jsize>(s.size()));
    if (arr != nullptr && !s.empty())
        env->SetByteArrayRegion(arr, 0, static_cast<jsize>(s.size()), reinterpret_cast<const jbyte*>(s.data()));
    return arr;
}
}  // namespace

extern "C" {

JNIEXPORT jbyteArray JNICALL
Java_com_eclipse_core_runtime_LuauNative_compileCheck(JNIEnv* env, jobject, jbyteArray source, jbyteArray chunk) {
    std::string err = eclipse::compileCheck(fromBytes(env, source), fromBytes(env, chunk));
    return toBytes(env, err);
}

JNIEXPORT jstring JNICALL
Java_com_eclipse_core_runtime_LuauNative_version(JNIEnv* env, jobject) {
    return env->NewStringUTF(eclipse::luauVersion());
}

JNIEXPORT void JNICALL
Java_com_eclipse_core_runtime_LuauNative_cancel(JNIEnv*, jobject) {
    g_cancel.store(true);
}

JNIEXPORT jobject JNICALL
Java_com_eclipse_core_runtime_LuauNative_run(JNIEnv* env, jobject, jbyteArray source, jbyteArray chunk,
                                             jlong timeLimitMs, jlong memoryLimit, jint maxLines,
                                             jboolean allowOs, jboolean allowDebug, jboolean allowWait,
                                             jobject listener) {
    g_cancel.store(false);
    jclass listenerClass = env->GetObjectClass(listener);
    jmethodID onOutput = env->GetMethodID(listenerClass, "onOutput", "(I[B)V");

    eclipse::RunLimits limits;
    limits.timeLimitMs = static_cast<long>(timeLimitMs);
    limits.memoryLimitBytes = static_cast<size_t>(memoryLimit);
    limits.maxOutputLines = static_cast<size_t>(maxLines);
    eclipse::Permissions perms;
    perms.os = allowOs;
    perms.debug = allowDebug;
    perms.wait = allowWait;

    eclipse::OutputSink sink = [&](eclipse::OutputLevel level, const std::string& text) {
        jbyteArray bytes = toBytes(env, text);
        env->CallVoidMethod(listener, onOutput, static_cast<jint>(level), bytes);
        env->DeleteLocalRef(bytes);
        if (env->ExceptionCheck()) env->ExceptionClear();
    };

    eclipse::RunResult r = eclipse::run(fromBytes(env, source), fromBytes(env, chunk), limits, perms, sink, &g_cancel);

    jclass resultClass = env->FindClass("com/eclipse/core/runtime/NativeResult");
    jmethodID ctor = env->GetMethodID(resultClass, "<init>", "(I[BJJI)V");
    jbyteArray msg = toBytes(env, r.message);
    return env->NewObject(resultClass, ctor, static_cast<jint>(r.status), msg, static_cast<jlong>(r.elapsedMs),
                          static_cast<jlong>(r.peakMemory), static_cast<jint>(r.outputLines));
}

}  // extern "C"
