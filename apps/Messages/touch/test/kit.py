"""Driving two emulators: taps and keys, screenshots, and what the notifications say."""
import os, re, subprocess, sys, threading, time
import xml.etree.ElementTree as ET

PKG = "com.future.messages.touch"


class Phone:
    all = []

    def __init__(self, port, name, out):
        self.serial, self.name, self.out = f"emulator-{port}", name, out
        self.number = f"+1555521{port}"
        Phone.all.append(self)
        self.default_sms = False  # our Messages is the SMS app of this phone

    def adb(self, *args, check=True, binary=False, timeout=120):
        r = subprocess.run(["adb", "-s", self.serial, *args], capture_output=True, timeout=timeout)
        if check and r.returncode:
            raise RuntimeError(f"{self.name}: adb {' '.join(args)[:160]}: {(r.stderr or r.stdout).decode(errors='replace')[:600]}")
        return r.stdout if binary else r.stdout.decode(errors="replace").replace("\r", "")

    def sh(self, command, check=False):
        return self.adb("shell", command, check=check)

    def shot(self, name):
        time.sleep(0.8)
        with open(f"{self.out}/{name}-{self.name}.png", "wb") as f:
            f.write(self.adb("exec-out", "screencap", "-p", binary=True))
        print("shot", name, self.name, flush=True)

    def nodes(self):
        for _ in range(5):
            self.sh("rm -f /sdcard/ui.xml; uiautomator dump /sdcard/ui.xml")
            x = self.sh("cat /sdcard/ui.xml")
            if "<hierarchy" in x:
                try:
                    found = list(ET.fromstring(x[x.index("<hierarchy"):]).iter("node"))
                    if not any("isn't responding" in (n.get("text") or "") for n in found):
                        return found
                    wait = [n for n in found if n.get("text") == "Wait"]  # the emulator's own System UI was slow
                    if wait:
                        x1, y1, x2, y2 = map(int, re.findall(r"-?\d+", wait[0].get("bounds")))
                        self.sh(f"input tap {(x1 + x2) // 2} {(y1 + y2) // 2}")
                        time.sleep(4)
                except ET.ParseError:
                    pass
            time.sleep(1)
        return []

    @staticmethod
    def label(n):
        return f"{n.get('text') or ''}\n{n.get('content-desc') or ''}"

    def texts(self):
        return [t for n in self.nodes() for t in (n.get("text"), n.get("content-desc")) if t]

    def see(self, *parts, seconds=45, fail=True):
        """Waits until one of the parts is on the screen, and says which."""
        end, seen = time.time() + seconds, []
        while time.time() < end:
            seen = self.texts()
            for p in parts:
                if any(p in t for t in seen):
                    return p
            time.sleep(0.7)
        if fail:
            self.stuck(f"none of {parts} on {self.name}; screen: {seen}")
        return None

    def stuck(self, why):
        self.shot("stuck")
        Phone.logs()
        raise SystemExit("STUCK: " + why)

    @staticmethod
    def logs():
        for q in Phone.all:
            print("log of", q.name)
            print(q.sh("logcat -d FutureChat:V GooglePush:V SmsInbox:V SmsOut:V ChatWake:V ChatKeeper:V AndroidRuntime:E *:S")[-9000:])

    def tap(self, part, seconds=20, exact=False, long=False):
        end = time.time() + seconds
        while time.time() < end:
            for n in self.nodes():
                names = (n.get("text") or "", n.get("content-desc") or "")
                if (part in names) if exact else any(part in t for t in names):
                    x1, y1, x2, y2 = map(int, re.findall(r"-?\d+", n.get("bounds")))
                    x, y = (x1 + x2) // 2, (y1 + y2) // 2
                    self.tapped = time.time()
                    self.sh(f"input swipe {x} {y} {x} {y} 900" if long else f"input tap {x} {y}")
                    time.sleep(0.8)
                    return
            time.sleep(0.7)
        self.stuck(f"no '{part}' to tap on {self.name}; screen: {self.texts()}")

    def type(self, text):
        self.sh("input text '" + text.replace(" ", "%s").replace("'", "'\\''") + "'")
        time.sleep(0.6)

    def key(self, *names):
        for n in names:
            self.sh(f"input keyevent KEYCODE_{n}")
            time.sleep(0.4)

    def alerts(self):
        """Every notification of the FutureOS apps: (package, ongoing, title, text)."""
        found = []
        for block in self.sh("dumpsys notification --noredact").split("NotificationRecord(")[1:]:
            pkg = re.search(r"pkg=(\S+)", block)
            if not pkg or not pkg.group(1).startswith("com.future."):
                continue
            flags = re.search(r"flags=(0x[0-9a-f]+)", block)
            get = lambda key: (re.search(key + r"=String \((.*?)\)\n", block) or [None, ""])[1]
            ongoing = bool(int(flags.group(1), 16) & 0x62) if flags else False  # ongoing, no-clear, foreground service
            found.append((pkg.group(1), ongoing, get("android.title"), get("android.text")))
        return found

    def alert_after(self, text, start, seconds):
        """Seconds from `start` until a notification with this text shows, or None."""
        while time.time() - start < seconds:
            if any(text in a[3] for a in self.alerts()):
                return time.time() - start
            time.sleep(0.2)
        return None

    def pid(self, pkg=PKG):
        return self.sh(f"pidof {pkg}").strip()

    def close_app(self, pkg=PKG):
        """Home, and the process killed the way Android does it for memory. Not "force stop"."""
        self.key("HOME")
        time.sleep(2)
        for _ in range(10):
            self.sh(f"am kill {pkg}")
            time.sleep(1)
            if not self.pid(pkg):
                return True
        return False

    def ready(self):
        # a slow machine: Android's own "isn't responding" windows would cover the app
        self.sh("settings put global hide_error_dialogs 1; input keyevent KEYCODE_WAKEUP; wm dismiss-keyguard; settings put system screen_off_timeout 1800000")
        for s in ("window_animation_scale", "transition_animation_scale", "animator_duration_scale"):
            self.sh(f"settings put global {s} 0")
        self.sh("settings put secure immersive_mode_confirmations confirmed; settings put system time_12_24 24")

    def hebrew(self):
        self.adb("root", check=False)
        time.sleep(3)
        self.adb("wait-for-device")
        self.sh("setprop persist.sys.locale he-IL; setprop sys.boot_completed 0; stop; start")
        time.sleep(8)
        for _ in range(150):
            if self.sh("getprop sys.boot_completed; pm path android").startswith("1\npackage:"):
                break
            time.sleep(2)
        time.sleep(6)
        self.ready()


    def sent_sms(self):
        """Every SMS this phone sent: (id, to, body)."""
        if not self.default_sms:  # Android files what other apps send in the phone's own "sent" box
            rows = self.sh("content query --uri content://sms/sent --projection _id:address:body")
            return [(m[1], m[2], m[3].strip()) for m in re.finditer(r"_id=(\d+), address=([^,]*), body=(.*)", rows)]
        # the chat's own SMS are not filed anywhere, by design: read them where they leave for the modem
        log = self.sh("logcat -b radio -d -v epoch")
        return [(m[1] + m[2][:16], *submit(m[2])) for m in re.finditer(r"^\s*([\d.]+).*?AT> ?([0-9A-Fa-f]{24,})", log, re.M)]


