#!/usr/bin/env python3
"""A Future Phone (keys only, no Google services) and an ordinary Android phone with the touch build.
The main question: Messages is closed and shows no permanent notification. Do messages still come at once?"""
import json, os, subprocess, sys, time
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from kit import *

APKS, OUT = sys.argv[1:3]
MSG = "com.future.messages"
BAR = "com.future.futureui/com.future.futureui.statusbar.service.StatusBarAccessibilityService"
check = Report(f"{OUT}/report.txt")
p, t = Phone(5554, "phone", OUT), Phone(5556, "touch", OUT)
t.ready()
p.hebrew()
p.sh("wm size 640x960; wm density 240; settings put system time_12_24 24")


def focus(phone):
    for n in phone.nodes():
        if n.get("focused") == "true":
            return " ".join(x for c in n.iter("node") for x in (c.get("text"), c.get("content-desc")) if x)
    return ""


def reach(phone, part, *steps):
    """Walks with the keys until the focus is on `part`, and presses OK."""
    for step in (None, *steps):
        if step:
            phone.key(step)
        if part in focus(phone):
            phone.key("DPAD_CENTER")
            time.sleep(1)
            return
    phone.stuck(f"cannot reach '{part}' with the keys; focus on '{focus(phone)}'; screen: {phone.texts()}")


def held():
    """Messages' chat service, as Android sees it: (running, in foreground, held by FutureUI)."""
    s = p.sh(f"dumpsys activity services {MSG}")
    block = next((x for x in s.split("* ServiceRecord{")[1:] if ".chat.ChatService" in x.splitlines()[0]), "")
    return bool(block), "isForeground=true" in block, "com.future.futureui" in block


for name, pkg in (("futureui", "com.future.futureui"), ("phone", MSG)):
    p.adb("install", "-r", "-g", f"{APKS}/apk-{name}/{name}.apk")
p.sh(f"cmd role add-role-holder android.app.role.SMS {MSG}")
# On the phone FutureUI does this itself at start (root), and in the ROM futureos-power.xml does
p.sh(f"dumpsys deviceidle whitelist +{MSG}")
p.sh(f"settings put secure enabled_accessibility_services {BAR}; settings put secure accessibility_enabled 1")
time.sleep(6)
p.shot("01-home")
check("chat off: FutureUI does not hold Messages", not held()[0])
p.default_sms = True
Network(p, t)

p.sh(f"am start -W -n {MSG}/.MainActivity")
time.sleep(5)
p.shot("02-messages")
reach(p, "צ'אט FutureOS", "DPAD_UP", "DPAD_UP", "DPAD_LEFT", "DPAD_LEFT", "DPAD_LEFT", "DPAD_RIGHT", "DPAD_RIGHT", "DPAD_RIGHT", "DPAD_RIGHT", "DPAD_UP", "DPAD_DOWN")
p.see("אמת מספר")
p.key("MOVE_END")  # the emulator fills in a number of its own
p.sh("input keyevent " + " ".join(["KEYCODE_DEL"] * 16))
p.type(p.number)
p.shot("03-number")
reach(p, "אמת מספר", "DPAD_DOWN", "DPAD_DOWN")
if not p.see("הצ'אט פעיל", seconds=100, fail=False):
    p.stuck("the number was not verified on the Future Phone")
p.shot("04-active")
check("Future Phone: number verified", True)

t.ready()
set_up_touch(t, f"{APKS}/apk-touch/touch.apk", check)

# ---- Messages is closed on the Future Phone
p.key("HOME")
time.sleep(4)
running, foreground, by_ui = held()
check("the chat connection is held by FutureUI", running and by_ui, f"running={running} futureui={by_ui}")
check("no foreground service", not foreground)
check("no permanent notification", not [x for x in p.alerts() if x[0] == MSG and x[1]], [x for x in p.alerts() if x[0] == MSG] or "")

open_chat(t, p, check)
start = time.time()
t.see("צ'אט מוצפן", seconds=70)
check("the touch phone and the Future Phone verify each other, Messages closed", True)

# ---- a long while with nothing happening: the connection has to survive it. A run of its own, because it is long
quiet = int(os.environ.get("QUIET_MINUTES", "0"))
if quiet:
    p.key("SLEEP")
    time.sleep(quiet * 60)
    t.shot("40-before-sending")
    for text in ("after a quiet while", "and one more"):
        s = send(t, text)
        delay = p.alert_after(text, s, 60)
        check(f"after {quiet} quiet minutes, screen off: {text}", delay is not None, "-" if delay is None else f"{delay:.1f}s")
        t.shot("41-sent")
    check("still no permanent notification", not [x for x in p.alerts() if x[0] == MSG and x[1]])
    check.end()

delays = []
for i in range(5):
    p.sh(f"am kill {MSG}")
    p.key("SLEEP") if i >= 2 else p.key("HOME")
    time.sleep(3)
    s = send(t, f"to the phone {i}")
    delays.append(p.alert_after(f"to the phone {i}", s, 90))
    print("delay", i, delays[-1], flush=True)
    if i >= 2:
        p.key("WAKEUP"); p.sh("wm dismiss-keyguard")
check("Messages closed: every message arrives", all(d is not None for d in delays), ", ".join("-" if d is None else f"{d:.1f}s" for d in delays))
check("Messages closed: all within 10 seconds", all(d is not None and d < 10 for d in delays))
t.see("נמסרה", seconds=30)
t.shot("10-to-the-phone")
p.shot("11-after")

# ---- the Future Phone answers, with keys, while the touch app is closed
p.sh(f"am start -W -a android.intent.action.SENDTO -d smsto:{t.number} -p {MSG}")
time.sleep(5)
for _ in range(8):  # down to the text field
    if any(n.get("focused") == "true" and "EditText" in (n.get("class") or "") for n in p.nodes()):
        break
    p.key("DPAD_DOWN")
