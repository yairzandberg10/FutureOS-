#!/usr/bin/env python3
"""End to end: an old Android phone and a new Future Phone, both on emulators.

  transfer_e2e.py <old serial> <new serial> <transfer apk> <setup apk> <launcher apk> <futureui apk> <out dir>

The old phone is filled with contacts, calls, messages, events and files (one of them an app dressed
as a photo). The new one goes through the whole first setup with keys only. At the end the new phone's
own databases are compared with what the old one had. Every screen is photographed.
"""
import json, os, re, subprocess, sys, time, zipfile
import xml.etree.ElementTree as ET

from PIL import Image

OLD, NEW, TRANSFER, SETUP, LAUNCHER, FUTUREUI, OUT = sys.argv[1:8]
os.makedirs(OUT, exist_ok=True)
problems = []


def adb(serial, *args, check=True, binary=False, timeout=180):
    r = subprocess.run(["adb", "-s", serial, *args], capture_output=True, timeout=timeout)
    if check and r.returncode:
        raise RuntimeError(f"adb {' '.join(args)[:160]}: {(r.stderr or r.stdout).decode(errors='replace')[:600]}")
    return r.stdout if binary else r.stdout.decode(errors="replace")


def sh(serial, command, check=True):
    return adb(serial, "shell", command, check=check)


def shot(serial, name):
    time.sleep(0.8)
    with open(f"{OUT}/{name}.png", "wb") as f:
        f.write(adb(serial, "exec-out", "screencap", "-p", binary=True))
    print("shot", name, flush=True)


def ui(serial):
    for _ in range(6):
        sh(serial, "rm -f /sdcard/ui.xml; uiautomator dump /sdcard/ui.xml", check=False)
        x = sh(serial, "cat /sdcard/ui.xml", check=False)
        if "<hierarchy" in x:
            try:
                return list(ET.fromstring(x[x.index("<hierarchy"):]).iter("node"))
            except ET.ParseError:
                pass
        time.sleep(1)
    return []


def texts(serial):
    return [n.get("text") for n in ui(serial) if n.get("text")]


def wait_text(serial, part, seconds=60):
    end = time.time() + seconds
    seen = []
    while time.time() < end:
        seen = texts(serial)
        if any(part in t for t in seen):
            return seen
        time.sleep(1)
    shot(serial, f"stuck-{'old' if serial == OLD else 'new'}")
    print(sh(serial, "logcat -d -t 400 *:W", check=False)[-12000:])
    raise SystemExit(f"'{part}' did not appear on {serial}; on screen: {seen}")


def key(*names, serial=NEW):
    for n in names:
        sh(serial, f"input keyevent KEYCODE_{n}")
        time.sleep(0.35)


def focused(serial=NEW):
    """The text inside whatever has the focus."""
    for n in ui(serial):
        if n.get("focused") == "true":
            t = " ".join(c.get("text") for c in n.iter("node") if c.get("text"))
            if t:
                return t
    return ""


def pick(part, serial=NEW, tries=14, step="DPAD_DOWN"):
    """Walks to a row or button with the keys and presses OK, like a person does."""
    for _ in range(tries):
        f = focused(serial)
        if part in f:
            key("DPAD_CENTER", serial=serial)
            return
        key(step, serial=serial)
    shot(serial, "stuck-pick")
    raise SystemExit(f"could not reach '{part}' with keys; focus is on '{focused(serial)}', screen: {texts(serial)}")


def tap(part, serial=OLD, tries=8):
    for i in range(tries):
        for n in ui(serial):
            if part in (n.get("text") or "") or n.get("resource-id") == part:
                x1, y1, x2, y2 = map(int, re.findall(r"\d+", n.get("bounds")))
                sh(serial, f"input tap {(x1 + x2) // 2} {(y1 + y2) // 2}")
                time.sleep(1)
                return
        time.sleep(1)
    shot(serial, "stuck-tap")
    raise SystemExit(f"no '{part}' on the old phone; screen: {texts(serial)}")


def expect(what, got, want):
    ok = got == want
    print(("OK   " if ok else "FAIL ") + f"{what}: {got}" + ("" if ok else f" (expected {want})"), flush=True)
    if not ok:
        problems.append(f"{what}: {got}, expected {want}")


def insert(uri, *binds):
    out = sh(OLD, f"content insert --uri '{uri}' " + " ".join(f"--bind {b}" for b in binds), check=False)
    if "rror" in out or "xception" in out:
        raise RuntimeError(f"{uri}: {out[:800]}")


