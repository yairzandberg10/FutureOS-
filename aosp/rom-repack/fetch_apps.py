#!/usr/bin/env python3
"""Put the newest signed release of every FutureOS app into a folder, checked, or stop.

  python fetch_apps.py <out dir> [--cache DIR]

Used by gsi_kit.sh and update_rom.sh, so a flash kit never carries an old copy from a phone backup
or from a build folder. Which apps: aosp/tree/apps.tsv. Where from: the GitHub release "apks", the
same files the phones update from (dist/updates.json on main). The Assistant is over the phone's
90 MB update limit, so it is not in that list and comes from Assistant-release.apk.

Every APK must pass all of these, otherwise nothing is written and the exit code is 1:
  - it is the newest: the list and <App>-release.apk agree, and no newer commit of the app waits for a build
  - size and SHA-256 are the ones GitHub and dist/updates.json give
  - exactly one signer, and it is the FutureOS release key (release-cert.sha256)
  - the package name is the one in apps.tsv, and the version is the one in the list

The files are kept byte for byte. They are NOT signed again: a phone takes an update only when it
is signed like the installed app, so another key here would end its updates.

Output: <out>/<package>/base.apk, <out>/SHA256SUMS and <out>/apps.tsv (app, package, version, sha256,
and the special access the app asks for, which install_apps.ps1 allows on a phone without a platform key).
Needs apksigner and aapt/aapt2 (Android SDK build-tools). Uses `gh` when it is logged in, which also
works if the repo becomes private; otherwise the public GitHub API.
"""
import glob
import hashlib
import json
import os
import pathlib
import re
import shutil
import subprocess
import sys
import tempfile
import urllib.request
from concurrent.futures import ThreadPoolExecutor

HERE = pathlib.Path(__file__).resolve().parent
REPO_NAME = "yairzandberg10/FutureOS-"
SHARED = "apps/SharedKeypadNav/sharedkeypadnav"  # built into every app


# Permissions that `adb install -g` does not cover, and the app-op that allows each.
SPECIAL_ACCESS = {
    "android.permission.SYSTEM_ALERT_WINDOW": "SYSTEM_ALERT_WINDOW",
    "android.permission.WRITE_SETTINGS": "WRITE_SETTINGS",
    "android.permission.PACKAGE_USAGE_STATS": "GET_USAGE_STATS",
    "android.permission.MANAGE_EXTERNAL_STORAGE": "MANAGE_EXTERNAL_STORAGE",
    "android.permission.REQUEST_INSTALL_PACKAGES": "REQUEST_INSTALL_PACKAGES",
}


class Stop(Exception):
    """One app that must not go into the kit, with the reason a person can act on."""


# ---- pure checks (tested in test_fetch_apps.py) ----

def read_tsv(text):
    rows = []
    for line in text.splitlines():
        if line.strip() and not line.startswith("#"):
            d, _module, pkg, cert, _overrides = line.split("\t")
            rows.append({"dir": d, "pkg": pkg, "cert": cert})
    return rows


def choose(app, listed, assets):
    """The asset to take for one app: dict(name, size, sha256, version or None)."""
    latest = assets.get(f"{app['dir']}-release.apk")
    if not latest:
        raise Stop("אין APK חתום בגרסה apks ב-GitHub. צריך להריץ את release-apks.yml")
    digest = latest.get("digest") or ""
    sha = digest[len("sha256:"):] if digest.startswith("sha256:") else None
    entry = listed.get(app["pkg"])
    if not entry:
        if not sha:
            raise Stop("GitHub לא נתן SHA-256 לקובץ, ואין אותו ברשימת העדכונים")
        return {"asset": latest, "size": latest["size"], "sha256": sha, "version": None}
    asset = assets.get(entry["asset"])
    if not asset:
        raise Stop(f"{entry['asset']} מופיע ברשימת העדכונים אבל לא נמצא בגרסה apks")
    if sha and sha != entry["sha256"]:
        raise Stop("יש בנייה חדשה יותר מזו שברשימת העדכונים. לחכות שהריצה ב-GitHub Actions תסתיים ולהריץ שוב")
    return {"asset": asset, "size": entry["size"], "sha256": entry["sha256"], "version": entry["version_code"]}


def check_fresh(built_at, commits):
    """ISO times in UTC compare as text. A commit after the build means the build is missing."""
    newer = [c for c in commits if c and c > built_at]
    if newer:
        raise Stop(f"הקוד השתנה ב-{max(newer)} וה-APK נבנה ב-{built_at}. הבנייה עוד רצה או נכשלה ב-GitHub Actions")


