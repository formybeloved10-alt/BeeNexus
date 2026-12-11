#!/bin/bash
# Smoke-тест ECLIPSE: запуск, обход экранов monkey, затем инструментальные тесты настоящей libeclipse.so.
# Gradle на эмуляторе не запускаем — ставим готовые APK и вызываем am instrument (меньше памяти на раннере).
set -x
PKG=com.eclipse.client
APK=app/build/outputs/apk/debug/app-debug.apk
TEST_APK=app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb install -r $APK
adb install -r $TEST_APK
echo "===== INSTRUMENTED RUNTIME TESTS ====="
timeout 300 adb shell am instrument -w -r com.eclipse.client.test/androidx.test.runner.AndroidJUnitRunner | tee /tmp/instr.txt | grep -E "INSTRUMENTATION_STATUS: (test|stack)=|INSTRUMENTATION_STATUS_CODE|OK \(|FAILURES|Tests run" | head -60
TEST_OK=0
grep -q "^OK (" /tmp/instr.txt && TEST_OK=1
adb logcat -c
(adb logcat -v time > /tmp/logcat.txt 2>&1 &)
timeout 90 adb shell am start -W -n $PKG/com.eclipse.MainActivity
sleep 8
echo "===== PROCESS AFTER LAUNCH ====="
timeout 30 adb shell pidof $PKG || echo "PROCESS NOT RUNNING"
timeout 30 adb logcat -d -b crash
echo "===== MONKEY ====="
timeout 30 adb shell am start -n $PKG/com.eclipse.MainActivity
sleep 4
timeout 600 adb shell monkey -p $PKG --pct-syskeys 0 --pct-appswitch 0 --throttle 250 -s 7 -v 1500 2>&1 | tail -20
MONKEY_CRASH=0
timeout 30 adb logcat -d -b crash | tee /tmp/crash.txt
if grep -q "FATAL EXCEPTION" /tmp/crash.txt; then MONKEY_CRASH=1; fi
echo "===== LOGCAT (app errors) ====="
grep -E "AndroidRuntime|FATAL|UnsatisfiedLink|com.eclipse" /tmp/logcat.txt | head -80
echo "tests_ok=$TEST_OK monkey_crash=$MONKEY_CRASH"
if [ "$TEST_OK" != "1" ] || [ "$MONKEY_CRASH" != "0" ]; then exit 1; fi
exit 0
