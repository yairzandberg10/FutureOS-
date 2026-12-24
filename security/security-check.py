#!/usr/bin/env python3
"""
FutureOS security gate. Run before every release build:

    python security-check.py

Scans every app in the repo and fails (exit 1) on regressions that have
already bitten this project once:

  * an exported receiver/service/provider with no android:permission whose
    intent-filter is not a system action (any app on the device could drive it)
  * an exported provider without a permission
  * cleartext HTTP (usesCleartextTraffic / http:// endpoints in code)
  * committed secrets (API keys, private keys, tokens)
  * a mutable PendingIntent wrapping an implicit Intent
  * a trust-all TrustManager / HostnameVerifier, or a WebView JS bridge
  * user-controlled strings concatenated into a root shell command without
    RootShell.quote()
  * key-press broadcasts (Options / * / #) sent or received without the suite
    signature permission (any app could inject key presses)
  * tel: URIs built by string concatenation ("#" truncates the number)
  * an exported *SettingsActivity without android:permission, and
    an app without allowBackup="false" (app data copied out over adb backup)
  * a GitHub Actions step not pinned to a commit SHA, or a workflow without a
    top-level permissions: block
  * the closed-phone rules coming back: su or the Terminal in the user ROM,
    an app other than Settings allowed to install APKs, the update engine
    no longer checking signatures, or a new place that runs su

Output is English on purpose: the Windows terminal renders Hebrew reversed.
"""
import pathlib
import re
import sys
import xml.etree.ElementTree as ET

ROOT = pathlib.Path(__file__).resolve().parent.parent  # repo root; this file lives in security/
ANDROID = "{http://schemas.android.com/apk/res/android}"
SKIP_DIRS = {"build", ".gradle", "node_modules", ".git", "lib", "output"}

# Actions only the system can send (protected broadcasts) or that the system
# binds with its own permission, so an exported component without a
# permission is expected for them.
SYSTEM_ACTIONS = {
    "android.appwidget.action.APPWIDGET_UPDATE",
    "android.intent.action.BOOT_COMPLETED",
    "android.intent.action.LOCKED_BOOT_COMPLETED",
    "android.intent.action.MY_PACKAGE_REPLACED",
    "android.intent.action.TIME_SET",
    "android.intent.action.TIMEZONE_CHANGED",
    "androidx.media3.session.MediaSessionService",
    "android.media.browse.MediaBrowserService",
}

# Deliberate exceptions, each with the reason it is safe.
ALLOWED_EXPORTS = {
    # Key-press relays are protected in code (KeyPressBroadcasts): suite
    # signature permission, or android.permission.DUMP so adb still works.
}

KEY_PRESS = re.compile(r"ACTION_(OPTIONS|STAR|POUND)_SHORT_PRESS")
SYSTEM_UI_APPS = {"FutureUI", "SystemUI", "FutureSystemUI"}

# Git-ignored local config: holding keys is exactly their job, so they are not
# scanned. What matters is that they never get committed (see .gitignore).
LOCAL_CONFIG = {"local.properties", "keystore.properties", "google-services.json", "firebase.json"}

SECRET_PATTERNS = [
    (re.compile(r"AIza[0-9A-Za-z_\-]{35}"), "Google API key"),
    (re.compile(r"-----BEGIN (RSA |EC |OPENSSH )?PRIVATE KEY-----"), "private key"),
    (re.compile(r"ghp_[A-Za-z0-9]{36}"), "GitHub token"),
    (re.compile(r"sk-(ant-)?[A-Za-z0-9_\-]{32,}"), "API secret key"),
    (re.compile(r"xox[baprs]-[A-Za-z0-9\-]{10,}"), "Slack token"),
]

CODE_RULES = [
    (re.compile(r"checkServerTrusted\s*\([^)]*\)\s*(\{\s*\}|=\s*Unit)"), "trust-all TrustManager"),
    (re.compile(r"HostnameVerifier\s*\{\s*_?,?\s*_?\s*->\s*true"), "HostnameVerifier that accepts everything"),
    (re.compile(r"addJavascriptInterface\s*\("), "WebView JavaScript bridge"),
    (re.compile(r"MODE_WORLD_(READABLE|WRITEABLE)"), "world-accessible file"),
    (re.compile(r"setReadable\(\s*true\s*,\s*false\s*\)"), "world-readable file"),
]

