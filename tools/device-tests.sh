#!/bin/sh
# Installs the debug and test APKs from $1 (CI artifact layout or the Gradle output folders)
# and runs SmokeTests on the connected device. Exit status follows the suite result, which
# `am instrument` itself does not report.
set -eu
dir=${1:-app/build/outputs/apk}
app=$(find "$dir" -name app-debug.apk | head -n 1)
tests=$(find "$dir" -name app-debug-androidTest.apk | head -n 1)
adb wait-for-device
adb install -r "$app"
adb install -r "$tests"
adb shell pm grant com.clockprime.app android.permission.POST_NOTIFICATIONS
adb logcat -c || true
# A hung run would otherwise print nothing (am instrument -w reports only at the end): cap it and keep the log, where every check is logged as it passes.
timeout 900 adb shell am instrument -w com.clockprime.app.test/com.clockprime.app.SmokeTests | tee smoke-tests.txt || true
adb logcat -d -v time > logcat.txt || true
grep "SmokeTests" logcat.txt | tail -n 5 || true
grep -q "CHECKS PASSED" smoke-tests.txt
