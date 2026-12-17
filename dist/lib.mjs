// Signing for the FutureOS distribution site (Render static site "futureos-dist").
//
// Render generates DIST_SIGNING_SEED itself (render.yaml, generateValue) and keeps it only in
// the site's build environment. The build derives an ECDSA P-256 key from it, so the private
// key is never written to git, CI logs or a chat, and every build of the site gets the same key.
// Only the public key is published (pubkey.txt and the build log); phones carry it.
import { createECDH, createPrivateKey, createPublicKey, hkdfSync, sign, verify } from 'node:crypto';

const P256_ORDER = 0xffffffff00000000ffffffffffffffffbce6faada7179e84f3b9cac2fc632551n;

// A signed list stays valid this long. Short on purpose: a stolen or replayed old list stops
// working within a month (the phone also rejects a list older than the last one it accepted,
// UpdatePolicy.notRolledBack). The site must be rebuilt (any deploy) at least this often, or
// phones stop seeing updates until the next build.
export const MANIFEST_DAYS = 30;
export const MAX_APK_BYTES = 90 * 1024 * 1024; // same cap as UpdatePolicy.MAX_SIZE on the phone
// Where phones download the APKs. Today the code repo's "apks" release. Before the code repo goes
// private, set APK_HOST=releases on the Render site so phones use the public files-only repo
// FutureOS-releases instead (the workflow mirrors every APK there once RELEASES_TOKEN is set).
// Only these two values exist on purpose: the phone (UpdatePolicy.DIST_PATH_RE) accepts only them.
export const APK_URL_PREFIXES = {
  code: 'https://github.com/yairzandberg10/FutureOS-/releases/download/apks/',
  releases: 'https://github.com/yairzandberg10/FutureOS-releases/releases/download/apks/',
};
export function apkUrlPrefix(host = process.env.APK_HOST) {
  if (!host) return APK_URL_PREFIXES.code;
  const p = APK_URL_PREFIXES[host];
  if (!p) throw new Error(`APK_HOST must be "code" or "releases", got "${host}"`);
  return p;
}
export const APK_URL_PREFIX = APK_URL_PREFIXES.code;

const PKG_RE = /^com\.future\.[a-z0-9_.]{1,64}$/;
const SHA_RE = /^[0-9a-f]{64}$/;
const ASSET_RE = /^[A-Za-z0-9._-]{1,80}\.apk$/;

/** Deterministic P-256 key from the seed. Same seed, same key. */
export function keyFromSeed(seed) {
  if (typeof seed !== 'string' || seed.length < 32) throw new Error('DIST_SIGNING_SEED is missing or too short');
  for (let i = 0; i < 100; i++) {
    const d = Buffer.from(hkdfSync('sha256', seed, 'FutureOS dist v1', `p256 signing key ${i}`, 32));
    const v = BigInt('0x' + d.toString('hex'));
    if (v === 0n || v >= P256_ORDER) continue;
    const ecdh = createECDH('prime256v1');
    ecdh.setPrivateKey(d);
    const pub = ecdh.getPublicKey(); // 0x04 | x | y
    const privateKey = createPrivateKey({
      format: 'jwk',
      key: {
        kty: 'EC', crv: 'P-256',
        d: d.toString('base64url'),
        x: pub.subarray(1, 33).toString('base64url'),
        y: pub.subarray(33).toString('base64url'),
      },
    });
    return privateKey;
  }
  throw new Error('could not derive a key');
}

/** Public key as base64 SPKI DER, the format the phone apps embed. */
export function publicKeyB64(privateKey) {
  return createPublicKey(privateKey).export({ type: 'spki', format: 'der' }).toString('base64');
}

/** ECDSA-SHA256 signature, base64 of DER (what FutureUI and Settings verify). */
export function signB64(privateKey, bytes) {
  return sign('sha256', bytes, privateKey).toString('base64');
}

export function verifyB64(publicKeySpkiB64, bytes, sigB64) {
  const key = createPublicKey({ key: Buffer.from(publicKeySpkiB64, 'base64'), format: 'der', type: 'spki' });
  return verify('sha256', bytes, key, Buffer.from(sigB64, 'base64'));
}

/** Checks one entry of dist/updates.json. Returns an error string or null. */
export function entryProblem(e) {
  if (!e || typeof e !== 'object') return 'not an object';
  if (!PKG_RE.test(e.pkg ?? '')) return `bad package ${e.pkg}`;
  if (!Number.isSafeInteger(e.version_code) || e.version_code <= 0) return `bad version_code for ${e.pkg}`;
  if (typeof e.version_name !== 'string' || e.version_name.length > 64) return `bad version_name for ${e.pkg}`;
  if (!Number.isSafeInteger(e.size) || e.size <= 0 || e.size > MAX_APK_BYTES) return `bad size for ${e.pkg}`;
  if (!SHA_RE.test(e.sha256 ?? '')) return `bad sha256 for ${e.pkg}`;
  if (!ASSET_RE.test(e.asset ?? '')) return `bad asset name for ${e.pkg}`;
  if (e.notes_he !== undefined && (typeof e.notes_he !== 'string' || e.notes_he.length > 2000)) return `bad notes for ${e.pkg}`;
  return null;
}

/**
 * The signed update manifest for every phone. Same shape as the server's per-device manifest,
 * with device_id "*" and a long lifetime, because a static site can't sign per request.
 * The phone still refuses anything that isn't newer than what is installed.
 */
export function buildManifest(updates, now = Date.now(), prefix = apkUrlPrefix()) {
  const apps = Array.isArray(updates?.apps) ? updates.apps : [];
  const seen = new Set();
  const list = [];
  for (const e of apps) {
    const problem = entryProblem(e);
    if (problem) throw new Error(`dist/updates.json: ${problem}`);
    if (seen.has(e.pkg)) throw new Error(`dist/updates.json: ${e.pkg} appears twice`);
    seen.add(e.pkg);
    list.push({
      release_id: `${e.pkg}-${e.version_code}`,
      kind: 'apk',
      pkg: e.pkg,
      version_code: e.version_code,
      version_name: e.version_name,
      size: e.size,
      sha256: e.sha256,
      notes_he: e.notes_he ?? '',
      path: prefix + e.asset,
    });
  }
  return JSON.stringify({
    v: 1,
    device_id: '*',
    issued_at: now,
    expires_at: now + MANIFEST_DAYS * 24 * 3600 * 1000,
    updates: list,
  });
}
