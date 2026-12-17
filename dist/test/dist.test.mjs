import { test } from 'node:test';
import assert from 'node:assert/strict';
import { APK_URL_PREFIX, APK_URL_PREFIXES, MANIFEST_DAYS, apkUrlPrefix, buildManifest, entryProblem, keyFromSeed, publicKeyB64, signB64, verifyB64 } from '../lib.mjs';

const SEED = 'a'.repeat(44);
const entry = () => ({
  pkg: 'com.future.calculator', version_code: 205, version_name: '1.0',
  size: 1234, sha256: 'ab'.repeat(32), asset: 'Calculator-205.apk',
});

test('same seed gives the same key, another seed another key', () => {
  const a = publicKeyB64(keyFromSeed(SEED));
  assert.equal(a, publicKeyB64(keyFromSeed(SEED)));
  assert.notEqual(a, publicKeyB64(keyFromSeed('b'.repeat(44))));
  assert.match(a, /^MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAE[A-Za-z0-9+/]{86}==$/);
});

test('missing or short seed is refused', () => {
  assert.throws(() => keyFromSeed(undefined));
  assert.throws(() => keyFromSeed('short'));
});

test('signature verifies, and fails on changed bytes or another key', () => {
  const key = keyFromSeed(SEED);
  const pub = publicKeyB64(key);
  const data = Buffer.from('P\tcom.evil.spy\n');
  const sig = signB64(key, data);
  assert.ok(verifyB64(pub, data, sig));
  assert.ok(!verifyB64(pub, Buffer.from('P\tcom.evil.spz\n'), sig));
  assert.ok(!verifyB64(publicKeyB64(keyFromSeed('c'.repeat(44))), data, sig));
});

test('manifest has the phone shape, for every device, valid for 30 days', () => {
  const now = 1_800_000_000_000;
  const m = JSON.parse(buildManifest({ apps: [entry()] }, now));
  assert.equal(m.v, 1);
  assert.equal(m.device_id, '*');
  assert.equal(m.issued_at, now);
  assert.equal(m.expires_at, now + 30 * 24 * 3600 * 1000);
  assert.equal(MANIFEST_DAYS, 30);
  assert.deepEqual(m.updates[0], {
    release_id: 'com.future.calculator-205', kind: 'apk', pkg: 'com.future.calculator',
    version_code: 205, version_name: '1.0', size: 1234, sha256: 'ab'.repeat(32), notes_he: '',
    path: APK_URL_PREFIX + 'Calculator-205.apk',
  });
  assert.equal(JSON.parse(buildManifest({ apps: [] }, now)).updates.length, 0);
});

test('bad entries stop the build', () => {
  for (const bad of [
    { pkg: 'com.evil.app' }, { version_code: 0 }, { size: 91 * 1024 * 1024 }, { sha256: 'xyz' },
    { asset: '../x.apk' }, { asset: 'a/b.apk' }, { version_name: 7 },
  ]) {
    assert.ok(entryProblem({ ...entry(), ...bad }), JSON.stringify(bad));
    assert.throws(() => buildManifest({ apps: [{ ...entry(), ...bad }] }));
  }
  assert.throws(() => buildManifest({ apps: [entry(), entry()] }), /twice/);
  assert.equal(entryProblem(entry()), null);
});

test('APK host: code repo by default, public files repo only by name', () => {
  assert.equal(apkUrlPrefix(undefined), APK_URL_PREFIXES.code);
  assert.equal(apkUrlPrefix(''), APK_URL_PREFIXES.code);
  assert.equal(apkUrlPrefix('releases'), APK_URL_PREFIXES.releases);
  assert.throws(() => apkUrlPrefix('https://evil.example/'), /APK_HOST/);
  const m = JSON.parse(buildManifest({ apps: [entry()] }, Date.now(), APK_URL_PREFIXES.releases));
  assert.equal(m.updates[0].path, APK_URL_PREFIXES.releases + 'Calculator-205.apk');
});