def rows(serial, uri, projection, where=None):
    out = sh(serial, f"content query --uri {uri} --projection {projection}" + (f" --where \"{where}\"" if where else ""))
    return [l for l in out.splitlines() if l.startswith("Row:")]


def hebrew(serial):
    adb(serial, "root", check=False)
    time.sleep(3)
    adb(serial, "wait-for-device")
    sh(serial, "setprop persist.sys.locale he-IL; setprop sys.boot_completed 0; stop; start")
    time.sleep(8)
    boot(serial)


def boot(serial):
    end = time.time() + 300
    while time.time() < end:
        if sh(serial, "getprop sys.boot_completed; pm path android", check=False).startswith("1\npackage:"):
            break
        time.sleep(2)
    time.sleep(6)
    sh(serial, "input keyevent KEYCODE_WAKEUP; wm dismiss-keyguard; settings put global window_animation_scale 0; settings put global transition_animation_scale 0", check=False)


# ---------- the old phone ----------

NAMES = [("משה כהן", "050-1111111"), ("שרה לוי", "052-2222222"), ("דוד המלך", "+972 54 333 3333"), ("Rivka Stern", "02-9999999"), ("גן הילדים", "03-7777777")]


def fill_old():
    raw = "content://com.android.contacts/raw_contacts"
    data = "content://com.android.contacts/data"
    for i, (name, number) in enumerate(NAMES):
        insert(raw, "account_type:n:", "account_name:n:")
        rid = max(int(re.search(r"_id=(\d+)", r).group(1)) for r in rows(OLD, raw, "_id"))
        insert(data, f"raw_contact_id:i:{rid}", f"mimetype:s:vnd.android.cursor.item/name", f"data1:s:'{name}'")
        insert(data, f"raw_contact_id:i:{rid}", f"mimetype:s:vnd.android.cursor.item/phone_v2", f"data1:s:'{number}'", f"data2:i:2")
    now = int(time.time()) * 1000
    for i, (_, number) in enumerate(NAMES[:4]):
        sh(OLD, f"content insert --uri content://call_log/calls --bind number:s:'{number}' --bind date:l:{now - (i + 1) * 3600_000} --bind duration:l:{30 * i} --bind type:i:{i % 3 + 1}")
    for i, (n, text) in enumerate([("0501111111", "Shabbat shalom"), ("0522222222", "The bus leaves at 7:15"), ("0543333333", "Call me")]):
        adb(OLD, "emu", "sms", "send", n, text)
        time.sleep(1)
    cal = "content://com.android.calendar"
    who = "caller_is_syncadapter=true&account_name=Old&account_type=LOCAL"
    sh(OLD, f"content insert --uri '{cal}/calendars?{who}' --bind account_name:s:Old --bind account_type:s:LOCAL --bind name:s:Old --bind calendar_displayName:s:Old --bind calendar_access_level:i:700 --bind ownerAccount:s:Old --bind visible:i:1 --bind sync_events:i:1")
    cid = re.search(r"_id=(\d+)", rows(OLD, f"{cal}/calendars", "_id")[-1]).group(1)
    sh(OLD, f"content insert --uri {cal}/events --bind calendar_id:i:{cid} --bind title:s:'חתונה של דודה' --bind dtstart:l:{now + 86400_000} --bind dtend:l:{now + 90000_000} --bind eventTimezone:s:Asia/Jerusalem")
    sh(OLD, f"content insert --uri {cal}/events --bind calendar_id:i:{cid} --bind title:s:'חוג' --bind dtstart:l:{now + 7200_000} --bind duration:s:PT3600S --bind rrule:s:'FREQ=WEEKLY;COUNT=10' --bind eventTimezone:s:Asia/Jerusalem")
    sh(OLD, "settings put system screen_brightness_mode 0; settings put system screen_brightness 200; settings put system screen_off_timeout 120000; settings put system time_12_24 24")

    work = "/tmp/old-phone"
    os.makedirs(work, exist_ok=True)
    from PIL import Image, ImageDraw
    for i in range(6):
        im = Image.new("RGB", (1600, 1200), (40 + 30 * i, 90, 180 - 20 * i))
        ImageDraw.Draw(im).ellipse((300 + 60 * i, 200, 1100, 1000), fill=(240, 200, 60 + 30 * i))
        im.save(f"{work}/IMG_{i}.jpg", quality=92)
    # An app inside a photo: a real picture with a whole APK glued to its end, which Android would install.
    with open(f"{work}/IMG_party.jpg", "wb") as f:
        f.write(open(f"{work}/IMG_0.jpg", "rb").read() + open(TRANSFER, "rb").read())
    subprocess.run(f"ffmpeg -loglevel error -y -f lavfi -i testsrc=size=640x480:rate=24:duration=3 -pix_fmt yuv420p {work}/VID_1.mp4; ffmpeg -loglevel error -y -f lavfi -i sine=frequency=440:duration=4 -metadata title=Niggun {work}/niggun.mp3", shell=True, check=True)
    open(f"{work}/recipe.txt", "w").write("Challah: flour, water, yeast\n")
    with zipfile.ZipFile(f"{work}/game.docx", "w") as z:
        z.writestr("AndroidManifest.xml", "x"); z.writestr("classes.dex", "dex\n035")
    sh(OLD, "mkdir -p /sdcard/DCIM/Camera /sdcard/Movies /sdcard/Music /sdcard/Documents")
    for f in sorted(os.listdir(work)):
        d = {"jpg": "DCIM/Camera", "mp4": "DCIM/Camera", "mp3": "Music"}.get(f.rsplit(".", 1)[1], "Documents")
        adb(OLD, "push", f"{work}/{f}", f"/sdcard/{d}/{f}")
    sh(OLD, "content call --uri content://media --method scan_volume --arg external_primary", check=False)
    time.sleep(6)
    print("photos on the old phone:", len(rows(OLD, "content://media/external/images/media", "_display_name")))


