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

# The dev process gets a 192 MB heap on the emulator's default profile, and the
# mini-player shot drives a real player with real artwork through it: the last
# run died on java.lang.OutOfMemoryError at a 201326592-byte footprint, before
# it wrote a single frame. Zygote hands each process its limit from these
# properties, so they have to be set before the test process starts, and the
# framework has to be restarted for zygote to read them. This is the test host
# only: no app code, no manifest, nothing in the APK changes.
adb -s emulator-5554 root >/dev/null 2>&1 || true
sleep 3
adb -s emulator-5554 wait-for-device
adb -s emulator-5554 shell 'setprop dalvik.vm.heapgrowthlimit 512m'
adb -s emulator-5554 shell 'setprop dalvik.vm.heapsize 512m'
# A full reboot, not stop/start: the framework restart hung the last run for
# half an hour with no log line to read. A reboot always comes back, and the
# wait below is bounded.
adb -s emulator-5554 reboot
sleep 5
adb -s emulator-5554 wait-for-device
for _ in $(seq 1 90); do
  [ "$(adb -s emulator-5554 shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ] && break
  sleep 2
done
adb -s emulator-5554 shell 'getprop dalvik.vm.heapgrowthlimit; getprop dalvik.vm.heapsize; getprop sys.boot_completed'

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
