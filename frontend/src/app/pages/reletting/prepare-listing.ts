import { MatDialog } from '@angular/material/dialog';
import { Router } from '@angular/router';
import { firstValueFrom } from 'rxjs';

import { Api, getListingDefaults } from '../../api';
import { problemOf } from '../../core/forms/problem';
import { ListingDialog, ListingDialogData } from './listing-dialog';
import { dialogSize } from '../../core/dialog/dialog-size';

/**
 * "Prepare listing" on a unit (decision 500): the proposal from the unit and its last lease; a unit with a running
 * lease without end gets a message instead. Opens the listing after saving.
 */
export async function prepareListing(
  api: Api,
  dialog: MatDialog,
  router: Router,
  unit: { id: number; propertyId: number },
  notAvailable: () => void,
): Promise<void> {
  let data;
  try {
    data = await api.invoke(getListingDefaults, { unitId: unit.id });
  } catch (error) {
    if (problemOf(error)?.code === 'UNIT_NOT_AVAILABLE') {
      notAvailable();
      return;
    }
    throw error;
  }
  const id = await firstValueFrom(
    dialog
      .open<ListingDialog, ListingDialogData, number>(ListingDialog, {
        data: { unitId: unit.id, propertyId: unit.propertyId, data },
        ...dialogSize('l'),
      })
      .afterClosed(),
  );
  if (id) {
    await router.navigate(['/listings', id]);
  }
}
