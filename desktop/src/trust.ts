import type { Installation } from './installations';

/** What to do with a certificate the operating system does not trust. */
export type TrustDecision = 'trusted' | 'ask' | 'changed' | 'refused';

/**
 * Self-signed certificates (e.g. the NAS in "lan" mode with the local CA of Caddy) are trusted only after the user
 * confirmed their fingerprint once; the fingerprint is pinned per host (decision 288). A different certificate for a
 * pinned host is refused, because it may be an attack.
 */
export function decide(
  host: string,
  fingerprint: string,
  installations: readonly Installation[],
): TrustDecision {
  const installation = installations.find(
    (i) => hostOf(i.url) === host || hostOf(i.authority) === host,
  );
  if (!installation) {
    return 'refused';
  }
  const pinned = installation.trusted?.[host];
  if (!pinned) {
    return 'ask';
  }
  return pinned === fingerprint ? 'trusted' : 'changed';
}

/** Host and port of an address ("192.168.1.20:8443"), as certificates are pinned per host and port. */
export function hostOf(url: string | undefined): string | undefined {
  if (!url) {
    return undefined;
  }
  try {
    return new URL(url).host;
  } catch {
    return undefined;
  }
}

/**
 * The fingerprint as shown to the user: the SHA-256 hash in hex groups "AB:CD:…", as browsers and `openssl x509
 * -fingerprint -sha256` show it. Electron gives it as "sha256/<base64>".
 */
export function formatFingerprint(fingerprint: string): string {
  const match = /^sha256\/([A-Za-z0-9+/=]+)$/.exec(fingerprint);
  if (!match) {
    return fingerprint;
  }
  const hex = Buffer.from(match[1], 'base64').toString('hex').toUpperCase();
  return (hex.match(/.{2}/g) ?? []).join(':');
}
