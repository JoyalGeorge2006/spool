#!/usr/bin/env bash
# The device-shot job's body.
#
# It lives in a file rather than in the workflow's script block because that
# block is handed to the shell one line at a time: a backslash continuation
# arrives as a literal argument, and a variable set on one line is gone by the
# next. Everything here runs in one shell, so status survives to the exit code
# and the screenshots are pulled whether the test passed or not.
set -x

mkdir -p emulator-screens emulator-diagnostics

status=0
./gradlew --init-script /tmp/platform.gradle :app:connectedDevDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.music.bitchord.MiniPlayerDeviceShotTest,com.music.bitchord.CaptionScrimDeviceTest,com.music.bitchord.CaptionScrimMockDeviceTest \
  -Dorg.gradle.jvmargs="-Xmx6g -XX:MaxMetaspaceSize=1g" \
  -Pkotlin.compiler.execution.strategy=in-process --max-workers=2 \
  --no-daemon || status=$?
echo "test exit $status" > emulator-diagnostics/test-exit.txt

# The screenshots the tests wrote, then one of whatever is on screen at the end,
# so a failing test still shows what it was looking at.
adb -s emulator-5554 pull /sdcard/Android/data/app.spool.music.dev/files/. emulator-screens/ || true
adb -s emulator-5554 exec-out screencap -p > emulator-screens/after-test-screen.png || true
adb -s emulator-5554 logcat -d > emulator-diagnostics/logcat.txt || true
cp -r app/build/outputs/androidTest-results emulator-diagnostics/ 2>/dev/null || true

ls -l emulator-screens
exit $status
