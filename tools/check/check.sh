#!/bin/zsh
# Full check before a commit: unit tests, debug build, warnings (forced compile), the qa app installed and started on
# the emulator with a crash check, and the release build. It never touches the owner's debug app.
# Usage: zsh tools/check/check.sh > check.log 2>&1
source ${0:A:h}/env.sh
cd $ROOT || exit 1
S=$WORK; A=$ADB
# Test builds are never handed out: keep no R8 mapping for them (app/release-mapping.gradle).
NOKEEP=-Ptricktrack.keepMapping=false
rm -f app/build/test-results/testDebugUnitTest/*.xml(N)
./gradlew :app:testDebugUnitTest -q > $S/t.log 2>&1; echo tests=$?
python3 - <<'PY'
import glob, re
t = f = 0
for p in glob.glob("app/build/test-results/testDebugUnitTest/*.xml"):
    s = open(p).read(); m = re.search(r'tests="(\d+)".*?failures="(\d+)"', s); t += int(m.group(1)); f += int(m.group(2))
    for c in re.finditer(r'<testcase name="([^"]+)"[^>]*>\s*<failure message="([^"]*)', s): print(' FAIL', c.group(1), c.group(2)[:200])
print("tests", t, "failures", f)
PY
./gradlew :app:assembleDebug -q > $S/d.log 2>&1 || { echo DEBUG_FAILED; exit 1; }; echo debug=0
./gradlew :app:compileDebugKotlin :app:compileDebugUnitTestKotlin --rerun > $S/w.log 2>&1; echo wbuild=$?
grep -c '^w:' $S/w.log | sed 's/^/warnings=/'
./gradlew :app:assembleQa $NOKEEP -q > $S/q.log 2>&1; echo qa=$?
# The qa app: installed next to the owner's app, started, and checked for crashes after a short wait.
$A logcat -c; $A logcat -b crash -c
$A install -r app/build/outputs/apk/qa/*.apk | tail -1
$A shell monkey -p $QA_APP -c android.intent.category.LAUNCHER 1 > /dev/null 2>&1; sleep 8
echo "crashes $($A logcat -d -b crash | grep -c "$QA_APP")"
$A logcat -d | grep -A10 'FATAL EXCEPTION' | head -16
$A shell dumpsys activity exit-info $QA_APP | grep -E 'reason=(4|5|6)' | head -3   # crash, native crash, ANR
./gradlew :app:assembleRelease $NOKEEP --max-workers=1 -q > $S/r.log 2>&1; echo release=$?
echo "logs in $S"
