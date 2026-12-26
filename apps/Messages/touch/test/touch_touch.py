#!/usr/bin/env python3
"""Two ordinary Android phones with the touch build. Everything is done by touch, and screens are photographed."""
import os, sys, time
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from kit import *

APKS, OUT = sys.argv[1:3]
check = Report(f"{OUT}/report.txt")
a, b = Phone(5554, "a", OUT), Phone(5556, "b", OUT)
apk = f"{APKS}/apk-touch/touch.apk"
for p in (a, b):
    p.ready()
Network(a, b)
for p in (a, b):
    set_up_touch(p, apk, check)
    p.shot("05-empty")

# ---- a new contact: the numbers are verified over SMS, then the chat opens
start = time.time()
open_chat(a, b, check)
a.see("צ'אט מוצפן", seconds=60)
check("a new contact is verified, both apps open", True, f"{time.time() - start:.0f}s")
a.shot("12-connected")

# ---- messages both ways, delivered and read
send(a, "Shalom from phone A")
state = a.see("נמסרה", "נקראה", seconds=30)
check("message is marked delivered", state == "נמסרה", state)
b.see("Shalom from phone A")
b.shot("13-list")
a.shot("14-delivered")
b.tap("Shalom from phone A")
a.see("נקראה", seconds=30)
check("message is marked read when it is opened", True)
b.see("צ'אט מוצפן", seconds=60)
b.tap("הודעה", exact=True)
b.type("Hi A")
typing = a.see("בהקלדה", seconds=6, fail=False)
check("the other side sees typing", typing is not None)
b.shot("15-writing")
b.tap("שליחה", exact=True)
a.see("Hi A")
check("reply arrives", True)
b.see("נקראה", seconds=30)
check("reply is marked read (chat open on both)", True)
a.shot("16-both-ways")

# ---- a picture
from PIL import Image, ImageDraw
img = Image.new("RGB", (3000, 2000), (30, 60, 120))
d = ImageDraw.Draw(img)
for i in range(12):
    d.ellipse((200 + i * 210, 300 + (i % 4) * 300, 700 + i * 210, 800 + (i % 4) * 300), fill=(250 - i * 15, 120 + i * 10, 60 + i * 12))
img.save("/tmp/picture.jpg", quality=95)
a.adb("push", "/tmp/picture.jpg", "/sdcard/Pictures/picture.jpg")
a.sh("content call --uri content://media --method scan_volume --arg external_primary")
time.sleep(4)
a.tap("תמונה", exact=True)
time.sleep(5)
a.shot("20-picker")
photo = [n for n in a.nodes() if "Photo taken" in (n.get("content-desc") or "") or "icon_thumbnail" in (n.get("resource-id") or "")]
if not photo:
    a.stuck(f"no photo in the picker: {a.texts()}")
x1, y1, x2, y2 = map(int, re.findall(r"\d+", photo[0].get("bounds")))
a.sh(f"input tap {(x1 + x2) // 2} {(y1 + y2) // 2}")
if a.see("התמונה מוכנה לשליחה", "Add", "Done", seconds=10) in ("Add", "Done"):
    a.tap("Add" if a.see("Add", seconds=1, fail=False) else "Done")
a.see("התמונה מוכנה לשליחה")
a.shot("21-picture-ready")
a.tap("שליחה", exact=True)
start = time.time()
b.see("תמונה,", "תמונה", seconds=60)
for _ in range(40):  # the button is also called "picture": wait for the bubble
    if sum(t == "תמונה" for t in b.texts()) >= 2:
        break
    time.sleep(1)
check("picture arrives", sum(t == "תמונה" for t in b.texts()) >= 2, f"{time.time() - start:.0f}s")
time.sleep(2)
b.shot("22-picture")
a.shot("22-picture")
pics = [n for n in b.nodes() if n.get("content-desc") == "תמונה"]
top = min(pics, key=lambda n: int(re.findall(r"\d+", n.get("bounds"))[1]))
x1, y1, x2, y2 = map(int, re.findall(r"\d+", top.get("bounds")))
b.sh(f"input tap {(x1 + x2) // 2} {(y1 + y2) // 2}")
b.see("סגירה")
b.shot("23-full-picture")
b.tap("סגירה", exact=True)