p.shot("20-thread")
t.close_app()
p.type("Hi")
p.shot("21-written")
# Compose lets the arrows of a real keypad leave a text field, and keeps those of "adb input" inside it.
# So this press comes from a keypad that Android's own uinput tool plugs in, with the arrows and OK, like the phone's.
keypad = [{"id": 1, "command": "register", "name": "Keypad", "vid": 0x18d1, "pid": 0x2c40, "bus": "usb",
           "configuration": [{"type": 100, "data": [1]}, {"type": 101, "data": [103, 105, 106, 108, 353, 28]}]},
          {"id": 1, "command": "delay", "duration": 3000},
          {"id": 1, "command": "inject", "events": [1, 105, 1, 0, 0, 0]},
          {"id": 1, "command": "delay", "duration": 50},
          {"id": 1, "command": "inject", "events": [1, 105, 0, 0, 0, 0]},
          {"id": 1, "command": "delay", "duration": 20000}]
with open("/tmp/keypad.json", "w") as f:
    f.write("\n".join(json.dumps(x) for x in keypad))
p.adb("push", "/tmp/keypad.json", "/data/local/tmp/keypad.json")
plugged = subprocess.Popen(["adb", "-s", p.serial, "shell", "uinput", "/data/local/tmp/keypad.json"], stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
time.sleep(5)
print(p.sh("dumpsys input | grep -A2 ': Keypad'"))
print("focus before sending:", focus(p))
if "שלח" not in focus(p):
    plugged.wait(40)
    print("uinput:", plugged.stdout.read().decode(errors="replace")[:600])
s = time.time()
p.key("DPAD_CENTER")
delay = t.alert_after("Hi", s, 60)
check("Future Phone to the closed touch app", delay is not None, "-" if delay is None else f"{delay:.1f}s")
p.shot("22-sent")
t.sh(f"am start -W -n {PKG}/com.future.messages.ui.MainActivity")
if t.see("שיחה חדשה", "צ'אט מוצפן") == "שיחה חדשה":
    t.tap("555")
t.see("צ'אט מוצפן")
t.shot("23-answer")
p.key("HOME")

# ---- many messages one after the other: on Android 12 the key service used to run out of room after 15
s = None
for i in range(20):
    s = send(t, f"many {i}")
delay = p.alert_after("many 19", s, 60)
check("twenty more messages, the last one arrives", delay is not None, "-" if delay is None else f"{delay:.1f}s")
t.see("נמסרה", seconds=30)
time.sleep(3)
check("all twenty are marked delivered", "נשלחה" not in t.texts(), t.texts())

# ---- deep sleep, and out of it
p.key("SLEEP")
p.sh("dumpsys battery unplug; dumpsys deviceidle enable; dumpsys deviceidle force-idle deep")
print("doze:", p.sh("dumpsys deviceidle get deep").strip())
time.sleep(20)
s = send(t, "phone in deep sleep")
delay = p.alert_after("phone in deep sleep", s, 120)
check("Messages closed, phone in deep sleep", delay is not None, "-" if delay is None else f"{delay:.1f}s")
p.sh("dumpsys deviceidle unforce; dumpsys battery reset")
p.key("WAKEUP"); p.sh("wm dismiss-keyguard")
time.sleep(5)
s = send(t, "awake again")
delay = p.alert_after("awake again", s, 60)
if delay is None:
    print(p.sh("dumpsys deviceidle get deep; dumpsys deviceidle get light; ping -c 2 -W 3 8.8.8.8; dumpsys connectivity | grep -E 'NetworkAgentInfo|Active default'; "
               f"dumpsys netpolicy | tail -60; dumpsys activity services {MSG} | head -40; ls -la /proc/net/tcp6; dumpsys notification | grep -c NotificationRecord"))
    print(p.sh("logcat -d -t 400"))
check("after deep sleep", delay is not None, "-" if delay is None else f"{delay:.1f}s")

# ---- an update of Messages kills it: FutureUI connects again
p.adb("install", "-r", f"{APKS}/apk-phone/phone.apk")
time.sleep(15)
running, foreground, by_ui = held()
check("after an update of Messages the connection comes back", running and by_ui)
s = send(t, "after the update")
delay = p.alert_after("after the update", s, 60)
check("message after the update", delay is not None, "-" if delay is None else f"{delay:.1f}s")

# ---- after a restart, before anyone opens Messages
p.sh("reboot")
time.sleep(20)
p.adb("wait-for-device")
for _ in range(120):
    if p.sh("getprop sys.boot_completed; pm path android").startswith("1\npackage:"):
        break
    time.sleep(2)
time.sleep(25)
p.sh("input keyevent KEYCODE_WAKEUP; wm dismiss-keyguard")
running, foreground, by_ui = held()
check("after a restart the connection comes back without opening Messages", running and by_ui)
t.sh(f"am start -W -n {PKG}/com.future.messages.ui.MainActivity")
if t.see("שיחה חדשה", "צ'אט מוצפן") == "שיחה חדשה":
    t.tap("555")
t.see("צ'אט מוצפן")
s = send(t, "after the restart")
delay = p.alert_after("after the restart", s, 90)
check("message after the restart", delay is not None, "-" if delay is None else f"{delay:.1f}s")
check("still no permanent notification", not [x for x in p.alerts() if x[0] == MSG and x[1]])
p.shot("30-after-restart")

crash = [ph.name for ph in (p, t) if "Process: com.future." in ph.sh("logcat -d AndroidRuntime:E *:S")]
check("no crash", not crash, crash or "")
check.end()
