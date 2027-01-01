M=app.quickinvoice.MainActivity
cat > /tmp/state.json <<'J'
{"senders":[{"id":"me","name":"Jane Doe","address":"123 Example Street\nSampletown","email":"jane@example.com"},{"id":"st","name":"Doe Studio","address":"5 Sample Road\nSampletown","email":"studio@example.com"}],
"clients":[{"id":"a","name":"Acme Example Ltd","address":"42 Placeholder Avenue\nExample City","email":"accounts@example.com"},{"id":"b","name":"Sample & Co","address":"1 Test Lane\nExample City","email":"hello@example.com"}],
"basic":{"number":"0007","items":[{"description":"Design work in {month}","quantity":"3","price":"25"}],"terms":"Thank you for your business."}}
J
look() { adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb shell cat /sdcard/u.xml > /tmp/u.xml; }
at() { python3 - "$1" "${2:--1}" <<'Y'
import re,sys
t=open('/tmp/u.xml').read()
b=[m for n in re.findall(r'<node [^>]*>',t) if f'text="{sys.argv[1]}"' in n or f'content-desc="{sys.argv[1]}"' in n for m in re.findall(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',n)]
if b: x=list(map(int,b[int(sys.argv[2])])); print((x[0]+x[2])//2,(x[1]+x[3])//2)
Y
}
L=out/log.txt
tap() { look; xy=$(at "$1"); echo "tap $1 -> $xy" >> $L; [ -n "$xy" ] && adb shell input tap $xy; sleep 1.5; }
hold() { look; xy=$(at "$1" $2); echo "hold $1 $2 -> $xy" >> $L; [ -n "$xy" ] && adb shell input swipe $xy $xy 1000; sleep 1; look; echo "   tabs: $(grep -oE 'text="(Invoice|Tax|Settings|Tax tab [a-z ]*)"' /tmp/u.xml | tr '\n' ' ')" >> $L; }
shot() { adb exec-out screencap -p > out/$1.png; }
start() { adb shell am start -W -n $P/$M >/dev/null 2>&1; sleep 3; }
seen() { look; echo "$1: $(python3 -c "
import re;print([x for x in re.findall(r'text=\"([^\"]+)\"',open('/tmp/u.xml').read())][:9])") | $(adb shell dumpsys activity activities | grep -m1 -oE 'topResumedActivity.*')" >> $L; }
back() { adb shell am force-stop com.google.android.apps.docs; start; }
up() { adb shell input swipe 500 1800 500 500 300; sleep 1; }
adb install -r /tmp/old.apk >/dev/null
P=$(adb shell pm list packages | tr -d '\r' | grep -o "app.quickinvoice.*" | head -1); echo "$P" >> $L
adb shell settings put global hide_error_dialogs 1; sleep 20; adb logcat -c
adb push /tmp/state.json /data/local/tmp/state.json >/dev/null; adb shell "run-as $P mkdir -p files; run-as $P cp /data/local/tmp/state.json files/state.json"
NEW=app/build/outputs/apk/debug/app-debug.apk
adb shell settings put global sysui_demo_allowed 1
demo() { adb shell am broadcast -a com.android.systemui.demo -e command "$@" >/dev/null; }
demo enter; demo clock -e hhmm 1000; demo battery -e level 100 -e plugged false; demo network -e wifi show -e level 4 -e mobile hide; demo notifications -e visible false
mid() { for i in 1 2 3; do look; [ -n "$(at "Remind me to send invoices")" ] && break; adb shell input swipe 500 1500 500 1150 600; sleep 1; done; }
state() { echo "== $1: alarms=$(adb shell dumpsys alarm | grep -c "$P/.ReminderReceiver\|$P/app.quickinvoice.ReminderReceiver") receiver=$(adb shell dumpsys package $P | tr -d '\r' | grep -A3 enabledComponents: | tr '\n' ' ') services=$(adb shell dumpsys activity services $P | grep -c ServiceRecord) notif=$(adb shell dumpsys notification --noredact | grep -A40 "NotificationRecord.*pkg=$P" | grep -oE 'android.title=String \([^)]*\)|android.text=[^ ]*' | sort -u | tr '\n' ' ') perm=$(adb shell dumpsys package $P | grep -oE 'POST_NOTIFICATIONS: granted=[a-z]*' | head -1)" >> $L; }
pending() { adb shell dumpsys alarm > /tmp/al.txt; echo "== $1: pending=$(grep -A3 "Alarm{.*$P}" /tmp/al.txt | grep -oE 'origWhen=[0-9-]+ [0-9:]+' | tr '\n' ' ') process=$(adb shell pidof $P) receiver=$(adb shell dumpsys package $P | tr -d '\r' | grep -A1 enabledComponents: | tail -1)" >> $L; }
texts() { look; echo "$1: $(python3 -c "
import re;t=open('/tmp/u.xml').read();print([x for x in re.findall(r'(?:text|content-desc)=\"([^\"]+)\"',t)][-26:])")" >> $L; }
notif() { echo "   notif $1: $(adb shell dumpsys notification --noredact | grep -A40 "NotificationRecord.*pkg=$P" | grep -oE 'android.title=String \([^)]*\)' | sort -u | tr '\n' ' ')" >> $L; }
start; tap Settings; mid; tap "Remind me to send invoices"; tap Allow; sleep 1; pending old-version-on
adb install -r $NEW >/dev/null; sleep 5; start; pending updated; tap Settings; mid; adb shell input swipe 500 1500 500 1250 600; sleep 1; shot field
tap "10:00 AM"; sleep 1; shot dialog; texts dialog; tap PM; sleep 1; shot dialogpm; tap OK; sleep 1; pending set-pm; shot chosen
tap "Remind me to send invoices"; sleep 1; pending off; shot off; tap "Remind me to send invoices"; sleep 1; pending on-again; texts on-again
adb root >/dev/null; sleep 3; adb shell settings put global auto_time 0
adb shell input keyevent HOME; adb shell date 012910302027.00 >/dev/null; sleep 20; pending jan29-1030; notif 1030
adb shell date 012922052027.00 >/dev/null; sleep 20; pending jan29-2205; notif 2205
adb logcat -d | grep -E " E AndroidRuntime" -A8 > out/crash.txt
true