def check_apk(app, pick, facts, release_cert):
    if facts["size"] != pick["size"] or facts["sha256"] != pick["sha256"]:
        raise Stop("הקובץ שהורד לא זהה למה שפורסם (גודל או SHA-256)")
    if facts["certs"] != [release_cert]:
        raise Stop(f"החתימה היא לא של FutureOS: {', '.join(facts['certs']) or 'אין חתימה תקינה'}")
    if facts["pkg"] != app["pkg"]:
        raise Stop(f"זו חבילה אחרת: {facts['pkg']}")
    if pick["version"] is not None and facts["version"] != pick["version"]:
        raise Stop(f"גרסה {facts['version']} בקובץ, {pick['version']} ברשימת העדכונים")


def signers(printed):
    """The distinct signing certificates in `apksigner verify --print-certs`. Each version of the tool words
    the line differently (Signer #1, V2 Signer, Signer (minSdkVersion=31...)), and may repeat it per scheme.
    Earlier keys of a rotated signature ("in lineage") and the source stamp do not sign the app."""
    found = [line for line in printed.splitlines() if "certificate SHA-256 digest:" in line
             and "lineage" not in line.lower() and "stamp" not in line.lower()]
    return sorted({line.rsplit(":", 1)[1].strip().lower() for line in found})


# ---- GitHub ----

GH = shutil.which("gh")
if GH and subprocess.run([GH, "api", f"repos/{REPO_NAME}", "--silent"], capture_output=True).returncode:
    GH = None  # not logged in


def api(path, raw=False, to=None):
    accept = "application/octet-stream" if to else "application/vnd.github.raw+json" if raw else "application/vnd.github+json"
    if GH:
        with open(to, "wb") if to else tempfile.TemporaryFile() as f:
            r = subprocess.run([GH, "api", "-H", f"Accept: {accept}", f"repos/{REPO_NAME}/{path}"], stdout=f, stderr=subprocess.PIPE)
            if r.returncode:
                raise Stop(f"GitHub: {r.stderr.decode(errors='replace').strip()[:200]}")
            if to:
                return None
            f.seek(0)
            data = f.read()
    else:
        req = urllib.request.Request(f"https://api.github.com/repos/{REPO_NAME}/{path}",
                                     headers={"Accept": accept, "User-Agent": "rom-repack"})
        try:
            with urllib.request.urlopen(req, timeout=120) as r:
                if to:
                    with open(to, "wb") as f:
                        shutil.copyfileobj(r, f)
                    return None
                data = r.read()
        except OSError as e:
            raise Stop(f"GitHub: {e}")
    return json.loads(data)


def last_commit(path):
    got = api(f"commits?sha=main&path={path}&per_page=1")
    return got[0]["commit"]["committer"]["date"] if got else None


# ---- Android SDK ----

def tool(name):
    """From $<NAME>, PATH, or the newest build-tools of the SDK."""
    given = os.environ.get(name.upper()) or shutil.which(name)
    if given:
        return given
    roots = [os.environ.get("ANDROID_HOME"), os.environ.get("ANDROID_SDK_ROOT"),
             os.path.join(os.environ.get("LOCALAPPDATA", ""), "Android", "Sdk"), os.path.expanduser("~/Android/Sdk")]
    for root in filter(None, roots):
        found = [p for end in ("", ".exe", ".bat") for p in glob.glob(os.path.join(root, "build-tools", "*", name + end))]
        if found:
            def version(p):
                return [int(n) for n in re.findall(r"\d+", os.path.basename(os.path.dirname(p)))]
            return max(found, key=version)
    return None


def inspect(path, apksigner, aapt):
    sha = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            sha.update(chunk)
    v = subprocess.run([apksigner, "verify", "--print-certs", "--min-sdk-version", "31", str(path)], capture_output=True)
    certs = []
    if v.returncode == 0:
        certs = signers(v.stdout.decode(errors="replace"))
    b = subprocess.run([aapt, "dump", "badging", str(path)], capture_output=True).stdout.decode(errors="replace")
    m = re.search(r"^package: name='([^']+)' versionCode='([0-9]+)'", b, re.M)
    asks = set(re.findall(r"^uses-permission: name='([^']+)'", b, re.M))
    return {"access": sorted(op for perm, op in SPECIAL_ACCESS.items() if perm in asks), "size": os.path.getsize(path), "sha256": sha.hexdigest(), "certs": certs,
            "pkg": m.group(1) if m else "?", "version": int(m.group(2)) if m else -1}