# `pm`/`am`/`settings` with a bare $variable that is not a Boolean/Int switch.
ROOT_CMD = re.compile(r'(runRootCommand(s|Async)?|RootShell\.run|root)\(\s*"(am|pm|settings put|appops)|"am force-stop \$')
ROOT_VAR = re.compile(r'\$\{?([a-zA-Z_]+)')
# Booleans, Ints and constants - nothing an outside caller can shape into shell syntax.
ROOT_SAFE_VARS = {"v", "on", "value", "state", "enabled", "percent", "dpi", "ns", "key", "packageName",
                  "if", "context", "subscriptionId", "Settings"}


def walk(pattern):
    for path in ROOT.rglob(pattern):
        if any(part in SKIP_DIRS for part in path.relative_to(ROOT).parts):
            continue
        yield path


def check_manifests(problems):
    for manifest in walk("AndroidManifest.xml"):
        if "src/main" not in manifest.as_posix():
            continue
        rel = manifest.relative_to(ROOT).as_posix()
        try:
            tree = ET.parse(manifest)
        except ET.ParseError as e:
            problems.append(f"{rel}: cannot parse ({e})")
            continue
        app = tree.getroot().find("application")
        if app is None:
            continue
        if app.get(ANDROID + "usesCleartextTraffic") == "true":
            problems.append(f"{rel}: usesCleartextTraffic=true")
        if app.get(ANDROID + "debuggable") == "true":
            problems.append(f"{rel}: android:debuggable=true")
        app_dir = rel.split("/")[1] if rel.startswith("apps/") else rel.split("/")[0]
        if app_dir != "SharedKeypadNav" and app.get(ANDROID + "allowBackup") != "false":  # library manifest
            problems.append(f"{rel}: must set allowBackup=false (app data must not leave the phone over adb/backup)")
        for comp in app:
            kind = comp.tag
            if (kind == "activity" and comp.get(ANDROID + "exported") == "true"
                    and comp.get(ANDROID + "name", "").endswith("SettingsActivity")
                    and not comp.get(ANDROID + "permission")
                    and app_dir in SYSTEM_UI_APPS):
                problems.append(f"{rel}: exported {comp.get(ANDROID + 'name')} has no android:permission")
            if kind not in ("receiver", "service", "provider"):
                continue
            if comp.get(ANDROID + "exported") != "true" or comp.get(ANDROID + "permission"):
                continue
            if kind == "provider" and comp.get(ANDROID + "readPermission") and comp.get(ANDROID + "writePermission"):
                continue
            name = comp.get(ANDROID + "name", "?")
            if f"{rel}#{name}" in ALLOWED_EXPORTS:
                continue
            if kind == "provider":
                problems.append(f"{rel}: exported provider {name} has no android:permission")
                continue
            actions = {a.get(ANDROID + "name") for a in comp.iter("action")}
            custom = sorted(a for a in actions if a not in SYSTEM_ACTIONS)
            if not actions or custom:
                problems.append(
                    f"{rel}: exported {kind} {name} has no android:permission"
                    + (f" (custom actions: {', '.join(custom)})" if custom else " (no intent-filter)")
                )


def check_sources(problems):
    for path in list(walk("*.kt")) + list(walk("*.java")) + list(walk("*.ts")) + list(walk("*.properties")) + list(walk("*.json")):
        rel = path.relative_to(ROOT).as_posix()
        if "/test/" in rel or rel.endswith("package-lock.json"):
            continue
        if path.name in LOCAL_CONFIG:
            continue
        try:
            text = path.read_text(encoding="utf-8", errors="ignore")
        except OSError:
            continue
        for lineno, line in enumerate(text.splitlines(), 1):
            for rx, label in SECRET_PATTERNS:
                if rx.search(line):
                    problems.append(f"{rel}:{lineno}: possible {label} committed")
            if path.suffix in (".kt", ".java"):
                for rx, label in CODE_RULES:
                    if rx.search(line):
                        problems.append(f"{rel}:{lineno}: {label}")
                if re.search(r'"http://(?!schemas\.android\.com|www\.w3\.org|www\.siri\.org|localhost|127\.0\.0\.1)', line) and "startsWith" not in line:
                    problems.append(f"{rel}:{lineno}: cleartext http:// endpoint")
                if "FLAG_MUTABLE" in line and "setComponent" not in text and "::class.java" not in text:
                    problems.append(f"{rel}:{lineno}: FLAG_MUTABLE PendingIntent without an explicit component")
                if re.search(r'Uri\.parse\(\s*"tel:\s*\$', line):
                    problems.append(f"{rel}:{lineno}: tel: URI built by concatenation - use Uri.fromParts(\"tel\", n, null)")
                if KEY_PRESS.search(line) and "sendBroadcast(" in line and "PERMISSION_SYSTEM" not in line and "setPackage(" not in line:
                    problems.append(f"{rel}:{lineno}: key-press broadcast sent without FutureUIActions.PERMISSION_SYSTEM")
                if "RECEIVER_EXPORTED" in line and "PERMISSION" not in line and KEY_PRESS.search(text) and not rel.endswith("KeyPressBroadcasts.kt"):
                    problems.append(f"{rel}:{lineno}: exported key-press receiver - register it through KeyPressBroadcasts")
                if ROOT_CMD.search(line):
                    for var in ROOT_VAR.findall(re.sub(r"\$\{(?:[\w.]+\.)?RootShell\.quote\([^)]*\)\}", "", line)):
                        if var not in ROOT_SAFE_VARS:
                            problems.append(f"{rel}:{lineno}: root command interpolates ${var} without RootShell.quote()")