# ---------- the new phone, for the first time ----------

def first_boot():
    """The setup as part of the system, and the launcher as the only home screen: turning on leads to the setup."""
    def root():
        adb(NEW, "root", check=False); time.sleep(3); adb(NEW, "wait-for-device")

    root()
    print(sh(NEW, "avbctl disable-verification", check=False), adb(NEW, "disable-verity", check=False))
    for _ in range(3):
        adb(NEW, "reboot"); time.sleep(10); adb(NEW, "wait-for-device"); boot(NEW); root()
        r = subprocess.run(["adb", "-s", NEW, "remount"], capture_output=True, text=True)
        print("remount:", r.stdout, r.stderr)
        if "ok" in sh(NEW, "touch /system/app/.t && rm /system/app/.t && echo ok", check=False):
            break
    sh(NEW, "mkdir -p /system/app/Setup")
    adb(NEW, "push", SETUP, "/system/app/Setup/Setup.apk")
    sh(NEW, "chmod 755 /system/app/Setup; chmod 644 /system/app/Setup/Setup.apk; setprop persist.sys.locale he-IL")
    # FutureUI holds the look of all the apps: dark or light, and the text size.
    adb(NEW, "install", "-r", "-g", FUTUREUI)
    adb(NEW, "reboot"); time.sleep(10); adb(NEW, "wait-for-device"); boot(NEW)
    # The phone has real keys and no navigation bar.
    root()
    sh(NEW, "setprop qemu.hw.mainkeys 1; setprop sys.boot_completed 0; stop; start", check=False); time.sleep(8); boot(NEW)
    adb(NEW, "install", "-r", "-g", LAUNCHER)
    # In the ROM the setup exempts itself for calls and messages (platform signature). Here an update from
    # adb does it, and the app is still the system's own.
    adb(NEW, "install", "-r", "-g", SETUP)
    P = "com.future.setup"
    for p in "READ_CONTACTS WRITE_CONTACTS READ_CALL_LOG WRITE_CALL_LOG READ_SMS READ_CALENDAR WRITE_CALENDAR READ_EXTERNAL_STORAGE ACCESS_FINE_LOCATION ACCESS_COARSE_LOCATION BLUETOOTH_CONNECT BLUETOOTH_SCAN WRITE_SECURE_SETTINGS".split():
        sh(NEW, f"pm grant {P} android.permission.{p}", check=False)
    # On the phone these come with the platform signature.
    for op in "WRITE_SMS MANAGE_EXTERNAL_STORAGE WRITE_SETTINGS".split():
        sh(NEW, f"appops set {P} {op} allow")
    print(sh(NEW, "cmd package set-home-activity com.future.futurelauncher/.MainActivity", check=False))
    sh(NEW, "wm size 640x960; wm density 320")
    time.sleep(2)
    key("HOME")