def main(out, cache):
    apksigner, aapt = tool("apksigner"), tool("aapt2") or tool("aapt")
    if not apksigner or not aapt:
        raise SystemExit("חסרים apksigner ו-aapt2 (Android SDK build-tools)")
    apps = read_tsv((HERE.parent / "tree/apps.tsv").read_text(encoding="utf-8"))
    release_cert = (HERE / "release-cert.sha256").read_text().split()[0]
    try:
        listed = {a["pkg"]: a for a in api("contents/dist/updates.json?ref=main", raw=True)["apps"]}
        release = api("releases/tags/apks")
        assets, page = {}, 1
        while True:  # the release object itself stops at a limit, the asset list has pages
            got = api(f"releases/{release['id']}/assets?per_page=100&page={page}")
            assets.update({a["name"]: a for a in got})
            if len(got) < 100:
                break
            page += 1
        shared = last_commit(SHARED)
    except Stop as e:
        raise SystemExit(str(e))
    problems = [f"{pkg}: ברשימת העדכונים אבל לא ב-aosp/tree/apps.tsv. להריץ git pull" for pkg in listed
                if pkg not in {a["pkg"] for a in apps}]

    cache.mkdir(parents=True, exist_ok=True)
    tmp = out.with_name(out.name + ".new")
    shutil.rmtree(tmp, ignore_errors=True)
    tmp.mkdir(parents=True)
    def take(app):
        pick = choose(app, listed, assets)
        check_fresh(assets[f"{app['dir']}-release.apk"]["updated_at"], [shared, last_commit(f"apps/{app['dir']}/app")])
        kept = cache / f"{pick['sha256']}.apk"
        if not kept.exists() or kept.stat().st_size != pick["size"]:
            part = kept.with_suffix(".part")
            api(f"releases/assets/{pick['asset']['id']}", to=part)
            os.replace(part, kept)
        facts = inspect(kept, apksigner, aapt)
        try:
            check_apk(app, pick, facts, release_cert)
        except Stop:
            kept.unlink()  # never reuse a file that failed
            raise
        (tmp / app["pkg"]).mkdir()
        try:
            os.link(kept, tmp / app["pkg"] / "base.apk")  # no second copy: the build PC is short on disk
        except OSError:
            shutil.copyfile(kept, tmp / app["pkg"] / "base.apk")
        return (app["dir"], app["pkg"], str(facts["version"]), pick["sha256"], ",".join(facts["access"]) or "-")

    rows = []
    with ThreadPoolExecutor(4) as pool:
        for app, job in [(a, pool.submit(take, a)) for a in apps]:
            try:
                rows.append(job.result())
                print(f"   {app['dir']:<16} {rows[-1][2]:>5}  {rows[-1][3][:12]}", flush=True)
            except Stop as e:
                problems.append(f"{app['dir']}: {e}")
                print(f"!! {problems[-1]}", flush=True)
    if problems:
        shutil.rmtree(tmp, ignore_errors=True)
        raise SystemExit("הערכה לא נבנתה:\n  " + "\n  ".join(problems))
    with open(tmp / "apps.tsv", "w", encoding="utf-8", newline="\n") as f:
        f.writelines("\t".join(r) + "\n" for r in rows)
    with open(tmp / "SHA256SUMS", "w", encoding="utf-8", newline="\n") as f:
        f.writelines(f"{sha}  {pkg}/base.apk\n" for _, pkg, _, sha, _ in rows)
    keep = {f"{r[3]}.apk" for r in rows}
    for old in cache.glob("*.apk"):  # the disk of the build PC is small
        if old.name not in keep:
            old.unlink()
    shutil.rmtree(out, ignore_errors=True)
    os.replace(tmp, out)
    print(f"   {len(rows)} apps, all signed with the FutureOS release key")


if __name__ == "__main__":
    for stream in (sys.stdout, sys.stderr):
        stream.reconfigure(encoding="utf-8")
    args = sys.argv[1:]
    if len(args) not in (1, 3) or (len(args) == 3 and args[1] != "--cache"):
        raise SystemExit(__doc__)
    target = pathlib.Path(args[0]).resolve()
    main(target, pathlib.Path(args[2]).resolve() if len(args) == 3 else target.with_name("apk-cache"))
