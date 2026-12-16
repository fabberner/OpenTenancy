import { BUILT_IN_PICTURE_TYPES } from '../../core/contacts/selection-lists.service';

/**
 * The label of a picture type (requirement 049): built-in types are translated, own types of the organization are
 * shown as entered.
 */
export function pictureTypeLabel(type: string, translate: (key: string) => string): string {
  return (BUILT_IN_PICTURE_TYPES as readonly string[]).includes(type)
    ? translate('pictures.types.' + type)
    : type;
}

/** Image formats that can be stored as pictures; HEIC photos are converted by iOS when only these are accepted. */
export const PICTURE_ACCEPT = 'image/jpeg,image/png,image/webp,.jpg,.jpeg,.png,.webp';

/** At most this many files per upload. */
export const MAX_PICTURES_PER_UPLOAD = 50;

/** A type of the gallery with its pictures (requirement 049, grouping). */
export interface PictureGroup<T> {
  readonly type: string;
  readonly pictures: readonly T[];
}

/**
 * The pictures grouped by type, the types in the order of the selection list "Picture types"; types no longer in the
 * list (older pictures) follow by name. Within a group the pictures keep their order (newest first).
 */
export function groupByType<T extends { readonly pictureType: string }>(
  pictures: readonly T[],
  listOrder: readonly string[],
): PictureGroup<T>[] {
  const groups = new Map<string, T[]>();
  for (const p of pictures) {
    const group = groups.get(p.pictureType);
    if (group) {
      group.push(p);
    } else {
      groups.set(p.pictureType, [p]);
    }
  }
  const rank = (type: string) => {
    const index = listOrder.indexOf(type);
    return index === -1 ? listOrder.length : index;
  };
  return [...groups.entries()]
    .sort(([a], [b]) => rank(a) - rank(b) || a.localeCompare(b))
    .map(([type, list]) => ({ type, pictures: list }));
}

/** How the gallery shows its pictures: one grid, or one section per type. */
export type PictureView = 'GRID' | 'BY_TYPE' | 'BY_GROUP';

const VIEW_KEY = 'ot.pictures.view';

/** The view chosen last in this browser (a convenience; without storage the grid is shown). */
export function storedPictureView(): PictureView {
  try {
    const stored = globalThis.localStorage?.getItem(VIEW_KEY);
    return stored === 'BY_TYPE' || stored === 'BY_GROUP' ? stored : 'GRID';
  } catch {
    return 'GRID';
  }
}

export function storePictureView(view: PictureView): void {
  try {
    globalThis.localStorage?.setItem(VIEW_KEY, view);
  } catch {
    // Storage blocked: the view is simply not remembered.
  }
}
