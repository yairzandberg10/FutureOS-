#!/usr/bin/env python3
"""The flash kit on an emulator that has just been wiped, the same way it runs on a phone after the GSI.

  flash_kit_e2e.py <kit dir> <old Clock apk> <out dir> [--setup] [--release-signed]

Runs the kit's own install_apps.ps1, then checks: a damaged kit installs nothing, all apps get in, FutureOS
is the default, the first setup opens, ends, and stays closed after a restart and after a second install.
--setup          the launcher in the kit opens the setup of a kit (FirstSetup.kt)
--release-signed the kit holds the real releases: an update through Settings must succeed. Without it the
                 kit was signed with another key, and Settings must refuse the update.
"""
import os
import re
import shutil
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

KIT, OLD_CLOCK, OUT = sys.argv[1:4]
SETUP, RELEASED = "--setup" in sys.argv, "--release-signed" in sys.argv
os.makedirs(OUT, exist_ok=True)
problems = []


def adb(*args, check=True, binary=False, timeout=300):
    r = subprocess.run(["adb", *args], capture_output=True, timeout=timeout)
    if check and r.returncode:
        raise RuntimeError(f"adb {' '.join(args)[:160]}: {(r.stderr or r.stdout).decode(errors='replace')[:600]}")
    return r.stdout if binary else (r.stdout + (b"" if check else r.stderr)).decode(errors="replace")


def sh(command, check=False):
    return adb("shell", command, check=check).strip()


def shot(name):
    time.sleep(1)
    with open(f"{OUT}/{name}.png", "wb") as f:
        f.write(adb("exec-out", "screencap", "-p", binary=True))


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


def texts():
    return [n.get("text") for n in ui() if n.get("text")]


def wait_text(part, seconds=60):
    end, seen = time.time() + seconds, []
    while time.time() < end:
        seen = texts()
        if any(p in t for t in seen for p in part.split("|")):
            return seen
        time.sleep(1)
    shot("stuck")
    raise SystemExit(f"'{part}' did not appear; on screen: {seen}; top: {top()}")


def key(*names):
    for n in names:
        sh(f"input keyevent KEYCODE_{n}")
        time.sleep(0.4)


def focused():
    for n in ui():
        if n.get("focused") == "true":
            t = " ".join(c.get("text") for c in n.iter("node") if c.get("text"))
            if t:
                return t
    return ""


def pick(part, tries=20, step="DPAD_DOWN"):
    for _ in range(tries):
        if any(p in focused() for p in part.split("|")):
            key("DPAD_CENTER")
            return
        key(step)
    shot("stuck-pick")
    raise SystemExit(f"could not reach '{part}' with keys; focus: '{focused()}', screen: {texts()}")


def top():
    return sh("dumpsys activity activities | grep -E 'topResumedActivity|mResumedActivity' | head -1")


def expect(what, ok, detail=""):
    print(("OK   " if ok else "FAIL ") + what + (f"  [{detail}]" if detail and not ok else ""), flush=True)
    if not ok:
        problems.append(what)


def install_kit():
    r = subprocess.run(["pwsh", "-NoProfile", "-File", f"{KIT}/install_apps.ps1"], env={**os.environ, "ADB": "adb"},
                       capture_output=True, text=True, timeout=1500)
    print(r.stdout[-3500:], r.stderr[-1500:], flush=True)
    time.sleep(6)
    return r.returncode, r.stdout


def installed():
    return set(re.findall(r"package:(com\.future\.\S+)", sh("pm list packages com.future.")))


def version(pkg):
    m = re.search(r"versionCode=(\d+)", sh(f"dumpsys package {pkg}"))
    return int(m.group(1)) if m else None


def boot():
    adb("wait-for-device")
    for _ in range(150):
        if sh("getprop sys.boot_completed") == "1":
            break
        time.sleep(2)
    time.sleep(15)
    key("WAKEUP")
    sh("wm dismiss-keyguard")
    time.sleep(3)


def wizard():
    """The setup has one question on a screen. The middle key answers it, and the arrows change the answer."""
    def ok(then):
        key("DPAD_CENTER")
        wait_text(then)
        time.sleep(1.5)

    # The kit takes the released setup, which may still be the one before the new design.
    if any("בחרו שפה" in t for t in wait_text("המקש האמצעי|middle key|בחרו שפה")):
        return wizard_of_lists()
    time.sleep(1.5)
    shot("01-setup-opened")
    ok("בחרו שפה|Choose a language")
    key("DPAD_UP", "DPAD_UP", "DPAD_UP")  # Hebrew is the first of the four
    ok("איך קוראים לכם")
    sh("input text Yair")
    key("ENTER")
    wait_text("מאיזה טלפון עוברים")
    time.sleep(1.5)
    shot("02-which-phone")
    for _ in range(4):
        key("DPAD_LEFT")
    wait_text("בלי להעביר")
    ok("בהיר או כהה")
    ok("גודל הטקסט")
    ok("מוכן, Yair")
    shot("03-ready")
    key("DPAD_CENTER")
    time.sleep(8)


