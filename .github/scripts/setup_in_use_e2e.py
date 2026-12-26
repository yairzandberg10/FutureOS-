#!/usr/bin/env python3
"""The first setup as an app on a phone that is already in use, on an emulator at 640x960, with keys only.

  setup_in_use_e2e.py <dir of apks> <setup apk | list> <out dir>

The FutureOS apps go in first and the phone gets a life of its own (contacts, a dark look, a name). Then the
setup is installed like any other app, from its file, or with "list" from the update list in Settings (that
needs the released apps, which the list was made for). It's opened from the home screen, walked through to the
end, left halfway, and walked through again, and after all that nothing on the phone may be different. Then a
real transfer: what a person refuses, and contact cards that do come in.
"""
import glob, json, os, re, subprocess, sys, time
import xml.etree.ElementTree as ET

APPS, SETUP, OUT = sys.argv[1:4]
FROM_LIST = SETUP == "list"
PKG, HOME = "com.future.setup", "com.future.futurelauncher"
os.makedirs(OUT, exist_ok=True)
problems = []
EN = json.load(open(os.path.join(os.path.dirname(__file__), "../../apps/Setup/app/src/main/assets/setup_i18n/en.json"), encoding="utf-8"))


def adb(*args, check=True, binary=False, timeout=300):
    r = subprocess.run(["adb", *args], capture_output=True, timeout=timeout)
    if check and r.returncode:
        raise RuntimeError(f"adb {' '.join(args)[:160]}: {(r.stderr or r.stdout).decode(errors='replace')[:600]}")
    return r.stdout if binary else r.stdout.decode(errors="replace")


def sh(command, check=False):
    return adb("shell", command, check=check).strip()


def shot(name, wait=1.2):
    time.sleep(wait)
    with open(f"{OUT}/{name}.png", "wb") as f:
        f.write(adb("exec-out", "screencap", "-p", binary=True))
    print("shot", name, flush=True)


def ui():
    for _ in range(6):
        sh("rm -f /sdcard/ui.xml; uiautomator dump /sdcard/ui.xml")
        x = sh("cat /sdcard/ui.xml")
        if "<hierarchy" in x:
            try:
                return list(ET.fromstring(x[x.index("<hierarchy"):]).iter("node"))
            except ET.ParseError:
                pass
        time.sleep(1)
    return []


def words(n):
    return " ".join(t for c in n.iter("node") for t in (c.get("text"), c.get("content-desc")) if t)


def texts():
    return [n.get("text") for n in ui() if n.get("text")]


def wait_text(part, seconds=40):
    end, seen = time.time() + seconds, []
    while time.time() < end:
        seen = texts()
        if any(p in t for t in seen for p in part.split("|")):
            return seen
        time.sleep(0.7)
    shot(f"stuck-{time.time():.0f}", 0)
    raise SystemExit(f"'{part}' did not appear; on screen: {seen}; top: {top()}")


def key(*names, gap=0.45):
    for n in names:
        sh(f"input keyevent KEYCODE_{n}")
        time.sleep(gap)


def ok(then, seconds=40):
    key("DPAD_CENTER")
    seen = wait_text(then, seconds)
    time.sleep(1.2)
    return seen


def turn_to(part, step, tries=7):
    for _ in range(tries):
        if any(part in t for t in texts()):
            return
        key(step)
        time.sleep(0.6)
    shot(f"stuck-{time.time():.0f}", 0)
    raise SystemExit(f"could not reach '{part}' with the arrows; screen: {texts()}")


def focused():
    """The words of the innermost thing that has the focus. The whole screen of a Compose app has it too."""
    return next((words(n) for n in reversed(ui()) if n.get("focused") == "true" and not any(c is not n and c.get("focused") == "true" for c in n.iter("node"))), "")


def box(n):
    return list(map(int, re.findall(r"\d+", n.get("bounds"))))


def top():
    return sh("dumpsys activity activities | grep -E 'topResumedActivity|mResumedActivity' | head -1")


def expect(what, good, detail=""):
    print(("OK   " if good else "FAIL ") + what + (f"  [{detail}]" if detail and not good else ""), flush=True)
    if not good:
        problems.append(f"{what} [{detail}]")


