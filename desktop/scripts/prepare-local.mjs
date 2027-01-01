// Assembles the parts of the local desktop app (requirement 100, ADR-041) for this computer's system and processor:
//   build/local/postgres.tgz, postgres.version  PostgreSQL binaries (zonky embedded-postgres-binaries, Maven Central),
//                                               repacked from xz to gzip, which every tar reads without xz installed
//   build/local/runtime/                        Java runtime made with jlink from JAVA_HOME (Java 25)
//   build/local/app.jar                         the backend (cd backend && ./gradlew bootJar)
//   build/local/frontend/                       the built frontend (cd frontend && npm run build)
// Usage: node scripts/prepare-local.mjs   (needs JAVA_HOME of a Java 25 JDK)
import { createHash } from 'node:crypto';
import { execFileSync } from 'node:child_process';
import {
  cpSync,
  existsSync,
  mkdirSync,
  readFileSync,
  readdirSync,
  rmSync,
  symlinkSync,
  writeFileSync,
} from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const POSTGRES_VERSION = '19.0.0';
const ARTIFACTS = {
  'darwin-arm64': 'darwin-arm64v8',
  'darwin-x64': 'darwin-amd64',
  'linux-x64': 'linux-amd64',
  'linux-arm64': 'linux-arm64v8',
  'win32-x64': 'windows-amd64',
};
// The modules the backend needs (checked with jdeps on the boot jar); jdk.localedata for German formats.
const MODULES = [
  'java.base',
  'java.compiler',
  'java.desktop',
  'java.instrument',
  'java.logging',
  'java.management',
  'java.naming',
  'java.net.http',
  'java.prefs',
  'java.rmi',
  'java.scripting',
  'java.security.jgss',
  'java.security.sasl',
  'java.sql',
  'java.sql.rowset',
  'java.transaction.xa',
  'java.xml',
  'jdk.charsets',
  'jdk.crypto.cryptoki',
  'jdk.jfr',
  'jdk.localedata',
  'jdk.management',
  'jdk.naming.dns',
  'jdk.net',
  'jdk.unsupported',
  'jdk.zipfs',
];

const root = join(dirname(fileURLToPath(import.meta.url)), '..');
const out = join(root, 'build', 'local');
const cache = join(root, 'build', 'cache');
const target = `${process.platform}-${process.arch}`;
const artifact = ARTIFACTS[target];
if (!artifact) {
  throw new Error(`No PostgreSQL binaries for ${target}`);
}
const javaHome = process.env.JAVA_HOME;
if (!javaHome) {
  throw new Error('JAVA_HOME must point to a Java 25 JDK');
}
const tool = (name) => join(javaHome, 'bin', process.platform === 'win32' ? `${name}.exe` : name);
// The tar of Windows itself, not one of Git in the PATH (src/local/tar.ts).
const tar =
  process.platform === 'win32'
    ? join(process.env.SystemRoot || 'C:\\Windows', 'System32', 'tar.exe')
    : 'tar';
// A runtime of another Java version would only fail when the backend starts (UnsupportedClassVersionError).
const release = /^JAVA_VERSION="(\d+)/m.exec(readFileSync(join(javaHome, 'release'), 'utf8'))?.[1];
if (release !== '25') {
  throw new Error(
    `JAVA_HOME (${javaHome}) is Java ${release ?? 'unknown'}; the backend needs a Java 25 JDK`,
  );
}

rmSync(out, { recursive: true, force: true });
mkdirSync(out, { recursive: true });
mkdirSync(cache, { recursive: true });

// PostgreSQL: the jar from Maven Central, checked against its SHA-1, holds one .txz.
const name = `embedded-postgres-binaries-${artifact}-${POSTGRES_VERSION}.jar`;
const url = `https://repo1.maven.org/maven2/io/zonky/test/postgres/embedded-postgres-binaries-${artifact}/${POSTGRES_VERSION}/${name}`;
const jar = join(cache, name);
if (!existsSync(jar)) {
  writeFileSync(jar, await download(url));
}
// SHA-512 from Maven Central (requirement 107: SHA-1 is too weak to prove a download).
const expected = (await download(`${url}.sha512`)).toString().trim().slice(0, 128);
const actual = createHash('sha512').update(readFileSync(jar)).digest('hex');
if (expected !== actual) {
  rmSync(jar);
  throw new Error(`Checksum of ${name} does not match`);
}
const unpacked = join(cache, `postgres-${artifact}`);
rmSync(unpacked, { recursive: true, force: true });
mkdirSync(unpacked);
execFileSync(tool('jar'), ['xf', jar], { cwd: unpacked });
const txz = readdirSync(unpacked).find((file) => file.endsWith('.txz'));
const binaries = join(unpacked, 'postgres');
mkdirSync(binaries);
execFileSync(tar, ['-xJf', join(unpacked, txz), '-C', binaries]);
dedupe(join(binaries, 'lib'));
execFileSync(tar, ['-czf', join(out, 'postgres.tgz'), '-C', binaries, '.']);
writeFileSync(join(out, 'postgres.version'), `${POSTGRES_VERSION}\n`);

// Java runtime.
execFileSync(
  tool('jlink'),
  [
    '--add-modules',
    MODULES.join(','),
    '--strip-java-debug-attributes',
    '--no-man-pages',
    '--no-header-files',
    '--compress=zip-6',
    '--output',
    join(out, 'runtime'),
  ],
  { stdio: 'inherit' },
);

// Backend and frontend.
cpSync(join(root, '..', 'backend', 'build', 'libs', 'app.jar'), join(out, 'app.jar'));
cpSync(join(root, '..', 'frontend', 'dist', 'opentenancy', 'browser'), join(out, 'frontend'), {
  recursive: true,
});
console.log(`Prepared ${out} for ${target}`);

/** Maven Central refuses requests now and then (429) or answers with an error: up to five attempts with a pause. */
async function download(address) {
  for (let attempt = 1; ; attempt++) {
    const response = await fetch(address).catch((error) => ({ ok: false, status: error.message }));
    if (response.ok) {
      return Buffer.from(await response.arrayBuffer());
    }
    const final = response.status >= 400 && response.status < 500 && response.status !== 429;
    if (final || attempt === 5) {
      throw new Error(`Download failed: ${address} (${response.status})`);
    }
    console.log(`Download attempt ${attempt} failed (${response.status}), trying again`);
    await new Promise((resolve) => setTimeout(resolve, attempt * 15_000));
  }
}

/**
 * The packages hold the versions of a library as full copies (libicudata.77.1.dylib, .77.dylib, .dylib); the copies
 * become links to the file with the longest name, which halves the download. Windows keeps its files (no links).
 */
function dedupe(dir) {
  if (process.platform === 'win32') {
    return;
  }
  const groups = new Map();
  for (const file of readdirSync(dir, { withFileTypes: true })) {
    if (!file.isFile()) {
      continue;
    }
    const hash = createHash('sha256')
      .update(readFileSync(join(dir, file.name)))
      .digest('hex');
    groups.set(hash, [...(groups.get(hash) ?? []), file.name]);
  }
  for (const names of groups.values()) {
    if (names.length < 2) {
      continue;
    }
    const [keep, ...copies] = names.sort((a, b) => b.length - a.length);
    for (const copy of copies) {
      rmSync(join(dir, copy));
      symlinkSync(keep, join(dir, copy));
    }
  }
}