def wizard_until_code():
    wait_text(NEW, "בחרו שפה")
    print("the launcher opened the setup")
    # The first arrow takes an emulator out of touch mode; the phone is never in it.
    key("DPAD_DOWN", "DPAD_UP")
    shot(NEW, "new-01-language")
    pick("עברית")
    wait_text(NEW, "השם שלכם")
    time.sleep(2)
    expect("the question stays above the keyboard", any("איך קוראים לכם" in t for t in texts(NEW)), True)
    sh(NEW, "input text Yair")
    shot(NEW, "new-02-name")
    key("ENTER")
    wait_text(NEW, "שום דבר לא נמחק")
    shot(NEW, "new-03-which-phone")
    # Every phone's ways and instructions, so that each screen is seen once.
    for source, file in [("אייפון", "iphone"), ("נוקיה", "nokia"), ("נבי C1", "navi"), ("סמסונג", "galaxy")]:
        for _ in range(8): key("DPAD_UP")
        pick(source)
        wait_text(NEW, "איך להעביר")
        shot(NEW, f"new-04-{file}")
        titles = {"iphone": ["עם האפליקציה לאייפון", "בלוטות', בלי אפליקציה"], "nokia": ["דרך כרטיס ה-SIM"], "navi": ["שליחת אנשי קשר"], "galaxy": ["עם האפליקציה וכבל"]}[file]
        for i, t in enumerate(titles):
            for _ in range(5): key("DPAD_UP")
            pick(t)
            wait_text(NEW, "עובר:")
            shot(NEW, f"new-05-{file}-{i + 1}")
            key("BACK")
            wait_text(NEW, "איך להעביר")
        if file != "galaxy":
            key("BACK")
            wait_text(NEW, "שום דבר לא נמחק")
    for _ in range(5): key("DPAD_UP")
    pick("עם האפליקציה, בלי כבל")
    wait_text(NEW, "עובר:")
    shot(NEW, "new-06-steps")
    pick("התחלה")
    seen = wait_text(NEW, "סרקו מהטלפון הישן", 40)
    shot(NEW, "new-07-code")
    code = next(m.group(0) for t in seen for m in [re.search(r"[2-9A-Z]{4}( [2-9A-Z]{4}){3}", t)] if m)
    port = 47800
    adb(NEW, "forward", f"tcp:{port}", f"tcp:{port}")
    return code.replace(" ", "")


def old_until_connected(code):
    adb(OLD, "install", "-r", "-g", TRANSFER)
    sh(OLD, "appops set com.future.transfer MANAGE_EXTERNAL_STORAGE allow")
    sh(OLD, "cmd locale set-app-locales com.future.transfer --user 0 --locales he-IL", check=False)
    sh(OLD, "am start -W -n com.future.transfer/.MainActivity")
    wait_text(OLD, "מתחילים")
    shot(OLD, "old-01-welcome")
    tap("מתחילים")
    wait_text(OLD, "מה להעביר")
    time.sleep(4)
    shot(OLD, "old-02-choose")
    tap("המשך")
    wait_text(OLD, "סרקו את הקוד")
    shot(OLD, "old-03-scan")
    tap("הקלדת הקוד")
    # A wrong code first: the new phone has to turn it away and go on waiting.
    wrong = ("A" if code[0] != "A" else "B") + code[1:]
    connect(wrong)
    wait_text(OLD, "הקוד לא מתאים", 40)
    shot(OLD, "old-04-wrong-code")
    wait_text(NEW, "מישהו ניסה", 20)
    shot(NEW, "new-08-wrong-code")
    tap("ניסיון נוסף")
    time.sleep(1)
    if not any("הקוד מהמסך" in t for t in texts(OLD)):
        tap("הקלדת הקוד")
    connect(code, shoot=True)


def connect(code, shoot=False):
    tap("code"); sh(OLD, f"input text {code}")
    key("BACK", serial=OLD)  # the keyboard covers the second field
    tap("address"); sh(OLD, "input text 10.0.2.2:47800")
    key("BACK", serial=OLD)
    if shoot:
        shot(OLD, "old-05-code")
    tap("התחברות")


