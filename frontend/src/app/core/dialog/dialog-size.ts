/**
 * The three widths of dialogs (requirement 190, decision 553): small for confirmations and short forms, medium for
 * forms, large for forms with tables or a preview. Phones show every dialog full screen (requirement 118, styles.scss).
 *
 * Usage: `dialog.open(Component, { ...dialogSize('m'), data })`.
 */
export type DialogSize = 's' | 'm' | 'l';

export const DIALOG_WIDTHS: Readonly<Record<DialogSize, string>> = {
  s: '28rem',
  m: '40rem',
  l: '56rem',
};

export function dialogSize(size: DialogSize): { width: string; maxWidth: string } {
  return { width: DIALOG_WIDTHS[size], maxWidth: '100vw' };
}
