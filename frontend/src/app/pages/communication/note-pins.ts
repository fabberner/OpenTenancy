import { Api, pinNote, unpinNote } from '../../api';

/** The object of a page whose notes are pinned: exactly one id. */
export interface PinScope {
  readonly propertyId?: number;
  readonly unitId?: number;
  readonly contactId?: number;
  readonly leaseId?: number;
}

/** Pins or unpins a note at the object of a page (requirement 125). */
export async function setPinned(
  api: Api,
  id: number,
  scope: PinScope,
  pinned: boolean,
): Promise<void> {
  await api.invoke(pinned ? pinNote : unpinNote, { id, ...scope });
}
