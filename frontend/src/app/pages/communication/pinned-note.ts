/** What the list icon of pinned notes needs of a contact or property row. */
export interface PinnedNotes {
  readonly pinnedNotes: number;
  readonly pinnedNote?: string | null;
}

/**
 * The tooltip of the pin icon in the property and contact lists (requirements 125, 221): the note pinned last – subject
 * and start of the text – plus "(+ n more)", for users who may read notes (decision 636); the count for all others.
 */
export function pinnedNoteText(
  row: PinnedNotes,
  t: (key: string, params?: Record<string, unknown>) => string,
): string {
  if (!row.pinnedNote) {
    return t('notes.listIcon', { count: row.pinnedNotes });
  }
  const more = row.pinnedNotes - 1;
  return more > 0
    ? `${row.pinnedNote} ${t('notes.listIconMore', { count: more })}`
    : row.pinnedNote;
}