def boot():
    adb("wait-for-device")
    for _ in range(150):
        if sh("getprop sys.boot_completed; pm path android").startswith("1\npackage:"):
            break
        time.sleep(2)
    time.sleep(8)
    sh("input keyevent KEYCODE_WAKEUP; wm dismiss-keyguard; svc power stayon true; settings put global window_animation_scale 0;"
       "settings put global transition_animation_scale 0; settings put global animator_duration_scale 1")


def query(uri, projection=None):
    return [l for l in sh(f"content query --uri {uri}" + (f" --projection {projection}" if projection else "")).splitlines() if l.startswith("Row:")]


# Counters and clocks that Android itself moves all the time
MOVES = re.compile(r"boot_count|_time|time_|last_|timestamp|elapsed|network_|wifi_|uptime|battery|screen_brightness_float|"
                   r"zen_|usage|token|android_id|dropbox|sync|lru|autofill|package_verifier|low_battery|notification_|config|netstats|volume_")


def life():
    """Everything the setup could change on a new phone, as it is now."""
    out = {}
    for t in ("global", "secure", "system"):
        for line in sh(f"settings list {t}").splitlines():
            k, _, v = line.partition("=")
            if not MOVES.search(k):
                out[f"{t}/{k}"] = v
    out["look"] = "\n".join(query("content://com.future.futureui.theme/theme") or query("content://com.future.futureui.theme"))
    out["language"] = sh("getprop persist.sys.locale")
    out["home"] = sh("cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME").splitlines()[-1]
    out["contacts"] = "\n".join(sorted(query("content://com.android.contacts/contacts", "display_name")))
    out["bluetooth name"] = "\n".join(re.findall(r"^\s*name: .*", sh("dumpsys bluetooth_manager"), re.M)[:1])
    out["wallpaper"] = "\n".join(re.findall(r"id=\d+", sh("dumpsys wallpaper"))[:2])
    return out


def same(before, what):
    now = life()
    diff = {k: (before.get(k), now.get(k)) for k in set(before) | set(now) if before.get(k) != now.get(k)}
    expect(f"nothing on the phone changed {what}", not diff, str(diff)[:900])


HELLO = "המקש האמצעי|middle key|среднюю кнопку|الزر الأوسط"


