# Shared settings for the check scripts; every value can be set from outside.
ROOT=${0:A:h:h:h}
ADB=${ADB:-$HOME/Library/Android/sdk/platform-tools/adb}
export JAVA_HOME=${JAVA_HOME:-"/Applications/Android Studio.app/Contents/jbr/Contents/Home"}
export ANDROID_SERIAL=${ANDROID_SERIAL:-emulator-5554}
# The owner's debug app (backup.sh / restore.sh) and the qa app the check installs and starts.
APP=${APP:-ch.opum.tricktrack}
QA_APP=${QA_APP:-ch.opum.tricktrack.qa}
# Logs and the app-data backup live outside the build folders, so a Gradle clean cannot remove the backup.
WORK=${CHECK_DIR:-$HOME/.cache/tricktrack-check}
mkdir -p $WORK/data