def check_workflows(problems):
    """CI supply chain (OWASP A03): a tag can be moved to other code, a SHA
    cannot, and GITHUB_TOKEN must not default to write access."""
    # The feedback server's workflow template is copied verbatim into another repo, so check it too
    templates = list((ROOT / "server" / "feedback" / "github").glob("*.y*ml"))
    for wf in list((ROOT / ".github" / "workflows").glob("*.y*ml")) + templates:
        rel = wf.relative_to(ROOT).as_posix()
        text = wf.read_text(encoding="utf-8", errors="ignore")
        if not re.search(r"^permissions:", text, re.M):
            problems.append(f"{rel}: no top-level permissions: block (GITHUB_TOKEN gets the repo default)")
        for lineno, line in enumerate(text.splitlines(), 1):
            m = re.search(r"uses:\s*([^\s#]+)@([^\s#]+)", line)
            if m and not m.group(1).startswith("./") and not re.fullmatch(r"[0-9a-f]{40}", m.group(2)):
                problems.append(f"{rel}:{lineno}: action {m.group(1)}@{m.group(2)} not pinned to a commit SHA")


# The phone is closed: no terminal, no root, no APKs from outside. These are the
# lines that keep it so; removing one of them must fail the build.
APK_INSTALL_PERMISSIONS = ("REQUEST_INSTALL_PACKAGES", "INSTALL_PACKAGES", "DELETE_PACKAGES")
APK_INSTALLER_APPS = {"Settings"}  # the signed OTA engine (settings/update/UpdateRepository.kt)
SU_ALLOWED = {
    "apps/SharedKeypadNav/sharedkeypadnav/src/main/java/com/future/sharednav/root/RootShell.kt",
    "apps/Terminal/app/src/main/java/com/future/terminal/ShellSession.kt",  # not in the user ROM
}
SU_EXEC = re.compile(r'(ProcessBuilder|exec)\(\s*(listOf|arrayOf)?\(?\s*"su"')
CLOSED_PHONE_LOCKS = (
    ("apps/FutureUI/app/src/main/java/com/future/futureui/security/ClosedPhoneLock.kt", "FutureUI"),
    ("apps/FutureSystemUI/app/src/main/java/com/future/systemui/security/ClosedPhoneLock.kt", "FutureSystemUI / AOSP"),
)
CLOSED_PHONE_NEEDLES = (
    "ro.futureos.locked",
    "DISALLOW_INSTALL_UNKNOWN_SOURCES_GLOBALLY", "DISALLOW_INSTALL_UNKNOWN_SOURCES,", "DISALLOW_DEBUGGING_FEATURES",
    "DISALLOW_SAFE_BOOT", "DISALLOW_ADD_USER", "DISALLOW_ADD_MANAGED_PROFILE", "DISALLOW_CONFIG_CREDENTIALS", "DISALLOW_CONFIG_VPN",
    "DISALLOW_MOUNT_PHYSICAL_MEDIA", "DISALLOW_USB_FILE_TRANSFER", "setUserRestriction",
)
CLOSED_PHONE_CALLERS = (
    ("apps/FutureUI/app/src/main/java/com/future/futureui/statusbar/service/StatusBarAccessibilityService.kt",
     "ClosedPhoneLock.apply", "FutureUI status bar service"),
    ("apps/FutureSystemUI/app/src/main/java/com/future/systemui/security/ClosedPhoneLock.kt",
     "ClosedPhoneLock.apply(context)", "FutureSystemUI ClosedPhoneLockFeature"),
    ("apps/FutureSystemUI/app/src/main/java/com/future/systemui/SystemUIApp.kt",
     "security.ClosedPhoneLockFeature()", "FutureSystemUI feature list"),
)


