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
adb logcat -c; adb shell settings put global hide_error_dialogs 1; sleep 20
adb shell am start -W -n $P/.MainActivity; sleep 4; shot 1-empty
adb shell am force-stop $P
adb push /tmp/state.json /data/local/tmp/state.json; adb shell "run-as $P cp /data/local/tmp/state.json files/state.json"
adb shell am start -W -n $P/.MainActivity; sleep 4; shot 2-invoice
adb shell input swipe 500 1500 500 500 300; sleep 1; shot 3-invoice-scrolled
docs() { echo "== $1" >> out/files.txt; adb shell ls -l /sdcard/Documents >> out/files.txt 2>&1; adb shell "run-as $P find files cache -name '*.pdf'" >> out/files.txt; }
top() { adb shell dumpsys activity activities | grep -m1 topResumedActivity | tee -a out/log.txt; }
adb shell "run-as $P mkdir -p files/invoices/0030; run-as $P touch files/invoices/0030/old.pdf"; docs planted; adb shell am force-stop $P; adb shell am start -W -n $P/.MainActivity; sleep 3; docs start
tap "Generate and open"; sleep 5; top; shot 4-open; adb shell am force-stop com.google.android.apps.docs; adb shell am start -n $P/.MainActivity; sleep 2; docs basic
tap "Tax"; shot 5-tax; tap "Generate and save"; sleep 5; top; shot 6-taxopen; adb shell am force-stop com.google.android.apps.docs; adb shell am start -n $P/.MainActivity; sleep 2; docs tax1
shot 7-taxafter; tap "Undo"; sleep 2; docs undo
tap "Generate and save"; sleep 5; adb shell am force-stop com.google.android.apps.docs; adb shell am start -n $P/.MainActivity; sleep 2; docs again
tap "Share 1 invoice"; sleep 3; shot 8-share; adb shell input keyevent BACK; sleep 1
adb shell pm disable-user --user 0 com.google.android.apps.docs; sleep 2
tap "Generate and save"; sleep 4; top; shot 9-noapp; docs noapp
tap "Share all 2 invoices"; sleep 3; shot 10-shareall; adb shell input keyevent BACK; sleep 1
adb pull /sdcard/Documents out/docs
adb exec-out "run-as $P cat files/state.json" > out/state.json
adb logcat -d | grep -E " E AndroidRuntime|QuickInvoice" > out/crash.txt
true
