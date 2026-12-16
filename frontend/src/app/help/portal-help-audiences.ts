import { inject } from '@angular/core';
import { ResolveFn } from '@angular/router';

import { Api } from '../api/api';
import { getPortalMe } from '../api/fn/portal/get-portal-me';
import { listPortalCommunities } from '../api/fn/portal/list-portal-communities';
import { HelpAudience } from './help-chapters';

/**
 * The audiences of the portal reader (decision 117): tenant and owner from the portal account, WEG owner and
 * advisory board from the owner's communities. The portal help shows only their chapters and sections.
 */
export const portalHelpAudiences: ResolveFn<HelpAudience[]> = async () => {
  const api = inject(Api);
  const me = await api.invoke(getPortalMe);
  const audiences: HelpAudience[] = [];
  if (me.tenant) {
    audiences.push('tenant');
  }
  if (me.owner) {
    audiences.push('owner');
    const communities = await api.invoke(listPortalCommunities, {});
    if (communities.length > 0) {
      audiences.push('weg-owner');
    }
    if (communities.some((community) => community.boardMember)) {
      audiences.push('board');
    }
  }
  return audiences;
};
