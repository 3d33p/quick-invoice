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
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb logcat -c
adb shell am start -W -n $P/.MainActivity; sleep 4; shot 1-empty
adb shell am force-stop $P
adb push /tmp/state.json /data/local/tmp/state.json; adb shell "run-as $P cp /data/local/tmp/state.json files/state.json"
adb shell am start -W -n $P/.MainActivity; sleep 4; shot 2-invoice
adb shell input swipe 500 1500 500 500 300; sleep 1; shot 3-invoice-scrolled
tap "Generate and share"; sleep 3; shot 4-share; adb shell input keyevent BACK; sleep 1; adb shell input swipe 500 700 500 1700 300; sleep 1; shot 5-after
tap "Tax"; shot 6-tax
tap "Generate and share"; sleep 3; adb shell input keyevent BACK; sleep 1
tap "Generate and share"; sleep 3; adb shell input keyevent BACK; sleep 1; shot 7-tax-batch
tap "Share all 2 invoices"; sleep 3; shot 8-share-all; adb shell input keyevent BACK; sleep 1
adb shell input swipe 500 1500 500 900 300; sleep 1
tap "Service month"; shot 9-month; adb shell input keyevent BACK; sleep 1
tap "Details"; adb shell input swipe 500 1500 500 300 300; sleep 1; shot 10-details
tap "Turn on automatic backup"; sleep 3; shot 11-picker
tap "SAVE"; tap "Save"; sleep 4; shot 12-backup
tap "Invoice"; tap "Generate and share"; sleep 3; adb shell input keyevent BACK; sleep 6; adb shell input swipe 500 700 500 1700 300; sleep 1; shot 13-undo
adb shell "cat /sdcard/Download/quick-invoice-backup.json || cat /sdcard/Documents/quick-invoice-backup.json" > out/backup.json
tap "Undo"; sleep 1; shot 14-undone
adb push /tmp/state.json /sdcard/Download/old-backup.json
tap "Details"; tap "Restore"; sleep 3; shot 15-open; tap "old-backup.json"; sleep 3; shot 16-confirm; tap "Restore"; sleep 5; shot 17-restored
for f in $(adb shell "run-as $P ls files/invoices" | tr -d '\r' | sed 's/ /%/g'); do n=${f//%/ }; adb exec-out "run-as $P cat 'files/invoices/$n'" > "out/${n// /_}"; done
adb exec-out "run-as $P cat files/state.json" > out/state.json
adb shell "cat /sdcard/Download/quick-invoice-backup.json || cat /sdcard/Documents/quick-invoice-backup.json" > out/backup2.json
adb logcat -d | grep -E " E AndroidRuntime|QuickInvoice" > out/crash.txt
true
