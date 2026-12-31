T=$1; P=app.quickinvoice.debug
if ! adb shell pm list packages >/dev/null; then exit 0; fi
P=app.quickinvoice.debug; 
cat > /tmp/state.json <<'J'
{"senders":[{"id":"me","name":"Jane Doe","address":"1 Main Street\nSpringfield","email":"jane@example.com","taxNumber":"TAX12345"}],
"clients":[{"id":"a","name":"Example GmbH","address":"Berlin","email":"hi@example.com"}],
"basic":{"number":"0031","items":[{"description":"Programming in {month}","price":"1000"}]}}
J
look() { adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb shell cat /sdcard/u.xml > /tmp/u.xml; }
at() { python3 - "$1" <<'Y'
import re,sys
t=open('/tmp/u.xml').read()
b=[m for n in re.findall(r'<node [^>]*>',t) if f'text="{sys.argv[1]}"' in n or f'content-desc="{sys.argv[1]}"' in n for m in re.findall(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',n)]
if b: x=list(map(int,b[-1])); print((x[0]+x[2])//2,(x[1]+x[3])//2)
Y
}
tap() { look; xy=$(at "$1"); [ -z "$xy" ] && echo "$T missing $1" >> out/kb.txt; [ -n "$xy" ] && adb shell input tap $xy; sleep 1.5; }
start() { adb shell am start -W -n $P/$M >/dev/null 2>&1; }
report() { sleep 2; look; ime=$(adb shell dumpsys input_method | grep -o "mInputShown=[a-z]*" | head -1)
  b=$(python3 -c "
import re
t=open('/tmp/u.xml').read()
print([re.search(r'bounds=\"([^\"]*)',n).group(1) for n in re.findall(r'<node [^>]*>',t) if 'scrollable=\"true\"' in n and 'quickinvoice' in n])")
  echo "$T $V $1: $ime content $b" >> out/kb.txt; }
run() { V=$1
  adb uninstall $P >/dev/null 2>&1; adb install -r $2 >/dev/null
  P=$(adb shell pm list packages | tr -d '\r' | grep -o "app.quickinvoice.*" | head -1); M=app.quickinvoice.MainActivity
  adb push /tmp/state.json /data/local/tmp/state.json >/dev/null; adb shell "run-as $P mkdir -p files; run-as $P cp /data/local/tmp/state.json files/state.json"
  start; sleep 4; tap "Config"; tap "Edit Jane Doe"; report baseline; f=$(at "jane@example.com"); echo "field $f" >> out/kb.txt
  adb shell input tap $f; report typing; adb exec-out screencap -p > out/$T-$V-typing.png
  adb shell input keyevent BACK; report back
  for d in 0 0.05 0.15 0.3; do look; f=$(at "jane@example.com"); [ -z "$f" ] && f=$(at "Email")
    adb shell "input tap $f; sleep $d; input keyevent HOME"; sleep 2; start; sleep 1; report "home-after-$d"
    adb shell dumpsys input_method | grep -q "mInputShown=true" && { adb shell input keyevent BACK; report "then-back"; }; done
  look; f=$(at "jane@example.com"); adb shell input tap $f; sleep 2; adb shell "input keyevent BACK; input keyevent HOME"; sleep 2; start; report back-and-home
  look; f=$(at "jane@example.com"); adb shell input tap $f; sleep 2; adb shell input keyevent SLEEP; sleep 2; adb shell input keyevent WAKEUP; adb shell wm dismiss-keyguard; sleep 2; report screen-off
  adb shell dumpsys input_method | grep -q "mInputShown=true" && { adb shell input keyevent BACK; report "then-back"; }
  adb exec-out screencap -p > out/$T-$V-end.png; }
adb shell settings put global hide_error_dialogs 1; sleep 20
echo "$T sdk $(adb shell getprop ro.build.version.sdk)" >> out/kb.txt
adb logcat -c
run old /tmp/old.apk; run new app/build/outputs/apk/debug/app-debug.apk
adb logcat -d | grep -E " E AndroidRuntime" > out/crash-$T.txt
true