def check_closed_phone(problems):
    mk = ROOT / "aosp/tree/vendor/futureos/config/futureos.mk"
    text = mk.read_text(encoding="utf-8") if mk.exists() else ""
    m = re.search(r"ifeq \(\$\(TARGET_BUILD_VARIANT\),user\)(.*?)endif", text, re.S)
    removed = re.findall(r"filter-out ([^,]+),", m.group(1)) if m else []
    removed = " ".join(removed).split()
    for pkg in ("su", "FutureOSTerminal"):
        if pkg not in removed:
            problems.append(f"aosp/tree/vendor/futureos/config/futureos.mk: user build no longer removes {pkg}")
    if not m or "ro.futureos.locked=1" not in m.group(1):
        problems.append("aosp/tree/vendor/futureos/config/futureos.mk: user build no longer sets ro.futureos.locked=1 (developer mode / ADB lock)")
    lock = ROOT / "apps/Settings/app/src/main/java/com/future/settings/utils/DeviceLock.kt"
    if not lock.exists() or "ro.futureos.locked" not in lock.read_text(encoding="utf-8"):
        problems.append("apps/Settings/.../utils/DeviceLock.kt: Settings no longer reads ro.futureos.locked")

    for manifest in walk("AndroidManifest.xml"):
        rel = manifest.relative_to(ROOT).as_posix()
        if "src/main" not in rel or not rel.startswith("apps/"):
            continue
        app_dir = rel.split("/")[1]
        text = manifest.read_text(encoding="utf-8", errors="ignore")
        for perm in APK_INSTALL_PERMISSIONS:
            if f"android.permission.{perm}\"" in text and app_dir not in APK_INSTALLER_APPS:
                problems.append(f"{rel}: {perm} - only Settings' signed update engine may install apps")

    # Two copies of the sold-phone lock: FutureUI (rom-repack, accessibility service) and
    # FutureSystemUI (the AOSP build, where HandoverFeature switches FutureUI's services off).
    # Each must keep every restriction and must still be called at start.
    for rel, label in CLOSED_PHONE_LOCKS:
        cpl = ROOT / rel
        cpl_code = cpl.read_text(encoding="utf-8") if cpl.exists() else ""
        for needle in CLOSED_PHONE_NEEDLES:
            if needle not in cpl_code:
                problems.append(f"{rel}: sold phone ({label}) no longer enforces {needle}")
        if "DISALLOW_FACTORY_RESET" in cpl_code:
            problems.append(f"{rel}: DISALLOW_FACTORY_RESET would brick a phone whose PIN was forgotten")
    for rel, needle, what in CLOSED_PHONE_CALLERS:
        src = ROOT / rel
        if needle not in (src.read_text(encoding="utf-8") if src.exists() else ""):
            problems.append(f"{rel}: {what} no longer applies ClosedPhoneLock at start")
    msu = ROOT / "apps/FutureSystemUI/app/src/main/AndroidManifest.xml"
    if 'android.permission.MANAGE_USERS"' not in (msu.read_text(encoding="utf-8") if msu.exists() else ""):
        problems.append("apps/FutureSystemUI/.../AndroidManifest.xml: MANAGE_USERS missing (ClosedPhoneLock cannot set restrictions)")

    upd = ROOT / "apps/Settings/app/src/main/java/com/future/settings/update/UpdateRepository.kt"
    code = upd.read_text(encoding="utf-8") if upd.exists() else ""
    for needle in ("verifySignature", "apkContentsSigners", "sha256"):
        if needle not in code:
            problems.append(f"{upd.relative_to(ROOT).as_posix()}: update engine no longer checks {needle} before installing")

    for src in walk("*.kt"):
        rel = src.relative_to(ROOT).as_posix()
        if rel in SU_ALLOWED or "/src/test/" in rel or "/src/androidTest/" in rel:
            continue
        if SU_EXEC.search(src.read_text(encoding="utf-8", errors="ignore")):
            problems.append(f"{rel}: runs su directly - use RootShell (system APIs first, su only on dev phones)")


def main():
    problems = []
    check_manifests(problems)
    check_sources(problems)
    check_workflows(problems)
    check_closed_phone(problems)
    if problems:
        print(f"FutureOS security check: {len(problems)} problem(s)")
        for p in problems:
            print("  - " + p)
        return 1
    print("FutureOS security check: OK")
    return 0


if __name__ == "__main__":
    sys.exit(main())
