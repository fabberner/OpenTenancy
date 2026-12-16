#!/usr/bin/env node
// Third-party notices (requirement 050): combines the licenses of the backend runtime classpath (report of
// `./gradlew generateLicenseReport`) and of the frontend production dependencies (license-checker-rseidelsohn) into
// THIRD-PARTY-NOTICES.md in the repository root and frontend/public/licenses.json for the page "Licenses".
//
// Usage: (cd backend && ./gradlew generateLicenseReport) && (cd frontend && npm run licenses:notices)
// The output has no timestamps, so it only changes when the dependencies change.

import { execFileSync } from 'node:child_process';
import { existsSync, readFileSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = join(dirname(fileURLToPath(import.meta.url)), '..');
const backendReport = join(root, 'backend/build/reports/dependency-license/licenses.json');
const frontend = join(root, 'frontend');

/** Components that are not libraries of the code: fonts, the images of the Docker stack and the desktop app. */
const OTHER = [
  {
    name: 'Liberation fonts (in openpdf-fonts-extra)',
    version: '',
    license: 'SIL Open Font License 1.1',
    url: 'https://github.com/liberationfonts/liberation-fonts',
  },
  { name: 'PostgreSQL (Docker image postgres)', version: '19', license: 'PostgreSQL License', url: 'https://www.postgresql.org/about/licence/' },
  { name: 'Keycloak (Docker image)', version: '26', license: 'Apache License 2.0', url: 'https://www.keycloak.org' },
  { name: 'SeaweedFS (Docker image)', version: '4', license: 'Apache License 2.0', url: 'https://github.com/seaweedfs/seaweedfs' },
  { name: 'Mailpit (Docker image, development only)', version: '1', license: 'MIT License', url: 'https://github.com/axllent/mailpit' },
  { name: 'Caddy (Docker image, self-hosting package)', version: '2.10', license: 'Apache License 2.0', url: 'https://caddyserver.com' },
  { name: 'qrcode-generator (page /device-setup of the self-hosting package)', version: '2.0.4', license: 'MIT License', url: 'https://github.com/kazuhikoarase/qrcode-generator' },
  { name: 'AndroidX libraries (Android app)', version: '', license: 'Apache License 2.0', url: 'https://developer.android.com/jetpack/androidx' },
  { name: 'nginx (Docker image nginx-unprivileged)', version: '1.31', license: 'BSD 2-Clause License', url: 'https://nginx.org/LICENSE' },
  { name: 'Eclipse Temurin (Docker image, Java runtime)', version: '25', license: 'GPL 2.0 with Classpath Exception', url: 'https://adoptium.net' },
  { name: 'Electron with Chromium (desktop app)', version: '45', license: 'MIT License; Chromium: BSD 3-Clause and others (LICENSES.chromium.html in the app)', url: 'https://www.electronjs.org' },
  { name: 'PostgreSQL binaries (desktop app, zonky embedded-postgres-binaries)', version: '18.7', license: 'PostgreSQL License; binaries packaged under Apache License 2.0', url: 'https://github.com/zonkyio/embedded-postgres-binaries' },
  { name: 'Eclipse Temurin (desktop app, Java runtime made with jlink)', version: '25', license: 'GPL 2.0 with Classpath Exception', url: 'https://adoptium.net' },
];

function backend() {
  if (!existsSync(backendReport)) {
    console.error('Missing backend report – run "./gradlew generateLicenseReport" in backend first.');
    process.exit(1);
  }
  const report = JSON.parse(readFileSync(backendReport, 'utf8'));
  return report.dependencies
    .map((d) => ({
      name: d.moduleName,
      version: d.moduleVersion,
      license: [...new Set((d.moduleLicenses ?? []).map((l) => l.moduleLicense).filter(Boolean))]
        .filter((l) => l !== 'None')
        .join(' OR '),
      url: (d.moduleUrls ?? [])[0] ?? (d.moduleLicenses ?? []).find((l) => l.moduleLicenseUrl)?.moduleLicenseUrl ?? '',
    }))
    .sort((a, b) => a.name.localeCompare(b.name));
}

function frontendDependencies(cwd = frontend) {
  const bin = join(cwd, 'node_modules/.bin/license-checker-rseidelsohn');
  const output = execFileSync(bin, ['--production', '--excludePrivatePackages', '--json'], {
    cwd,
    encoding: 'utf8',
    maxBuffer: 64 * 1024 * 1024,
  });
  return Object.entries(JSON.parse(output))
    .map(([id, info]) => {
      const at = id.lastIndexOf('@');
      return {
        name: id.slice(0, at),
        version: id.slice(at + 1),
        license: Array.isArray(info.licenses) ? info.licenses.join(' OR ') : (info.licenses ?? ''),
        url: info.repository ?? info.url ?? '',
      };
    })
    .sort((a, b) => a.name.localeCompare(b.name));
}

function table(entries) {
  const escape = (value) => String(value).replaceAll('|', String.raw`\|`);
  return [
    '| Component | Version | License |',
    '| --- | --- | --- |',
    ...entries.map((e) => `| ${e.url ? `[${escape(e.name)}](${e.url})` : escape(e.name)} | ${escape(e.version)} | ${escape(e.license)} |`),
  ].join('\n');
}

/** Runtime packages of the desktop app (electron-updater and its dependencies), if its node_modules exist. */
function desktopDependencies() {
  const desktop = join(root, 'desktop');
  if (!existsSync(join(desktop, 'node_modules/.bin/license-checker-rseidelsohn'))) {
    console.error('Missing desktop/node_modules – run "npm ci" in desktop first.');
    process.exit(1);
  }
  return frontendDependencies(desktop).map((d) => ({ ...d, name: `${d.name} (desktop app)` }));
}

function mobileDependencies() {
  const mobile = join(root, 'mobile');
  if (!existsSync(join(mobile, 'node_modules/.bin/license-checker-rseidelsohn'))) {
    console.error('Missing mobile/node_modules – run "npm ci" in mobile first.');
    process.exit(1);
  }
  return frontendDependencies(mobile).map((d) => ({ ...d, name: `${d.name} (apps)` }));
}

const notices = {
  backend: backend(),
  frontend: frontendDependencies(),
  other: [...OTHER, ...desktopDependencies(), ...mobileDependencies()],
};

const markdown = `# Third-party notices

OpenTenancy – Copyright © 2026 Fabian Berner. Licensed under the GNU Affero General Public License 3.0 (see [LICENSE](LICENSE)).

The software uses the following third-party components under their own licenses. The list is generated by
\`scripts/third-party-notices.mjs\` from the dependencies of the backend (runtime classpath) and of the frontend
(production dependencies); the full license texts are in the components' distributions and, for the frontend, in
\`3rdpartylicenses.txt\` of the build. Allowed licenses: see \`backend/config/licenses/README.md\`.

## Backend (${notices.backend.length} libraries)

${table(notices.backend)}

## Frontend (${notices.frontend.length} packages)

${table(notices.frontend)}

## Fonts, Docker images and desktop app

${table(notices.other)}
`;

writeFileSync(join(root, 'THIRD-PARTY-NOTICES.md'), markdown);
writeFileSync(join(frontend, 'public/licenses.json'), JSON.stringify(notices, null, 2) + '\n');
console.log(
  `THIRD-PARTY-NOTICES.md and frontend/public/licenses.json: ${notices.backend.length} backend, ` +
    `${notices.frontend.length} frontend, ${notices.other.length} other components.`,
);