# ---- the app is closed: no permanent notification, and messages still come at once
b.key("BACK")
if not b.see("שיחה חדשה", seconds=6, fail=False):  # the first BACK only closed the keyboard
    b.key("BACK")
b.see("שיחה חדשה")
b.tap("הגדרות", exact=True)
b.see("הגרסה")
b.shot("30-settings")
woken = any("מגיעות מיד" in t for t in b.texts())
check("the phone has a wake address from Google", woken)
b.key("BACK")
delays = []
for i in range(6):
    closed = b.close_app()
    left = [x for x in b.alerts() if x[1]]
    if i == 0:
        check("the app is closed (no process)", closed)
        check("no permanent notification", not left, left or "")
    if i >= 3:
        b.key("SLEEP")
    t = send(a, f"closed {i}")
    delay = b.alert_after(f"closed {i}", t, 90)
    delays.append(delay)
    print("delay", i, delay, "screen", "off" if i >= 3 else "on", flush=True)
    if delay is None:
        break
    if i == 0:
        b.shot("31-heads-up"); time.sleep(8)  # the pop-up is gone, and the message is in the list
        b.sh("cmd statusbar expand-notifications"); b.shot("31-notification"); b.sh("cmd statusbar collapse")
    if i >= 3:
        b.key("WAKEUP"); b.sh("wm dismiss-keyguard")
check("app closed: every message arrives", len(delays) == 6 and all(d is not None for d in delays), ", ".join("-" if d is None else f"{d:.1f}s" for d in delays))
check("app closed: all within 15 seconds", all(d is not None and d < 15 for d in delays))
a.see("נמסרה", seconds=30)
check("delivered mark with the other app closed", True)

# deep sleep, the way a phone left on a table overnight gets there
b.close_app()
b.key("SLEEP")
b.sh("dumpsys battery unplug; dumpsys deviceidle enable; dumpsys deviceidle force-idle deep")
print("doze:", b.sh("dumpsys deviceidle get deep").strip())
t = send(a, "deep sleep")
delay = b.alert_after("deep sleep", t, 90)
check("app closed, phone in deep sleep", delay is not None, "-" if delay is None else f"{delay:.1f}s")
b.sh("dumpsys deviceidle unforce; dumpsys battery reset")
b.key("WAKEUP"); b.sh("wm dismiss-keyguard")

# ---- offline and back
b.sh("cmd connectivity airplane-mode enable")
time.sleep(4)
send(a, "while you were offline")
time.sleep(6)
marks = a.texts()
check("not marked delivered while the other phone is offline", "נשלחה" in marks)
a.shot("40-sent-only")
b.sh("cmd connectivity airplane-mode disable")
t = time.time()
delay = b.alert_after("while you were offline", t, 240)
check("arrives by itself when the phone is back online, app closed", delay is not None, "-" if delay is None else f"{delay:.0f}s")

# ---- no internet on the sender: an ordinary SMS
a.sh("svc wifi disable; svc data disable")
a.see("אין אינטרנט", seconds=40)
a.tap("הודעת SMS", exact=True)
a.type("sent as sms")
a.shot("41-offline-sender")
a.tap("שליחה", exact=True)
sms = False
for _ in range(20):
    sms = "sent as sms" in b.sh("content query --uri content://sms/inbox --projection address:body")
    if sms:
        break
    time.sleep(1)
check("no internet: the message arrives as an SMS in the phone's own app", sms)
time.sleep(2)
a.shot("42-sms-fallback")
a.sh("svc wifi enable; svc data enable")
a.see("צ'אט מוצפן", seconds=60)
check("the chat is back when the internet is back", True)

# ---- opening from the notification, deleting, leaving
b.sh(f"am start -W -n {PKG}/com.future.messages.ui.MainActivity")
b.see("שיחה חדשה")
b.shot("50-list")
b.tap("555", long=True)
b.see("למחוק את השיחה?")
b.shot("51-delete")
b.tap("ביטול", exact=True)
b.tap("הגדרות", exact=True)
b.tap("התנתקות מהצ'אט")
b.see("להתנתק מהצ'אט?")
b.shot("52-leave")
b.tap("התנתקות", exact=True)
b.see("הצ'אט של Future")
check("leaving the chat", True)
crash = [p.name for p in (a, b) if f"Process: {PKG}" in p.sh("logcat -d AndroidRuntime:E *:S")]
check("no crash", not crash, crash or "")
check.end()
