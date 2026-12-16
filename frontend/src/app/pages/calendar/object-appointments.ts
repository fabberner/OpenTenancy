import { Api } from '../../api/api';
import {
  ListUpcomingAppointments$Params,
  listUpcomingAppointments,
} from '../../api/fn/appointments/list-upcoming-appointments';
import { getProperty } from '../../api/fn/properties/get-property';
import type { PartyResponse } from '../../api/models/party-response';
import type { ConfirmDialogData } from '../../core/dialog/confirm-dialog';
import { formatAddress } from '../../core/forms/address-form';
import type { ContactOption } from '../../core/contacts/contact-search';
import { today } from '../tasks/tasks';

/** The object whose upcoming appointments are asked for: exactly one of the parameters. */
export type AppointmentObject = ListUpcomingAppointments$Params;

/**
 * The sentence the delete confirmation of an object adds when it has upcoming appointments (requirement 216, decision
 * 614): "2 upcoming appointments are cancelled; invited contacts are told." Empty when there are none or the question
 * fails – the deletion cancels them anyway.
 */
export async function appointmentsCancelledNote(
  api: Api,
  object: AppointmentObject,
): Promise<Pick<ConfirmDialogData, 'extraKey' | 'extraParams'>> {
  try {
    const upcoming = await api.invoke(listUpcomingAppointments, object);
    return upcoming.length > 0
      ? { extraKey: 'appointments.deleteCancels', extraParams: { count: upcoming.length } }
      : {};
  } catch {
    return {};
  }
}

/**
 * The tenants of a lease who are not gone (requirement 216, decision 615): prefilled as contacts of an appointment
 * planned from the lease or its handover protocol; the user can remove them before saving.
 */
export function currentTenants(
  parties: readonly PartyResponse[],
  day: string = today(),
): ContactOption[] {
  return parties
    .filter((p) => p.role === 'TENANT' && (!p.validTo || p.validTo >= day))
    .map((p) => ({ id: p.contactId, displayName: p.contactName }));
}

/**
 * The place of an appointment planned from an object (requirement 177, decision 482): the address of the property,
 * followed by the names of the parts concerned, e.g. "Lindenstraße 12, 10969 Berlin, WE 03". Without the address
 * (it cannot be loaded) only the parts.
 */
export async function placeOf(
  api: Api,
  propertyId: number,
  ...parts: readonly (string | undefined)[]
): Promise<string> {
  let address = '';
  try {
    address = formatAddress((await api.invoke(getProperty, { id: propertyId })).address);
  } catch {
    // The place stays editable in the dialog.
  }
  return [address, ...parts].filter((part) => !!part?.trim()).join(', ');
}
