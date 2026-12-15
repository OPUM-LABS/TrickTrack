#!/bin/zsh
# Saves the debug app's data (databases, files, settings) before the check installs its own build over it.
source ${0:A:h}/env.sh
W=$WORK/data
$ADB shell am force-stop $APP
$ADB shell run-as $APP find databases files shared_prefs | sort > $W/list_before.txt
$ADB exec-out run-as $APP tar -cf - databases files shared_prefs > $W/appdata_before.tar
echo "backup $(wc -c < $W/appdata_before.tar) bytes, $(wc -l < $W/list_before.txt) entries"
