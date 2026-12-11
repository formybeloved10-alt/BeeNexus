#!/bin/bash
# Smoke-тест ECLIPSE: запуск, обход экранов monkey, затем инструментальные тесты настоящей libeclipse.so.
set -x
PKG=com.eclipse.client
APK=app/build/outputs/apk/debug/app-debug.apk
adb uninstall $PKG || true
adb install -r $APK
adb logcat -c
adb shell am start -W -n $PKG/com.eclipse.MainActivity
sleep 10
echo "===== PROCESS AFTER LAUNCH ====="
adb shell pidof $PKG || echo "PROCESS NOT RUNNING"
adb logcat -d -b crash
adb logcat -d | grep -E "AndroidRuntime|FATAL|UnsatisfiedLink|eclipse" | head -100
adb exec-out screencap -p > /tmp/after_launch.png || true
adb logcat -c
echo "===== MONKEY ====="
adb shell monkey -p $PKG --pct-syskeys 0 --pct-appswitch 0 --throttle 200 -s 7 -v 2500 2>&1 | tail -30
MONKEY_CRASH=0
adb logcat -d -b crash | tee /tmp/crash.txt
if grep -q "FATAL EXCEPTION" /tmp/crash.txt; then MONKEY_CRASH=1; fi
adb logcat -d | grep -E "AndroidRuntime|FATAL EXCEPTION" -A 40 | head -200
echo "===== INSTRUMENTED RUNTIME TESTS ====="
./gradlew connectedDebugAndroidTest --console=plain 2>&1 | grep -vE '^\s+at ' | tail -40
TEST_RESULT=${PIPESTATUS[0]}
echo "monkey_crash=$MONKEY_CRASH tests=$TEST_RESULT"
if [ "$MONKEY_CRASH" != "0" ] || [ "$TEST_RESULT" != "0" ]; then exit 1; fi
exit 0