def wizard_of_lists():
    key("DPAD_DOWN", "DPAD_UP")
    shot("01-setup-opened")
    pick("עברית")
    wait_text("איך קוראים לכם")
    time.sleep(2)
    sh("input text Yair")
    key("ENTER")
    wait_text("שום דבר לא נמחק")
    shot("02-which-phone")
    pick("בלי להעביר")
    wait_text("איך זה ייראה")
    pick("המשך")
    wait_text("הכול מוכן")
    shot("03-ready")
    pick("להתחיל")
    time.sleep(6)


def update_through_settings():
    """An older Clock is on the phone; Settings finds the new one on the update site and installs it, or refuses."""
    clock, new = "com.future.clock", version("com.future.clock")
    sh(f"pm uninstall {clock}")
    adb("install", "-g", OLD_CLOCK)
    old = version(clock)
    expect(f"an older Clock is installed ({old} < {new})", old < new)
    sh("am start -W -n com.future.settings/.MainActivity -a com.future.settings.action.OPEN_UPDATES")
    wait_text("בדוק עכשיו")
    key("DPAD_DOWN", "DPAD_UP")
    pick("בדוק עכשיו")
    wait_text("עדכונים זמינים", 90)
    shot("06-update-found")
    pick(f"שעון|Clock|{clock}", tries=40)
    if RELEASED:
        # A phone without the platform key: Android itself asks once more before it installs
        wait_text("Update|Install|עדכון|התקנה|עדכן|התקן|הותקן", 120)
        shot("07-android-asks")
        # The setup made the phone Hebrew, so the buttons may stand in either order
        for step in "DPAD_DOWN DPAD_LEFT DPAD_LEFT DPAD_RIGHT DPAD_RIGHT DPAD_DOWN DPAD_LEFT DPAD_RIGHT".split():
            if version(clock) == new:
                break
            f = focused().strip()
            print(f"focus in Android's question: '{f}'", flush=True)
            if re.fullmatch(r"Update|Install|עדכון|התקנה|עדכן|התקן", f, re.I):
                key("DPAD_CENTER"); time.sleep(10)
            else:
                key(step)
        expect("the update from the site is installed", version(clock) == new, f"{version(clock)}, screen {texts()}")
    else:
        wait_text("לא חתום במפתח", 120)
        expect("an update with another signature is refused", version(clock) == old)
    shot("08-after-update")


def main():
    sh("svc power stayon true; settings put global window_animation_scale 0")
    rows = [line.split("\t") for line in open(f"{KIT}/apps/apps.tsv", encoding="utf-8").read().splitlines()]
    pkgs = {r[1] for r in rows}

    broken = f"{KIT}/apps/com.future.notes/base.apk"
    shutil.move(broken, broken + ".aside")
    with open(broken, "wb") as f:
        f.write(open(broken + ".aside", "rb").read()[:-1] + b"x")
    code, _ = install_kit()
    expect("a damaged kit installs nothing", code != 0 and not installed(), f"exit {code}, {installed()}")
    os.replace(broken + ".aside", broken)

    code, out = install_kit()
    expect("the kit installs", code == 0, f"exit {code}")
    if code:
        print(sh("dumpsys role")[:4000])
    expect(f"all {len(pkgs)} apps are on the phone", installed() == pkgs, str(pkgs ^ installed()))
    expect("the versions are the kit's", all(version(r[1]) == int(r[2]) for r in rows))
    for app, perm in (("com.future.settings", "com.future.futureui.permission.SYSTEM_SETTINGS"),
                      ("com.future.notes", "com.future.futureui.permission.SYSTEM_SETTINGS"),
                      ("com.future.futureui", "com.future.keyboard.permission.SETTINGS")):
        expect(f"{app} may use {perm}", f"{perm}: granted=true" in sh(f"dumpsys package {app}"))

    if SETUP:
        expect("the setup is open", "com.future.setup" in top(), top())
        wizard()
        expect("the home screen follows the setup", "com.future.futurelauncher" in top(), top())
        expect("the phone is marked as set up", sh("settings get global futureos_setup_done") == "1")
    shot("04-home")
    adb("reboot"); time.sleep(10); boot()
    key("HOME"); time.sleep(4)
    if SETUP:
        expect("after a restart: home, no setup", "com.future.futurelauncher" in top(), top())
    shot("05-after-restart")
    code, out = install_kit()
    expect("installing the kit again works", code == 0, f"exit {code}")
    if SETUP:
        expect("and the setup stays closed", "com.future.futurelauncher" in top() and "stays closed" in out, top())

    update_through_settings()

    if problems:
        raise SystemExit("PROBLEMS\n" + "\n".join(problems))
    print("ALL OK")


try:
    main()
except (SystemExit, Exception):
    with open(f"{OUT}/logcat.txt", "w") as f:
        f.write(sh("logcat -d -t 5000"))
    print("--- crashes\n" + sh("logcat -d -b crash -t 80")[-5000:])
    raise
