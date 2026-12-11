#!/bin/bash
# Smoke-тест: старая версия → обновление → запуск → monkey по экранам. Логи падений печатаются в лог job.
set -x
PKG=com.beenexus.app.debug
NEW=app/build/outputs/apk/debug/app-debug.apk
adb logcat -c
if [ -f old.apk ]; then
  adb install -r old.apk
  adb shell am start -W -n $PKG/com.beenexus.MainActivity
  sleep 8
  adb shell input keyevent KEYCODE_HOME
fi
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
echo "===== OVERLAY TEST ====="
adb shell appops set $PKG SYSTEM_ALERT_WINDOW allow
adb logcat -c
./gradlew connectedDebugAndroidTest --console=plain 2>&1 | tail -40
adb shell appops set $PKG SYSTEM_ALERT_WINDOW allow
echo "===== OVERLAY CRASHES ====="
adb logcat -d -b crash
adb logcat -d | grep -E "AndroidRuntime|FATAL EXCEPTION|OverlayService|WindowManager.*beenexus|BadToken" -A 30 | head -300
exit 0
