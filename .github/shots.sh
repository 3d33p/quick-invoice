P=app.quickinvoice
cat > /tmp/state.json <<'J'
{"sender":{"id":"me","name":"Jane Doe","address":"1 Main Street\nSpringfield\nIndia","email":"jane@example.com","taxNumber":"TAX12345"},
"clients":[{"id":"a","name":"Example GmbH","address":"Hauptstraße 8\n10827 Berlin\nGermany","email":"hi@example.com"}],
"basic":{"number":"0031","items":[{"description":"Programming in {month}","price":"1000"}]},
"tax":{"prefix":"TD-","items":[{"description":"Software Development Services","price":"1000"}],"terms":"Service Period: {period}\nPlace of Supply: Outside India","paymentDate":"2025-03-31"}}
J
tap() { # tap by text or description
  adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb shell cat /sdcard/u.xml > /tmp/u.xml
  xy=$(python3 - "$1" <<'Y'
import re,sys
t=open('/tmp/u.xml').read()
b=[m for n in re.findall(r'<node [^>]*>',t) if f'text="{sys.argv[1]}"' in n or f'content-desc="{sys.argv[1]}"' in n for m in re.findall(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',n)]
if b: x=list(map(int,b[-1])); print((x[0]+x[2])//2,(x[1]+x[3])//2)
Y
); echo "tap $1 -> $xy" | tee -a out/log.txt; [ -n "$xy" ] && adb shell input tap $xy; sleep 2; }
shot() { adb exec-out screencap -p > out/$1.png; }
docs() { echo "== $1" >> out/files.txt; adb shell find /sdcard/Documents -name "*.pdf" >> out/files.txt 2>&1; }
top() { adb shell dumpsys activity activities | grep -m1 topResumedActivity | tee -a out/log.txt; }
back() { adb shell am force-stop com.google.android.apps.docs; adb shell am start -n $P/.MainActivity >/dev/null; sleep 2; }
adb install -r /tmp/old.apk
adb logcat -c; adb shell settings put global hide_error_dialogs 1; sleep 20
adb push /tmp/state.json /data/local/tmp/state.json; adb push /tmp/state.json /sdcard/Download/old-backup.json; adb shell "run-as $P mkdir -p files; run-as $P cp /data/local/tmp/state.json files/state.json"
type() { tap "$1"; adb shell input text "$2"; sleep 1; adb shell input keyevent BACK; sleep 1; }
adb shell am start -W -n $P/.MainActivity; sleep 4
tap "Config"; tap "Show the Tax tab"; adb shell input keyevent HOME; sleep 3
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -W -n $P/.MainActivity; sleep 4; top; tap "Config"; shot 1-upgraded
tap "Add your information"; shot 2-added; type "Name" "Doe%sStudio"; type "Email" "studio@example.com"; shot 3-typed; tap "Done editing Doe Studio"; shot 4-folded
tap "Add client"; type "Name" "Second%sLtd"; tap "Done editing Second Ltd"; shot 5-two
tap "Invoice"; adb shell input swipe 500 1500 500 300 300; sleep 1; adb shell input swipe 500 1500 500 300 300; sleep 1; shot 6-choose
tap "Doe Studio"; tap "Second Ltd"; shot 7-chosen; tap "Generate and open"; sleep 6; shot 8-pdf; back; shot 9-next
tap "Tax"; adb shell input swipe 500 1500 500 200 300; sleep 1; adb shell input swipe 500 1500 500 200 300; sleep 1; shot 10-tax
sleep 3; adb exec-out "run-as $P cat files/state.json" > out/state.json
tap "Config"; tap "Delete Doe Studio"; shot 11-delete; tap "Delete"; sleep 1; shot 12-deleted
adb shell input swipe 500 1500 500 300 300; sleep 1; tap "Restore"; sleep 3; tap "old-backup.json"; sleep 3; tap "Restore"; sleep 5; adb shell input swipe 500 500 500 1700 300; sleep 1; shot 13-restored
adb exec-out "run-as $P cat files/state.json" > out/state2.json
adb shell pm clear $P; adb shell am start -W -n $P/.MainActivity; sleep 4; shot 14-fresh
adb logcat -d | grep -E " E AndroidRuntime|QuickInvoice" > out/crash.txt
true
