/**
 * A unique person name for a test run: names consist of letters only (decision 129), so the time stamp is written
 * with the letters a–z, e.g. "Mieter-Bqxzfh".
 */
export function uniqueName(prefix: string): string {
  let n = Date.now() * 1000 + Math.floor(Math.random() * 1000);
  let letters = '';
  while (n > 0) {
    letters = String.fromCharCode(97 + (n % 26)) + letters;
    n = Math.floor(n / 26);
  }
  return `${prefix}-${letters.charAt(0).toUpperCase()}${letters.slice(1)}`;
}
