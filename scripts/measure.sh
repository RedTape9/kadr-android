#!/usr/bin/env bash
# Measures the debug build on the connected device; see docs/qualitaet.md.
# Usage: scripts/measure.sh [minutes of continuous playback]
set -euo pipefail
cd "$(dirname "$0")/.."
soak=${1:-0}
[[ $soak =~ ^[0-9]{1,3}$ ]] || { echo "Minutes expected" >&2; exit 1; }
app=dev.kadr.player
runner=$app.test/androidx.test.runner.AndroidJUnitRunner
result=app/build/measurements.txt

adb install -r -t app/build/outputs/apk/debug/app-debug.apk
adb install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb logcat -c

# The first start creates the database, so it does not count.
starts=()
for i in 0 1 2 3 4 5; do
    adb shell am force-stop $app
    sleep 2
    time=$(adb shell am start -W -n $app/dev.kadr.LibraryActivity | tr -d '\r' | sed -n 's/^TotalTime: //p')
    [ $i = 0 ] || starts+=("$time")
done
median=$(printf '%s\n' "${starts[@]}" | sort -n | sed -n 3p)

failed=0
output=$(adb shell am instrument -w -e class dev.kadr.StabilityTest \
    -e rounds 25 -e soakMinutes "$soak" $runner)
echo "$output"
grep -q '^OK' <<< "$output" || failed=1

mkdir -p app/build
{
    echo "device=$(adb shell getprop ro.build.version.sdk | tr -d '\r')"
    echo "cold_start_median_ms=$median"
    adb logcat -d -v raw -s KadrMeasure:I | tr -d '\r' | grep = | awk -F= '{ last[$1] = $2 } END { for (k in last) print k "=" last[k] }' | sort
} | tee "$result"
[ "$median" -lt "${KADR_START_LIMIT:-4000}" ] || { echo "Cold start too slow" >&2; failed=1; }
exit $failed
