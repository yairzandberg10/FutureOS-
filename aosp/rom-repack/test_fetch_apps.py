"""python3 aosp/rom-repack/test_fetch_apps.py  - the rules that keep a wrong APK out of a flash kit."""
import pathlib
import sys
import unittest

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import fetch_apps as f  # noqa: E402

A, B, KEY = "a" * 64, "b" * 64, "c" * 64
APP = {"dir": "Clock", "pkg": "com.future.clock", "cert": "default"}


def listed(**change):
    return {"com.future.clock": {"asset": "Clock-209.apk", "size": 10, "sha256": A, "version_code": 209, **change}}


def assets(sha=A, **more):
    return {"Clock-release.apk": {"name": "Clock-release.apk", "size": 10, "digest": f"sha256:{sha}"},
            "Clock-209.apk": {"name": "Clock-209.apk", "size": 10}, **more}


def facts(**change):
    return {"size": 10, "sha256": A, "certs": [KEY], "pkg": "com.future.clock", "version": 209, **change}


class FetchApps(unittest.TestCase):
    def stops(self, call, *args):
        self.assertRaises(f.Stop, call, *args)

    def test_takes_the_listed_version(self):
        got = f.choose(APP, listed(), assets())
        self.assertEqual((got["asset"]["name"], got["version"], got["sha256"]), ("Clock-209.apk", 209, A))
        f.check_apk(APP, got, facts(), KEY)

    def test_app_too_big_for_the_list_comes_from_the_release(self):
        got = f.choose(APP, {}, assets())
        self.assertEqual((got["asset"]["name"], got["version"], got["sha256"]), ("Clock-release.apk", None, A))

    def test_missing_app_stops(self):
        self.stops(f.choose, APP, listed(), {})
        only_release = assets()
        del only_release["Clock-209.apk"]
        self.stops(f.choose, APP, listed(), only_release)

    def test_no_hash_and_no_list_stops(self):
        no_digest = {"Clock-release.apk": {"name": "Clock-release.apk", "size": 10, "digest": None}}
        self.stops(f.choose, APP, {}, no_digest)

    def test_release_newer_than_the_list_stops(self):
        self.stops(f.choose, APP, listed(), assets(sha=B))

    def test_code_newer_than_the_apk_stops(self):
        f.check_fresh("2026-12-25T03:58:47Z", ["2026-12-25T03:55:46Z", None])
        self.stops(f.check_fresh, "2026-12-25T03:58:47Z", ["2026-12-24T00:00:00Z", "2026-12-25T04:00:00Z"])

    def test_wrong_file_stops(self):
        pick = f.choose(APP, listed(), assets())
        for bad in ({"sha256": B}, {"size": 11}, {"certs": [B]}, {"certs": []}, {"certs": [KEY, B]},
                    {"pkg": "com.future.clock2"}, {"version": 208}):
            self.stops(f.check_apk, APP, pick, facts(**bad), KEY)

    def test_signers_in_every_wording(self):
        for line in ("Signer #1", "V2 Signer:", "V3 Signer: (minSdkVersion=28, maxSdkVersion=2147483647)"):
            self.assertEqual(f.signers(f"{line} certificate DN: CN=x\n{line} certificate SHA-256 digest: {KEY}\r\n"
                                       f"{line} public key SHA-256 digest: {B}\n"), [KEY])
        self.assertEqual(f.signers(f"Signer #1 certificate SHA-256 digest: {KEY}\nSigner #2 certificate SHA-256 digest: {A}"), [A, KEY])
        self.assertEqual(f.signers(f"Signer #1 certificate SHA-256 digest: {KEY}\nSigner #1 in lineage certificate SHA-256 digest: {A}"), [KEY])
        self.assertEqual(f.signers("DOES NOT VERIFY"), [])

    def test_real_app_list(self):
        rows = f.read_tsv((f.HERE.parent / "tree/apps.tsv").read_text(encoding="utf-8"))
        self.assertIn("com.future.setup", {r["pkg"] for r in rows})
        self.assertIn("com.future.assistant", {r["pkg"] for r in rows})


if __name__ == "__main__":
    unittest.main()
