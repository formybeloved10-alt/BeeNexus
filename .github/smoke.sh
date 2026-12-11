#!/bin/bash
# Smoke-тест: старая версия → обновление → запуск → monkey по экранам. Логи падений печатаются в лог job.
set -x
PKG=com.beenexus.app.debug
NEW=app/build/outputs/apk/debug/app-debug.apk
adb logcat -c
adb uninstall $PKG || true
adb install -r $NEW
adb logcat -c
adb shell am start -W -n $PKG/com.beenexus.MainActivity
sleep 12
echo "===== PROCESS AFTER LAUNCH ====="
adb shell pidof $PKG || echo "PROCESS NOT RUNNING"
echo "===== CRASHES AFTER LAUNCH ====="
adb logcat -d -b crash
adb logcat -d | grep -E "AndroidRuntime|FATAL|beenexus|Room|IllegalState" | head -200
adb logcat -c
echo "===== MONKEY ====="
adb shell monkey -p $PKG --pct-syskeys 0 --pct-appswitch 0 --throttle 250 -s 42 -v 1500 2>&1 | tail -40
sleep 3
echo "===== CRASHES AFTER MONKEY ====="
adb logcat -d -b crash
adb logcat -d | grep -E "AndroidRuntime|FATAL EXCEPTION" -A 40 | head -300
echo "===== MACRO SERVICE ====="
adb logcat -c
adb shell settings put secure enabled_accessibility_services $PKG/com.beenexus.features.macro.MacroAccessibilityService
adb shell settings put secure accessibility_enabled 1
sleep 6
adb shell dumpsys accessibility | grep -i -E "beenexus|Bound services" | head -10
adb shell pidof $PKG || echo "PROCESS NOT RUNNING AFTER MACRO ENABLE"
adb logcat -d -b crash
adb logcat -d | grep -E "FATAL EXCEPTION|MacroAccessibility" -A 30 | head -100

echo "===== OVERLAY TEST ====="
adb shell appops set $PKG SYSTEM_ALERT_WINDOW allow
adb logcat -c
adb uninstall $PKG || true
./gradlew connectedDebugAndroidTest --console=plain 2>&1 | grep -vE '^\s+at ' | tail -40
adb shell appops set $PKG SYSTEM_ALERT_WINDOW allow
echo "===== OVERLAY CRASHES ====="
adb logcat -d -b crash
adb logcat -d | grep -E "AndroidRuntime|FATAL EXCEPTION|OverlayService|WindowManager.*beenexus|BadToken" -A 30 | head -300
exit 0
