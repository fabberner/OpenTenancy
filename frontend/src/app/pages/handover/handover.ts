import { FormControl } from '@angular/forms';

import { HandoverKey, HandoverProblemResponse, HandoverRequest, HandoverResponse } from '../../api';
import { GERMANY } from '../../core/forms/address-form';
import { houseNumber, validationMessage } from '../../core/forms/validation-messages';

export type KeyType = HandoverKey['type'];
export type Condition = HandoverResponse['rooms'][number]['items'][number]['condition'];

export const KEY_TYPES: readonly KeyType[] = [
  'HOUSE_DOOR',
  'APARTMENT',
  'MAILBOX',
  'CELLAR',
  'GARAGE',
  'OTHER',
];

export const CONDITIONS: readonly Condition[] = ['OK', 'DEFECT', 'NOT_CHECKED'];

/** Items every new room starts with (backend: HandoverDefaults.ITEMS). */
export const DEFAULT_ITEMS = ['Wände', 'Boden', 'Decke', 'Fenster', 'Türen', 'Einbauten'];

/** Editable copy of a protocol: the forwarding address always present while editing. */
export type EditableProtocol = HandoverResponse & {
  forwardingAddress: NonNullable<HandoverResponse['forwardingAddress']>;
};

const EMPTY_ADDRESS = {
  street: '',
  houseNumber: '',
  addressSupplement: '',
  zipCode: '',
  city: '',
  countryCode: 'DE',
};

export function editable(protocol: HandoverResponse): EditableProtocol {
  const copy = structuredClone(protocol) as EditableProtocol;
  copy.forwardingAddress = { ...EMPTY_ADDRESS, ...protocol.forwardingAddress };
  return copy;
}

type ForwardingAddress = EditableProtocol['forwardingAddress'];

/**
 * Format errors of the forwarding address as translation keys (same rules as the address form): the house number
 * starts with a digit, German postal codes have five digits.
 */
export function forwardingAddressErrors(a: ForwardingAddress): {
  houseNumber?: string;
  zipCode?: string;
} {
  const houseNumberError = validationMessage(houseNumber(new FormControl(a.houseNumber)));
  const zip = a.zipCode.trim();
  const zipInvalid = (a.countryCode || GERMANY) === GERMANY && zip !== '' && !/^\d{5}$/.test(zip);
  return {
    ...(houseNumberError ? { houseNumber: houseNumberError.key } : {}),
    ...(zipInvalid ? { zipCode: 'validation.zipCode' } : {}),
  };
}

/** The request to save the draft; an incomplete or invalid forwarding address is left out. */
export function request(p: EditableProtocol): HandoverRequest {
  const a = p.forwardingAddress;
  const hasAddress =
    !!(a.street.trim() && a.houseNumber.trim() && a.zipCode.trim() && a.city.trim()) &&
    Object.keys(forwardingAddressErrors(a)).length === 0;
  return {
    date: p.date,
    ...(p.remarks?.trim() ? { remarks: p.remarks.trim() } : {}),
    ...(p.kind === 'MOVE_OUT' && hasAddress ? { forwardingAddress: a } : {}),
    participants: p.participants.map((x) => ({
      ...(x.contactId ? { contactId: x.contactId } : {}),
      name: x.name,
      role: x.role,
      ...(x.signature ? { signature: x.signature } : {}),
      ...(x.signedAt ? { signedAt: x.signedAt } : {}),
    })),
    rooms: p.rooms.map((r) => ({
      name: r.name,
      items: r.items.map((i) => ({
        name: i.name,
        condition: i.condition,
        ...(i.note?.trim() ? { note: i.note.trim() } : {}),
        photoIds: i.photoIds,
      })),
    })),
    meters: p.meters.map((m) => ({
      meterId: m.meterId,
      ...(m.value !== undefined && m.value !== null && `${m.value}` !== ''
        ? { value: m.value }
        : {}),
      ...(m.notReadableNote?.trim() ? { notReadableNote: m.notReadableNote.trim() } : {}),
    })),
    keys: p.keys.map((k) => ({
      type: k.type,
      count: k.count,
      ...(k.note ? { note: k.note } : {}),
    })),
    version: p.version,
  };
}

/** Translation key and parameters of a problem that prevents completion. */
export function problemText(
  problem: HandoverProblemResponse,
  protocol: HandoverResponse,
): { key: string; params: Record<string, string> } {
  const meter = protocol.meters.find((m) => m.meterId === problem.meterId);
  const params = { meter: meter?.officialId ?? '', participant: problem.participant ?? '' };
  switch (problem.code) {
    case 'MeterMissing':
      return { key: 'handover.problems.meterMissing', params };
    case 'NotSigned':
      return { key: 'handover.problems.notSigned', params };
    default:
      return { key: 'handover.problems.meterConflict', params };
  }
}
