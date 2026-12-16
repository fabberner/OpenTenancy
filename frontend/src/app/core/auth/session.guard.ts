import { inject } from '@angular/core';
import { CanActivateChildFn, Router } from '@angular/router';

import { SessionService } from './session.service';

/** Pages that work for every login, also without organization or portal account. */
const OPEN = new Set(['/invitation', '/portal/join']);

/**
 * Keeps portal users in the portal and staff out of it (ADR-019): the backend rejects the other API anyway; the
 * guard only leads each to their start page.
 */
export const sessionGuard: CanActivateChildFn = async (_route, state) => {
  const router = inject(Router);
  const kind = await inject(SessionService).load();
  const path = state.url.split('?')[0];
  if (OPEN.has(path)) {
    return true;
  }
  const inPortal = path === '/portal' || path.startsWith('/portal/');
  if (kind === 'portal' && !inPortal) {
    return router.parseUrl('/portal');
  }
  if (kind !== 'portal' && inPortal) {
    return router.parseUrl('/');
  }
  return true;
};
