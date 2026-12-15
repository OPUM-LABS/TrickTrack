#!/bin/zsh
# Puts the debug app's data back as backup.sh saved it, removes files the check added, then compares
# the file list (LIST_SAME) and the contents (CONTENT_SAME) with the backup.
source ${0:A:h}/env.sh
W=$WORK/data
[[ -s $W/appdata_before.tar ]] || { echo "no backup in $W"; exit 1; }
$ADB shell am force-stop $APP
$ADB shell run-as $APP find databases files shared_prefs | sort > $W/list_after.txt
comm -13 $W/list_before.txt $W/list_after.txt > $W/extra.txt
echo "extra entries $(wc -l < $W/extra.txt)"; cat $W/extra.txt
tail -r $W/extra.txt | while read -r f; do $ADB shell run-as $APP rm -f "$f" 2>/dev/null || $ADB shell run-as $APP rmdir "$f"; done
$ADB exec-in run-as $APP tar -xf - < $W/appdata_before.tar
$ADB shell run-as $APP find databases files shared_prefs | sort > $W/list_now.txt
cmp -s $W/list_before.txt $W/list_now.txt && echo LIST_SAME || echo LIST_DIFF
$ADB exec-out run-as $APP tar -cf - databases files shared_prefs > $W/appdata_after.tar
rm -rf $W/cmp_a $W/cmp_b; mkdir -p $W/cmp_a $W/cmp_b
tar -xf $W/appdata_before.tar -C $W/cmp_a
tar -xf $W/appdata_after.tar -C $W/cmp_b
diff -rq $W/cmp_a $W/cmp_b > /dev/null && echo CONTENT_SAME || { echo CONTENT_DIFF; diff -rq $W/cmp_a $W/cmp_b | head; }
