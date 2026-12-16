import type { PortalSearchHitResponse } from '../../api/models/portal-search-hit-response';
import type { SearchHitResponse } from '../../api/models/search-hit-response';

export type SearchKind = SearchHitResponse['kind'];
export type PortalSearchKind = PortalSearchHitResponse['kind'];

/** The groups in the order the panel shows them (requirement 141). */
export const SEARCH_KINDS: readonly SearchKind[] = [
  'PROPERTY',
  'UNIT',
  'CONTACT',
  'LEASE',
  'TICKET',
  'REQUEST',
  'DOCUMENT',
];

export const SEARCH_ICONS: Readonly<Record<SearchKind, string>> = {
  PROPERTY: 'apartment',
  UNIT: 'door_front',
  CONTACT: 'person',
  LEASE: 'description',
  TICKET: 'build',
  REQUEST: 'inbox',
  DOCUMENT: 'draft',
};

const PAGES: Readonly<Record<SearchKind, string>> = {
  PROPERTY: '/properties',
  UNIT: '/units',
  CONTACT: '/contacts',
  LEASE: '/leases',
  TICKET: '/tickets',
  REQUEST: '/requests',
  DOCUMENT: '/documents',
};

/** The page of a record of the staff app; a document opens the page of the record that holds it. */
export function searchLink(
  hit: Pick<SearchHitResponse, 'kind' | 'id' | 'ownerKind' | 'ownerId'>,
): string {
  if (hit.kind === 'DOCUMENT') {
    return hit.ownerKind && hit.ownerId ? `${PAGES[hit.ownerKind]}/${hit.ownerId}` : '/documents';
  }
  return `${PAGES[hit.kind]}/${hit.id}`;
}

/** The page of a hit of the portal search; documents are listed on the documents page. */
export function portalSearchLink(hit: Pick<PortalSearchHitResponse, 'kind' | 'id'>): string {
  switch (hit.kind) {
    case 'DOCUMENT':
      return '/portal/documents';
    case 'REQUEST':
      return `/portal/requests/${hit.id}`;
    case 'TICKET':
      return `/portal/tickets/${hit.id}`;
  }
}

const RECORD_PAGE = /^\/(properties|units|contacts|leases|tickets|requests)\/(\d+)(?:[/?#].*)?$/;
const KIND_OF_PAGE: Readonly<Record<string, SearchKind>> = {
  properties: 'PROPERTY',
  units: 'UNIT',
  contacts: 'CONTACT',
  leases: 'LEASE',
  tickets: 'TICKET',
  requests: 'REQUEST',
};

/** The record a URL of the staff app shows, or null for lists and other pages. */
export function recordOfUrl(url: string): { kind: SearchKind; id: number } | null {
  const match = RECORD_PAGE.exec(url);
  return match ? { kind: KIND_OF_PAGE[match[1]], id: Number(match[2]) } : null;
}
