M=app.quickinvoice.MainActivity
cat > /tmp/state.json <<'J'
{"senders":[{"id":"me","name":"Jane Doe","address":"1 Main Street\nSpringfield","email":"jane@example.com","taxNumber":"TAX12345"}],
"clients":[{"id":"a","name":"Example GmbH","address":"Berlin","email":"hi@example.com"}],
"basic":{"number":"0031","items":[{"description":"Programming in {month}","price":"1000"}]},
"tax":{"prefix":"TD-","items":[{"description":"Software Development Services","price":"1000"}],"paymentDate":"2025-03-31"}}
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
start; adb install -r app/build/outputs/apk/debug/app-debug.apk >/dev/null; start; shot 1-upgraded
hold Invoice 0; hold Invoice 0; hold Settings; hold Invoice -1; hold Invoice -1
tap Settings; shot 2-settings; hold Settings 0; shot 3-tax-on; up; shot 4-settings2; up; shot 5-settings3
tap "Source code"; sleep 3; seen github; shot 6-github; start
tap Settings; adb shell input swipe 500 700 500 1500 300; adb shell input swipe 500 700 500 1500 300; sleep 1
tap Invoice; tap "Generate and open"; sleep 5; seen preview; back
tap Settings; up; tap "Preview PDF first"; tap Invoice; shot 7-share-button; tap "Generate and share"; sleep 3; seen share; shot 8-share; adb shell input keyevent BACK; sleep 1
tap Settings; tap "Name PDFs myself"; tap Invoice; tap "Generate and share"; sleep 1; shot 9-name
look; f=$(at "Jane_Doe_2027_January"); [ -z "$f" ] && f=$(at "Jane_Doe_2026_December"); adb shell input tap $f; sleep 1; for i in $(seq 40); do echo 67; done | xargs adb shell input keyevent; adb shell input text 'My%sown/name.pdf'; sleep 1; shot 10-typed; tap Generate; sleep 3; seen named-share; shot 11-named; adb shell input keyevent BACK; sleep 1
tap Tax; tap "Generate and save"; tap Generate; sleep 5; back; adb shell ls /sdcard/Documents >> $L
tap Tax; tap "Generate and save"; tap Cancel; seen cancelled; adb shell ls /sdcard/Documents >> $L
tap Settings; look; tap "Unlock with biometrics"; seen no-lock; shot 12-nolock
adb shell locksettings set-pin 1234 >> $L
pin() { adb shell input text 1234; sleep 1; adb shell input keyevent ENTER; sleep 3; }
tap "Unlock with biometrics"; sleep 2; seen prompt-on; pin; seen turned-on; shot 13-lock-on
adb shell input keyevent HOME; sleep 5; start; seen quick-return
adb shell input keyevent HOME; sleep 65; start; seen after-65s; adb shell input keyevent BACK; sleep 2; seen cancelled-prompt; shot 14-locked
tap Unlock; sleep 1; pin; seen unlocked; shot 15-unlocked
adb shell am force-stop $P; start; seen cold; pin; seen cold-unlocked
tap Settings; up; tap "Unlock with biometrics"; sleep 1; pin; adb shell am force-stop $P; start; seen lock-off
adb exec-out "run-as $P cat files/state.json" | grep -E "taxEnabled|previewFirst|askName" >> $L
adb logcat -d | grep -E " E AndroidRuntime| E QuickInvoice" -A6 > out/crash.txt
true
