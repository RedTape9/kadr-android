#!/usr/bin/env bash
# leak.sh variant minutes [trace]
set -uo pipefail
app=dev.kadr.player
mkdir -p out
adb root; sleep 3; adb wait-for-device
adb install -r -t apk/debug/app-debug.apk
adb install -r -t apk/androidTest/debug/app-debug-androidTest.apk
adb logcat -G 4M
if [ "${3:-}" = trace ]; then
    adb shell "setprop wrap.$app 'LIBC_DEBUG_MALLOC_OPTIONS=backtrace=24 logwrapper'"
    adb shell getprop wrap.$app
fi
adb logcat -c
adb shell am instrument -w -e class dev.kadr.LeakStudyTest#driver -e variant "$1" \
    $app.test/androidx.test.runner.AndroidJUnitRunner | tee out/driver.txt
for lib in lib64/libEGL.so vendor/lib64/egl/libEGL_emulation.so; do
    adb pull /system/$lib out/ || adb pull /$lib out/
done
(
    for at in early late; do
        [ $at = early ] && sleep 180 || sleep $(($2 * 60 - 230))
        pid=$(adb shell pidof $app | tr -d '\r')
        adb shell showmap "$pid" > out/showmap-$at.txt
        adb shell dumpsys meminfo $app > out/meminfo-$at.txt
        adb shell cat /proc/$pid/maps > out/maps-$at.txt
        if [ "${3:-}" = trace ]; then
            adb shell am dumpheap -n "$pid" /data/local/tmp/$at.txt
            sleep 25
            adb pull /data/local/tmp/$at.txt out/heap-$at.txt
        fi
    done
) > out/dump.log 2>&1 &
adb shell am instrument -w -e class dev.kadr.LeakStudyTest#study -e variant "$1" -e minutes "$2" \
    $app.test/androidx.test.runner.AndroidJUnitRunner | tee out/instrument.txt
wait
adb logcat -d > out/logcat.txt
grep KadrLeak out/logcat.txt | tee out/samples.txt
gzip -f out/logcat.txt out/heap-*.txt 2>/dev/null
cat out/dump.log
exit 0