def main():
    hebrew(OLD)
    fill_old()
    first_boot()
    code = wizard_until_code()
    old_until_connected(code)
    for i in range(3):
        shot(NEW, f"new-09-moving-{i}")
        shot(OLD, f"old-06-moving-{i}")
    wait_text(NEW, "ההעברה הסתיימה", 240)
    shot(NEW, "new-10-result")
    wait_text(OLD, "ההעברה הסתיימה", 30)
    shot(OLD, "old-07-done")
    check()
    pick("המשך", step="DPAD_LEFT")
    wait_text(NEW, "איך זה ייראה")
    shot(NEW, "new-11-look")
    # The old phone was light, and that moved too.
    expect("the look moved", any("בהיר" in t for t in texts(NEW)), True)
    for _ in range(4): key("DPAD_UP")
    pick("מראה")
    time.sleep(1.5)
    expect("dark", any("כהה" in t for t in texts(NEW)), True)
    shot(NEW, "new-11-look-dark")
    top = Image.open(f"{OUT}/new-11-look-dark.png").convert("L").crop((0, 0, 640, 45))
    expect("the status bar can be read on black", top.getextrema()[1] > 150, True)
    pick("גודל הטקסט")
    time.sleep(1.5)
    expect("larger text", any(t == "גדול" for t in texts(NEW)), True)
    shot(NEW, "new-11-look-large")
    for _ in range(3): pick("גודל הטקסט"); time.sleep(1)
    expect("regular text again", any(t == "רגיל" for t in texts(NEW)), True)
    pick("המשך")
    wait_text(NEW, "הכול מוכן")
    shot(NEW, "new-12-ready")
    pick("להתחיל")
    time.sleep(6)
    top = sh(NEW, "dumpsys activity activities | grep -E 'topResumedActivity|mResumedActivity' | head -1", check=False)
    expect("the home screen opens after the setup", "com.future.futurelauncher" in top, True)
    expect("the phone is marked as set up", sh(NEW, "settings get global futureos_setup_done").strip(), "1")
    shot(NEW, "new-13-home")
    key("HOME"); time.sleep(3)
    top = sh(NEW, "dumpsys activity activities | grep -E 'topResumedActivity|mResumedActivity' | head -1", check=False)
    expect("the setup does not come back", "com.future.futurelauncher" in top, True)
    # From Settings, later: the same move again, and nothing may come in twice.
    sh(NEW, "am start -a com.future.setup.action.TRANSFER -p com.future.setup")
    wait_text(NEW, "שום דבר לא נמחק")
    shot(NEW, "new-14-from-settings")
    if problems:
        print("\n".join(["", "PROBLEMS"] + problems))
        sys.exit(1)
    print("ALL OK")


def check():
    time.sleep(3)
    names = {re.search(r"display_name=(.*)$", r).group(1) for r in rows(NEW, "content://com.android.contacts/contacts", "display_name")}
    expect("contacts", sorted(names), sorted(n for n, _ in NAMES))
    numbers = [re.sub(r"\D", "", re.search(r"data1=(.*)$", r).group(1))[-9:] for r in rows(NEW, "content://com.android.contacts/data/phones", "data1")]
    expect("numbers", sorted(numbers), sorted(re.sub(r"\D", "", n)[-9:] for _, n in NAMES))
    expect("calls", len(rows(NEW, "content://call_log/calls", "number")), 4)
    sms = {re.search(r"body=(.*)$", r).group(1) for r in rows(NEW, "content://sms", "body")}
    expect("messages", sorted(sms), sorted({"Shabbat shalom", "The bus leaves at 7:15", "Call me"}))
    events = {re.search(r"title=(.*)$", r).group(1) for r in rows(NEW, "content://com.android.calendar/events", "title")}
    expect("events", sorted(events), sorted({"חתונה של דודה", "חוג"}))
    images = {re.search(r"_display_name=(.*)$", r).group(1) for r in rows(NEW, "content://media/external/images/media", "_display_name")}
    expect("photos", sorted(i for i in images if i.startswith("IMG_")), [f"IMG_{i}.jpg" for i in range(6)])
    for name, folder in [("VID_1.mp4", "DCIM/Camera"), ("niggun.mp3", "Music"), ("recipe.txt", "Documents"), ("IMG_3.jpg", "DCIM/Camera")]:
        src = {"DCIM/Camera": "DCIM/Camera", "Music": "Music", "Documents": "Documents"}[folder]
        a = sh(OLD, f"sha256sum /sdcard/{src}/{name}").split()[0]
        b = (sh(NEW, f"sha256sum /sdcard/{folder}/{name}", check=False).split() or ["missing"])[0]
        expect(f"{name} is the same file", b, a)
    everything = sh(NEW, "find /sdcard -type f", check=False)
    expect("the app inside a photo stayed out", "IMG_party" in everything or "game.docx" in everything, False)
    expect("screen timeout", sh(NEW, "settings get system screen_off_timeout").strip(), "120000")
    expect("brightness", sh(NEW, "settings get system screen_brightness").strip(), "200")
    json.dump(problems, open(f"{OUT}/problems.json", "w"), ensure_ascii=False, indent=1)


try:
    main()
except (SystemExit, Exception):
    for s, n in ((NEW, "new"), (OLD, "old")):
        try:
            open(f"{OUT}/logcat-{n}.txt", "w").write(sh(s, "logcat -d -t 4000", check=False))
            print(f"--- {n}: crashes\n" + sh(s, "logcat -d -b crash -t 80", check=False)[-5000:])
        except Exception:
            pass
    raise
