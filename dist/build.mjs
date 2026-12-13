// Render build for the "futureos-dist" static site (render.yaml). Writes dist/out:
//   pubkey.txt                         the public key phones must carry
//   malware-db/stalkerware.tsv(.sig)   the reviewed list from security/malware-db, signed here
//   updates/manifest.json              {manifest, sig} built from dist/updates.json
// Plain Node, no packages. Prints the public key, never the seed or the private key.
import { copyFileSync, mkdirSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { buildManifest, keyFromSeed, publicKeyB64, signB64, verifyB64 } from './lib.mjs';

const here = dirname(fileURLToPath(import.meta.url));
const repo = join(here, '..');
const out = join(here, 'out');

const key = keyFromSeed(process.env.DIST_SIGNING_SEED);
const pub = publicKeyB64(key);

rmSync(out, { recursive: true, force: true });
mkdirSync(join(out, 'malware-db'), { recursive: true });
mkdirSync(join(out, 'updates'), { recursive: true });

writeFileSync(join(out, 'pubkey.txt'), pub + '\n');

const tsv = readFileSync(join(repo, 'security/malware-db/stalkerware.tsv'));
const tsvSig = signB64(key, tsv);
if (!verifyB64(pub, tsv, tsvSig)) throw new Error('malware list signature does not verify');
copyFileSync(join(repo, 'security/malware-db/stalkerware.tsv'), join(out, 'malware-db/stalkerware.tsv'));
writeFileSync(join(out, 'malware-db/stalkerware.tsv.sig'), tsvSig);

const updates = JSON.parse(readFileSync(join(here, 'updates.json'), 'utf8'));
const manifest = buildManifest(updates);
const sig = signB64(key, Buffer.from(manifest, 'utf8'));
if (!verifyB64(pub, Buffer.from(manifest, 'utf8'), sig)) throw new Error('manifest signature does not verify');
writeFileSync(join(out, 'updates/manifest.json'), JSON.stringify({ manifest, sig }));

console.log(`FUTUREOS_DIST_PUBKEY=${pub}`);
console.log(`signed: malware list, update manifest with ${JSON.parse(manifest).updates.length} apps`);