def submit(pdu):
    """An SMS-SUBMIT PDU as (to, text). 7-bit text, which is all the chat's own SMS use."""
    b = bytes.fromhex(pdu)
    i = 1 + b[0]
    first = b[i]
    digits = b[i + 2]
    number = "".join(f"{x & 15:x}{x >> 4:x}" for x in b[i + 4:i + 4 + (digits + 1) // 2])[:digits]
    plus = "+" if b[i + 3] & 0x70 == 0x10 else ""
    i += 4 + (digits + 1) // 2
    dcs, i = b[i + 1], i + 2
    i += {0: 0, 2: 1}.get((first >> 3) & 3, 7)
    length, data = b[i], b[i + 1:]
    if dcs & 0x0C == 0x08:
        return plus + number, data.decode("utf-16-be", "replace")
    bits = int.from_bytes(data, "little")
    # letters, digits, + and / are the same in the GSM alphabet and in ASCII
    return plus + number, "".join(chr(bits >> (7 * n) & 127) for n in range(length))


class Network(threading.Thread):
    """The phone company. An emulator's modem does not pass SMS on, so this does: what one phone
    sends arrives on the phone with that number, itself included."""

    def __init__(self, *phones):
        super().__init__(daemon=True)
        self.phones, self.seen, self.up = {p.number: p for p in phones}, set(), True
        for p in phones:
            p.adb("logcat", "-G", "8M", check=False)
        self.start()

    def run(self):
        while True:
            for p in self.phones.values():
                try:
                    for key, to, body in p.sent_sms():
                        if (p.name, key) in self.seen:
                            continue
                        self.seen.add((p.name, key))
                        if p.default_sms and not body.startswith("FOS1 "):  # another modem command that looks like one
                            continue
                        print(f"SMS {p.name} -> {to}: {body}", flush=True)
                        if to in self.phones:
                            self.phones[to].adb("emu", "sms", "send", p.number, body)
                except Exception as e:  # a phone that is restarting
                    print("network:", str(e)[:200], flush=True)
            time.sleep(1)


class Report:
    def __init__(self, path):
        self.path, self.bad = path, 0
        open(path, "w").close()

    def __call__(self, what, ok, detail=""):
        line = f"{'OK  ' if ok else 'FAIL'} {what}" + (f": {detail}" if detail != "" else "")
        print(line, flush=True)
        with open(self.path, "a") as f:
            f.write(line + "\n")
        if not ok:
            self.bad += 1
            for q in Phone.all:
                q.shot(f"fail-{self.bad}")
                print("on the screen of", q.name, q.texts())
            Phone.logs()

    def end(self):
        print(open(self.path).read())
        raise SystemExit(1 if self.bad else 0)


def set_up_touch(p, apk, check):
    p.adb("install", "-r", apk)
    p.sh(f"am start -W -n {PKG}/com.future.messages.ui.MainActivity")
    p.see("הצ'אט של Future")
    p.shot("01-setup")
    p.tap("למשל 050")
    p.type(p.number)
    p.shot("02-number")
    p.key("BACK")  # closes the keyboard
    p.tap("אימות המספר", exact=True)
    for i in range(4):  # Android's own permission questions
        if p.see("Allow", "אישור", "מחכים", "אין עדיין שיחות", seconds=12, fail=False) in ("Allow", "אישור"):
            p.shot(f"03-permission-{i}")
            for n in p.nodes():
                if (n.get("resource-id") or "").endswith("permission_allow_button"):
                    x1, y1, x2, y2 = map(int, re.findall(r"\d+", n.get("bounds")))
                    p.sh(f"input tap {(x1 + x2) // 2} {(y1 + y2) // 2}")
                    break
            time.sleep(1)
        else:
            break
    start, again = time.time(), ""
    if p.see("אין עדיין שיחות", "לא חזר", seconds=100, fail=False) != "אין עדיין שיחות":
        # what a person would do: the app says that the SMS did not come back, and the button is there again
        print("sms on the phone:", p.sh("content query --uri content://sms --projection address:type:body"))
        p.see("לא חזר")
        p.shot("04-not-verified")
        p.tap("אימות המספר", exact=True)
        again = ", at the second try"
        if not p.see("אין עדיין שיחות", seconds=100, fail=False):
            p.stuck("the number was not verified")
    check(f"{p.name}: number verified by an SMS to itself, without reading permission", True, f"{time.time() - start:.0f}s{again}")
    print(p.sh("content query --uri content://sms --projection address:type:body"))


def open_chat(p, other, check):
    p.tap("שיחה חדשה")
    p.see("הצגת אנשי הקשר", "מספר טלפון")
    p.type(other.number)
    p.shot("10-new-chat")
    p.tap("כתיבה אל")
    p.see("מתחברים לצ'אט", "צ'אט מוצפן")
    p.shot("11-connecting")


def connected(p):
    """Waits for the chat to open. If an SMS was missed, does what the screen offers: one more try."""
    if p.see("צ'אט מוצפן", seconds=60, fail=False):
        return ""
    p.shot("11-one-more-try")
    p.tap("ניסיון נוסף", exact=True)
    p.see("צ'אט מוצפן", seconds=70)
    return ", at the second try"


def send(p, text):
    p.tap("הודעה", exact=True, seconds=10)
    p.type(text)
    p.tap("שליחה", exact=True)
    return p.tapped
