#!/usr/bin/env bash
app=dev.kadr.player
mkdir -p out
sleep 60
adb root; sleep 3; adb wait-for-device
adb install -r -t app/build/outputs/apk/debug/app-debug.apk
adb install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb logcat -c
( for i in $(seq 300); do adb logcat -d -s KadrHold | grep -q GC_SYSTEM && break; sleep 2; done
  for i in 1 2 3; do adb shell kill -10 $(adb shell pidof system_server); sleep 4; done ) &
adb shell am instrument -w -e hold yes -e class dev.kadr.HoldStudyTest $app.test/androidx.test.runner.AndroidJUnitRunner | tee out/instrument.txt
wait
adb logcat -d > out/logcat.txt
grep KadrHold out/logcat.txt
for f in hold early; do adb pull /data/data/$app/cache/$f.hprof out/ && gzip out/$f.hprof; done
exit 0
