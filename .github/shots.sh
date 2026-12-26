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
adb push /tmp/state.json /data/local/tmp/state.json; adb shell "run-as $P mkdir -p files; run-as $P cp /data/local/tmp/state.json files/state.json"
adb shell am start -W -n $P/.MainActivity; sleep 4
tap "Tax"; tap "Generate and save"; sleep 5; back; tap "Details"; adb shell input keyevent HOME; sleep 3; docs old
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -W -n $P/.MainActivity; sleep 4; top; shot 1-upgraded
tap "Config"; adb shell input swipe 500 1700 500 500 300; sleep 1; shot 2-config-off
tap "Show the Tax tab"; sleep 1; shot 3-config-on
tap "Tax"; shot 4-tax; tap "Generate and save"; sleep 5; top; shot 5-open; back; docs default
adb shell mkdir -p /sdcard/Documents/Taxes
tap "Config"; tap "Documents"; sleep 3; shot 6-picker; tap "Taxes"; tap "USE THIS FOLDER"; tap "Use this folder"; tap "ALLOW"; tap "Allow"; sleep 2; shot 7-chosen
tap "Tax"; tap "Generate and save"; sleep 5; top; shot 8-open; back; docs folder; shot 9-batch
tap "Share all 3 invoices"; sleep 3; shot 10-share; adb shell input keyevent BACK; sleep 1
tap "Undo"; sleep 2; docs undo
adb shell rm -r /sdcard/Documents/Taxes; tap "Generate and save"; sleep 3; shot 11-gone; top; docs gone
tap "Config"; tap "Reset Save folder to automatic"; tap "Tax"; tap "Generate and save"; sleep 5; back; docs reset
tap "Config"; tap "Show the Tax tab"; sleep 1; shot 12-off; sleep 3
adb exec-out "run-as $P cat files/state.json" > out/state.json
adb logcat -d | grep -E " E AndroidRuntime|QuickInvoice" > out/crash.txt
true
