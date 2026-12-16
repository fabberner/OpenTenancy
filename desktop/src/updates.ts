/**
 * Automatic updates of the desktop app (requirement 101): only for builds that the release workflow marked with
 * `otUpdates` – signed builds of the public repository – and never in development or tests.
 */
export function updatesEnabled(
  packaged: boolean,
  metadata: { otUpdates?: unknown },
  env: NodeJS.ProcessEnv,
): boolean {
  return packaged && metadata.otUpdates === true && env.OT_DESKTOP_NO_UPDATES !== '1';
}

/** The repository of the source (AGPL-3.0 § 13); a fork sets its own in package.json ("repository"). */
export function sourceUrl(metadata: { repository?: unknown }, version: string): string {
  const repository =
    typeof metadata.repository === 'string'
      ? metadata.repository
      : typeof metadata.repository === 'object' &&
          metadata.repository !== null &&
          'url' in metadata.repository
        ? String((metadata.repository as { url: unknown }).url)
        : 'https://github.com/fabberner/OpenTenancy';
  let base = repository.replace(/^git\+/, '').replace(/\.git$/, '');
  // Trailing slashes without a regular expression (linear for any input, requirement 107).
  while (base.endsWith('/')) {
    base = base.slice(0, -1);
  }
  return /^\d{4}\.\d{1,2}\.\d+(-alpha\.\d+)?$/.test(version) ? `${base}/tree/v${version}` : base;
}
