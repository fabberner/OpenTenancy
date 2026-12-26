import { Injector } from '@angular/core';
import { MatDialog } from '@angular/material/dialog';

import { confirm } from '../../core/dialog/confirm-dialog';
import { hasUnsent } from './offline-store';
import { SITE_INSPECTION_STORE } from './site-inspections';

/**
 * Before logging out: the next user of the device must not find the walk-throughs with their photos, so they are
 * removed (sent ones are loaded again from the server). Asks first if something was not sent yet; false if the user
 * stays.
 */
export async function leaveDevice(dialog: MatDialog, injector: Injector): Promise<boolean> {
  const store = injector.get(SITE_INSPECTION_STORE);
  if (!store.available) {
    return true;
  }
  const kept = await store.all().catch(() => []);
  const unsent = kept.filter(hasUnsent).length;
  if (
    unsent > 0 &&
    !(await confirm(dialog, {
      titleKey: 'shell.logoutUnsentTitle',
      messageKey: 'shell.logoutUnsent',
      messageParams: { count: unsent },
      confirmKey: 'shell.logout',
    }))
  ) {
    return false;
  }
  for (const inspection of kept) {
    await store.delete(inspection.id).catch(() => undefined);
  }
  return true;
}