def open_from_home():
    """The icon on the home screen, like a person: the pages with the arrows, and the middle key."""
    key("HOME"); time.sleep(1.5)
    for page in range(9):
        if any("סטאפ" in words(n) for n in ui()):
            break
        # From the edge of a page the arrow goes on to the next one
        key(*["DPAD_LEFT"] * 4, gap=0.25)
    shot("02-icon-on-home", 0.5)
    # The grid is four across and starts at the right. The focus stands on the first icon.
    icon = next((n for n in ui() if (n.get("text") or n.get("content-desc") or "").startswith("סטאפ")), None)
    if icon is None:
        return False
    x1, y1, x2, y2 = box(icon)
    rows = sorted({(box(n)[1] + box(n)[3]) // 2 // 40 for n in ui() if n.get("text") and box(n)[2] - box(n)[0] < 160})
    row = rows.index(min(rows, key=lambda r: abs(r - (y1 + y2) // 2 // 40)))
    key(*["DPAD_DOWN"] * row, *["DPAD_LEFT"] * int((640 - (x1 + x2) / 2) // 160), gap=0.4)
    shot("02-icon-chosen", 0.4)
    key("DPAD_CENTER"); time.sleep(3)
    return PKG in top()


def open_setup():
    sh(f"am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n {PKG}/.Look")


def answer(allow):
    """Android's own question, with keys."""
    wanted = "allow_button|allow_foreground_only_button|allow_one_time" if allow else "deny_button|deny_and_dont_ask"
    for _ in range(14):
        nodes = ui()
        if not any("permissioncontroller" in (n.get("package") or "") for n in nodes):
            return False
        at = next((n for n in nodes if n.get("focused") == "true"), None)
        if at is not None and re.search(wanted.split("|")[0] if allow else wanted, at.get("resource-id") or "") or \
           at is not None and allow and re.search(wanted, at.get("resource-id") or ""):
            key("DPAD_CENTER"); time.sleep(1)
            return True
        key("DPAD_DOWN", gap=0.3)
    raise SystemExit(f"could not answer Android's question: {texts()}")


def answers(allow, most=12):
    time.sleep(2)
    n = 0
    while n < most and answer(allow):
        n += 1
    return n


def install_from_list():
    """What the owner does on the phone: Settings, updates, check now, the new app, and Android's own question."""
    sh("am start -W -n com.future.settings/.MainActivity -a com.future.settings.action.OPEN_UPDATES")
    wait_text("בדוק עכשיו")
    key("DPAD_DOWN", "DPAD_UP")
    for _ in range(20):
        if "בדוק עכשיו" in focused():
            key("DPAD_CENTER"); break
        key("DPAD_DOWN")
    wait_text("סטאפ ראשוני", 120)
    shot("01-in-the-update-list")
    for _ in range(40):
        if "סטאפ ראשוני" in focused():
            key("DPAD_CENTER"); break
        key("DPAD_DOWN")
    for _ in range(60):
        time.sleep(3)
        if PKG in sh("pm list packages " + PKG):
            return
        f = focused()
        if re.search(r"\b(Install|Update)\b|התקנה|התקן", f):
            shot("01-android-asks", 0); key("DPAD_CENTER")
        elif "packageinstaller" in top():
            key("DPAD_RIGHT" if _ % 2 else "DPAD_DOWN")
    shot(f"stuck-{time.time():.0f}", 0)
    raise SystemExit(f"the setup was not installed from the list; screen {texts()}")


def main():
    adb("root", check=False); time.sleep(3); adb("wait-for-device")
    sh("setprop persist.sys.locale he-IL; setprop sys.boot_completed 0; stop; start"); time.sleep(8); boot()

    for apk in sorted(glob.glob(f"{APPS}/*.apk")):
        r = subprocess.run(["adb", "install", "-r", "-g", apk], capture_output=True, text=True)
        expect(f"{os.path.basename(apk)} is on the phone", "Success" in r.stdout, r.stdout + r.stderr)
    sh(f"cmd package set-home-activity {HOME}/.MainActivity; ime enable com.future.keyboard/.KeyboardService; ime set com.future.keyboard/.KeyboardService")
    sh("settings put global device_name 'Yossi phone'; settings put system screen_off_timeout 600000")
    sh("appops set com.future.settings REQUEST_INSTALL_PACKAGES allow")
    for name in ("אמא", "דוד", "Work"):
        sh("content insert --uri content://com.android.contacts/raw_contacts --bind account_type:n: --bind account_name:n:")
        i = max(int(m) for m in re.findall(r"_id=(\d+)", "\n".join(query("content://com.android.contacts/raw_contacts", "_id"))))
        sh(f"content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:{i} --bind mimetype:s:vnd.android.cursor.item/name --bind data1:s:'{name}'")
    key("HOME"); time.sleep(8); key("HOME")
    shot("00-phone-in-use")
    before = life()
    print("the look before:", before["look"][:300], flush=True)

    if FROM_LIST:
        install_from_list()
    else:
        adb("install", SETUP)
    time.sleep(6)
    asked = re.findall(r"(android\.permission\.\w+): granted=true, flags", sh(f"dumpsys package {PKG}"))
    expect("the setup got no permission by itself", not asked, str(asked))
    key("HOME"); time.sleep(2)
    expect("installing it does not open it", HOME in top(), top())

    for part in (whole_walk, halfway, transfer, other_ways, from_settings, finally_same, sold):
        print("---", part.__name__, flush=True)
        try:
            part(before)
        except (SystemExit, Exception) as e:
            shot(f"stuck-{part.__name__}", 0)
            problems.append(f"{part.__name__}: {e}")
            print("FAIL", part.__name__, e, flush=True)
            sh("am force-stop " + PKG); key("HOME"); time.sleep(2)

    crash = sh("logcat -d -b crash")
    expect("nothing crashed", PKG not in crash and HOME not in crash, crash[-1500:])
    print("films and code:\n" + sh("logcat -d -s Setup:I FutureUpdate:I Receiver:W | tail -60"))
    if problems:
        raise SystemExit("PROBLEMS\n" + "\n".join(problems))
    print("ALL OK")


def whole_walk(before):
    """All the way, in another language."""
    opened = open_from_home()
    expect("its icon opens it from the home screen", opened)
    if not opened:
        open_setup()
    wait_text(HELLO)
    shot("03-hello", 2)
    key("BACK"); time.sleep(2)
    expect("back on the first screen goes home", HOME in top(), top())
    open_setup()
    wait_text(HELLO); time.sleep(1)
    sh(f"dumpsys gfxinfo {PKG} reset")
    ok("בחרו שפה|Choose a language")
    shot("04-language")
    key("DPAD_DOWN")
    ok(EN["איך קוראים לכם?"])
    sh("input text Dana"); shot("05-name-english")
    key("ENTER"); wait_text(EN["מאיזה טלפון עוברים?"]); shot("06-which-phone", 2)
    for i in range(4):
        key("DPAD_RIGHT", gap=0.9)
    wait_text(EN["בלי להעביר"])
    ok(EN["בהיר או כהה?"])
    key("DPAD_RIGHT"); shot("07-dark", 1.5)
    ok(EN["גודל הטקסט"])
    key("DPAD_RIGHT"); shot("08-size")
    ok(EN["מוכן, {0}"].replace("{0}", "Dana"))
    shot("09-ready")
    memory = sh(f"dumpsys meminfo {PKG}")
    key("DPAD_CENTER"); time.sleep(0.9); shot("10-flying", 0)
    time.sleep(5)
    expect("the end of the setup is the home screen", HOME in top(), top())
    shot("11-home")
    same(before, "after a whole walk through the setup")
    frames = sh(f"dumpsys gfxinfo {PKG}")
    print("\n".join(l for l in frames.splitlines() if re.search(r"Total frames|Janky|percentile|missed", l, re.I)))
    print("\n".join(l for l in memory.splitlines() if re.search(r"TOTAL|Native Heap|Graphics|Dalvik Heap", l)))



def halfway(before):
    open_setup()
    wait_text(HELLO); time.sleep(1)
    ok("בחרו שפה|Choose a language")
    ok("איך קוראים לכם")
    expect("a second walk starts empty", not any("Dana" in t for t in texts()))
    key("HOME"); time.sleep(2)
    expect("the home key leaves halfway", HOME in top(), top())
    open_setup()
    wait_text(HELLO); time.sleep(1)
    key("BACK"); time.sleep(2)
    expect("and back leaves again", HOME in top(), top())
    same(before, "after leaving halfway")



def transfer(before):
    """A real one, only when it's asked for."""
    print("prepared code:", sh("logcat -d -s Setup:I | grep prepare"), "|", sh(f"dumpsys package dexopt | grep -A4 '\\[{PKG}\\]'"), flush=True)
    open_setup()
    wait_text(HELLO); time.sleep(1)
    ok("בחרו שפה|Choose a language"); ok("איך קוראים לכם")
    key("ENTER"); wait_text("מאיזה טלפון עוברים"); time.sleep(1)
    turn_to("נוקיה", "DPAD_LEFT"); time.sleep(1)
    ok("איך מחברים"); turn_to("כרטיס SIM", "DPAD_LEFT"); time.sleep(0.8)
    ok("פתחו אנשי קשר"); ok("אפשרויות, העתקה"); ok("מהטלפון ל-SIM"); ok("העבירו את ה-SIM")
    key("DPAD_CENTER")
    shot("12-android-asks", 2)
    expect("Android asks before a real transfer", answers(False, 1) == 1, str(texts()))
    wait_text("חסר אישור"); shot("13-refused")
    ok("העבירו את ה-SIM"); key("DPAD_CENTER")
    answers(True)
    wait_text("לא נמצא מה להעביר|הכול כאן|כמעט הכול"); shot("14-sim")
    key("BACK"); wait_text("איך מחברים"); time.sleep(1)

    card = "BEGIN:VCARD\nVERSION:3.0\nFN:{}\nTEL;TYPE=CELL:{}\nEND:VCARD\n"
    with open("/tmp/cards.vcf", "w", encoding="utf-8") as f:
        f.write(card.format("רחל כהן", "0501234567") + card.format("Noam Levi", "0527654321"))
    adb("push", "/tmp/cards.vcf", "/sdcard/Download/cards.vcf")
    turn_to("שליחת אנשי קשר", "DPAD_LEFT"); time.sleep(0.8)
    ok("פתחו איש קשר"); ok("שלחו בבלוטות'"); seen = ok("בחרו")
    expect("the guide says this phone's own name", any("Yossi phone" in t for t in seen), str(seen))
    shot("15-own-name")
    ok("אשרו כאן את הקובץ"); key("DPAD_CENTER")
    answers(True)
    time.sleep(2)
    if "settings" in top().lower():
        shot("16-all-files", 0)
        for _ in range(8):
            at = next((n for n in ui() if n.get("focused") == "true"), None)
            if at is not None and any("Switch" in (c.get("class") or "") for c in at.iter("node")):
                key("DPAD_CENTER"); break
            key("DPAD_DOWN")
        time.sleep(1); key("BACK")
    wait_text("הכול כאן|כמעט הכול|לא נמצא"); shot("17-cards", 2.5)
    now = life()["contacts"]
    expect("the contact cards came in", "רחל כהן" in now and "Noam Levi" in now, now)
    expect("and everyone who was there stayed", all(n in now for n in ("אמא", "דוד", "Work")), now)
    key("BACK"); time.sleep(1)



def other_ways(before):
    """The code for the app on the old phone, over the Wi-Fi of this one, and Bluetooth."""
    open_setup()
    wait_text(HELLO); time.sleep(1)
    ok("בחרו שפה|Choose a language"); ok("איך קוראים לכם")
    key("ENTER"); wait_text("מאיזה טלפון עוברים"); time.sleep(1)
    turn_to("אנדרואיד", "DPAD_RIGHT"); time.sleep(1)
    ok("איך מחברים"); ok("התקינו בו"); ok("פתחו ובחרו"); key("DPAD_CENTER")
    answers(True)
    wait_text("סרקו מהטלפון הישן|לא נפתח חיבור"); shot("18-code", 2)
    key("BACK"); time.sleep(2)
    expect("back stops waiting", not any("סרקו" in t for t in texts()), str(texts()))
    turn_to("איך מחברים", "BACK", 4); turn_to("בלוטות'", "DPAD_LEFT"); time.sleep(0.8)
    ok("הפעילו בו"); ok("אשרו את אותו"); key("DPAD_CENTER")
    answers(True)
    wait_text("בחרו את הטלפון הישן|הבלוטות' לא נדלק"); shot("19-bluetooth", 2)
    key("HOME"); time.sleep(2)
    expect("the home key leaves a transfer too", HOME in top(), top())



def from_settings(before):
    """Without the rest of the setup."""
    sh("am force-stop " + PKG)
    sh("am start -a com.future.setup.action.TRANSFER -p " + PKG)
    wait_text("מאיזה טלפון עוברים"); shot("20-from-settings", 2)
    key("BACK"); time.sleep(2)
    expect("back leaves it", PKG not in top(), top())



def finally_same(before):
    left = life()
    changed = {k: (before.get(k), left.get(k)) for k in set(before) | set(left) if k != "contacts" and before.get(k) != left.get(k) and "location" not in k and "bluetooth" not in k}
    expect("a transfer of contacts changed only contacts", not changed, str(changed)[:900])



def sold(before):
    sh("settings put global futureos_setup_done 1; am force-stop " + HOME); key("HOME"); time.sleep(6)
    seen = []
    for _ in range(9):
        seen += texts(); key(*["DPAD_LEFT"] * 4, gap=0.2)
    expect("a phone that is sold has no icon for it", not any("סטאפ" in t for t in seen), str(seen)[:400])
    sh("am start -a com.future.setup.action.FIRST_SETUP -p " + PKG); time.sleep(3)
    expect("and its setup stays closed once it is done", PKG not in top(), top())
    sh("settings delete global futureos_setup_done")


try:
    main()
except (SystemExit, Exception):
    with open(f"{OUT}/logcat.txt", "w") as f:
        f.write(sh("logcat -d -t 6000"))
    print("--- crashes\n" + sh("logcat -d -b crash -t 80")[-5000:])
    print(sh("logcat -d -s Setup:I FutureUpdate:I Receiver:W | tail -40"))
    raise
