"""Builds dist/updates.json from the versioned APKs in the GitHub release "apks".

Runs in release-apks.yml after the APKs are uploaded. Two steps:
  pick  <names-file>            print the newest "<App>-<versionCode>.apk" of each app, one a line,
                                then a line "---", then the older ones that can be deleted
                                (each app keeps its two newest)
  build <apk-dir> <out-json>    read package, versionCode and versionName with aapt2, add size
                                and SHA-256, write the JSON that dist/build.mjs signs on Render
"""
import hashlib
import json
import os
import re
import subprocess
import sys

ASSET_RE = re.compile(r"^([A-Za-z0-9_]+)-([0-9]{1,9})\.apk$")
# Same rule as UpdatePolicy.FUTURE_PKG_RE on the phone and PKG_RE in dist/lib.mjs:
# an app outside com.future.* is never offered, so it stays out of the list.
PKG_RE = re.compile(r"^com\.future\.[a-z0-9_.]{1,64}$")
MAX_APK_BYTES = 90 * 1024 * 1024  # UpdatePolicy.MAX_SIZE on the phone
KEEP = 2


def pick(names_file):
    by_app = {}
    with open(names_file, encoding="utf-8") as f:
        for name in (line.strip() for line in f):
            m = ASSET_RE.match(name)
            if m:
                by_app.setdefault(m.group(1), []).append((int(m.group(2)), name))
    newest, old = [], []
    for app in sorted(by_app):
        versions = sorted(by_app[app], reverse=True)
        newest.append(versions[0][1])
        old.extend(name for _, name in versions[KEEP:])
    print("\n".join(newest))
    print("---")
    if old:
        print("\n".join(old))


def badging(aapt2, apk):
    text = subprocess.run([aapt2, "dump", "badging", apk], check=True, capture_output=True, text=True).stdout
    m = re.search(r"^package: name='([^']+)' versionCode='([0-9]+)' versionName='([^']*)'", text, re.M)
    if not m:
        raise SystemExit(f"aapt2 could not read {apk}")
    return m.group(1), int(m.group(2)), m.group(3)


def build(apk_dir, out_json):
    aapt2 = os.environ.get("AAPT2", "aapt2")
    apps = []
    for name in sorted(os.listdir(apk_dir)):
        m = ASSET_RE.match(name)
        if not m:
            continue
        path = os.path.join(apk_dir, name)
        size = os.path.getsize(path)
        if size > MAX_APK_BYTES:
            print(f"skip {name}: {size} bytes is over the phone's update limit", file=sys.stderr)
            continue
        pkg, version_code, version_name = badging(aapt2, path)
        if not PKG_RE.match(pkg):
            print(f"skip {name}: {pkg} is not a com.future.* app, phones would refuse it", file=sys.stderr)
            continue
        if version_code != int(m.group(2)):
            raise SystemExit(f"{name}: file name says {m.group(2)}, APK says {version_code}")
        sha = hashlib.sha256()
        with open(path, "rb") as f:
            for chunk in iter(lambda: f.read(1 << 20), b""):
                sha.update(chunk)
        apps.append({
            "pkg": pkg,
            "version_code": version_code,
            "version_name": version_name[:64],
            "size": size,
            "sha256": sha.hexdigest(),
            "asset": name,
        })
    pkgs = [a["pkg"] for a in apps]
    if len(pkgs) != len(set(pkgs)):
        raise SystemExit("two apps have the same package name")
    with open(out_json, "w", encoding="utf-8") as f:
        json.dump({"apps": apps}, f, indent=2, ensure_ascii=False)
        f.write("\n")
    print(f"{len(apps)} apps in {out_json}")


if __name__ == "__main__":
    if len(sys.argv) == 3 and sys.argv[1] == "pick":
        pick(sys.argv[2])
    elif len(sys.argv) == 4 and sys.argv[1] == "build":
        build(sys.argv[2], sys.argv[3])
    else:
        raise SystemExit(__doc__)
