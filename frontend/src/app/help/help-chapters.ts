/**
 * Chapters of the user documentation (requirement 033, ADR-022). The texts are Markdown files in
 * `public/help-content/<language>/<id>.md`, the screenshots in `public/help-content/images/<language>/`;
 * chapter titles are the Transloco keys `help.chapter.<id>`, group titles `help.group.<group>`.
 * `help-content.spec.ts` checks that both languages exist, match and have no broken links or images.
 */

/** Who reads a chapter: staff in the help area, tenants and owners in the portal help (decision 117). */
export type HelpArea = 'staff' | 'portal';

/** Groups of the staff help, in the order of the main menu. */
export const HELP_GROUPS = [
  'start',
  'masterData',
  'leases',
  'payments',
  'utilityCosts',
  'operations',
  'management',
  'weg',
  'portals',
  'reference',
] as const;
export type HelpGroup = (typeof HELP_GROUPS)[number];

export interface HelpChapter {
  readonly id: string;
  readonly group: HelpGroup;
  readonly icon: string;
  readonly area: HelpArea;
  /** Portal chapters: only readers with this audience see them (decision 117). */
  readonly audience?: HelpAudience;
}

/**
 * Who reads the portal help (decision 117): tenants, owners, owners in a WEG community and members of an advisory
 * board. Portal chapters and sections marked with `<!-- audience: … -->` are shown to these readers only.
 */
export type HelpAudience = 'tenant' | 'owner' | 'weg-owner' | 'board';

export const HELP_CHAPTERS: readonly HelpChapter[] = [
  { id: 'getting-started', group: 'start', icon: 'rocket_launch', area: 'staff' },
  { id: 'setup', group: 'start', icon: 'checklist', area: 'staff' },
  { id: 'whats-new', group: 'start', icon: 'campaign', area: 'staff' },
  { id: 'phone-and-tablet', group: 'start', icon: 'mobile', area: 'staff' },
  { id: 'search', group: 'start', icon: 'search', area: 'staff' },
  { id: 'notifications', group: 'start', icon: 'notifications', area: 'staff' },
  { id: 'properties', group: 'masterData', icon: 'apartment', area: 'staff' },
  { id: 'jurisdictions', group: 'masterData', icon: 'gavel', area: 'staff' },
  { id: 'units', group: 'masterData', icon: 'door_front', area: 'staff' },
  { id: 'ownership', group: 'masterData', icon: 'key', area: 'staff' },
  { id: 'contacts', group: 'masterData', icon: 'contacts', area: 'staff' },
  { id: 'documents', group: 'masterData', icon: 'folder', area: 'staff' },
  { id: 'organization-settings', group: 'masterData', icon: 'settings', area: 'staff' },
  { id: 'importing-data', group: 'masterData', icon: 'upload_file', area: 'staff' },
  { id: 'leases', group: 'leases', icon: 'contract', area: 'staff' },
  { id: 'charges', group: 'leases', icon: 'receipt_long', area: 'staff' },
  { id: 'rent-adjustments', group: 'leases', icon: 'trending_up', area: 'staff' },
  { id: 'handover-protocols', group: 'leases', icon: 'assignment', area: 'staff' },
  // Requirement 185.
  { id: 'confirmations', group: 'leases', icon: 'how_to_reg', area: 'staff' },
  { id: 'payments', group: 'payments', icon: 'account_balance', area: 'staff' },
  { id: 'dunning', group: 'payments', icon: 'notification_important', area: 'staff' },
  { id: 'direct-debit', group: 'payments', icon: 'event_repeat', area: 'staff' },
  { id: 'utility-statements', group: 'utilityCosts', icon: 'request_quote', area: 'staff' },
  { id: 'cost-types', group: 'utilityCosts', icon: 'category', area: 'staff' },
  { id: 'bills', group: 'utilityCosts', icon: 'receipt', area: 'staff' },
  { id: 'meters', group: 'utilityCosts', icon: 'speed', area: 'staff' },
  { id: 'heating-costs', group: 'utilityCosts', icon: 'heat', area: 'staff' },
  // Requirement 183.
  { id: 'consumption-information', group: 'utilityCosts', icon: 'monitoring', area: 'staff' },
  { id: 'external-cost-shares', group: 'utilityCosts', icon: 'input', area: 'staff' },
  { id: 'dashboard', group: 'operations', icon: 'dashboard', area: 'staff' },
  { id: 'reports', group: 'operations', icon: 'monitoring', area: 'staff' },
  { id: 'tasks', group: 'operations', icon: 'task_alt', area: 'staff' },
  // Requirement 177.
  { id: 'calendar', group: 'operations', icon: 'calendar_month', area: 'staff' },
  // Requirement 180.
  { id: 'reletting', group: 'operations', icon: 'real_estate_agent', area: 'staff' },
  { id: 'processes', group: 'operations', icon: 'account_tree', area: 'staff' },
  { id: 'tickets', group: 'operations', icon: 'build', area: 'staff' },
  // Requirement 174.
  { id: 'service-contracts', group: 'operations', icon: 'handshake', area: 'staff' },
  // Requirement 175.
  { id: 'inspection-plan', group: 'operations', icon: 'fact_check', area: 'staff' },
  // Requirement 179.
  { id: 'site-inspection', group: 'operations', icon: 'checklist', area: 'staff' },
  // Requirement 176.
  { id: 'keys', group: 'operations', icon: 'key', area: 'staff' },
  { id: 'requests', group: 'operations', icon: 'inbox', area: 'staff' },
  { id: 'email', group: 'operations', icon: 'alternate_email', area: 'staff' },
  // Requirement 163: the optional Paperless-ngx connection.
  { id: 'paperless', group: 'operations', icon: 'document_scanner', area: 'staff' },
  { id: 'letters', group: 'operations', icon: 'mail', area: 'staff' },
  // Requirement 178.
  { id: 'circulars', group: 'operations', icon: 'campaign', area: 'staff' },
  { id: 'communication', group: 'operations', icon: 'forum', area: 'staff' },
  { id: 'templates', group: 'operations', icon: 'description', area: 'staff' },
  { id: 'users-and-roles', group: 'management', icon: 'group', area: 'staff' },
  { id: 'owner-statements', group: 'management', icon: 'account_balance_wallet', area: 'staff' },
  { id: 'loans', group: 'management', icon: 'savings', area: 'staff' },
  { id: 'tax-overview', group: 'management', icon: 'request_quote', area: 'staff' },
  { id: 'datev-export', group: 'management', icon: 'upload_file', area: 'staff' },
  { id: 'audit-log', group: 'management', icon: 'history', area: 'staff' },
  { id: 'installation-and-operation', group: 'management', icon: 'cloud_upload', area: 'staff' },
  { id: 'desktop-local', group: 'management', icon: 'computer', area: 'staff' },
  { id: 'bulk-runs', group: 'management', icon: 'playlist_play', area: 'staff' },
  { id: 'weg-community', group: 'weg', icon: 'domain', area: 'staff' },
  { id: 'weg-house-money', group: 'weg', icon: 'savings', area: 'staff' },
  { id: 'weg-annual-statement', group: 'weg', icon: 'summarize', area: 'staff' },
  { id: 'weg-meetings', group: 'weg', icon: 'groups', area: 'staff' },
  { id: 'portals-staff', group: 'portals', icon: 'login', area: 'staff' },
  { id: 'glossary', group: 'reference', icon: 'translate', area: 'staff' },
  { id: 'portal-tenant', group: 'portals', icon: 'home', area: 'portal', audience: 'tenant' },
  // Requirement 136: the utility statement explained for tenants.
  {
    id: 'portal-utility-statement',
    group: 'portals',
    icon: 'request_quote',
    area: 'portal',
    audience: 'tenant',
  },
  { id: 'portal-owner', group: 'portals', icon: 'apartment', area: 'portal', audience: 'owner' },
  { id: 'portal-phone-and-tablet', group: 'portals', icon: 'mobile', area: 'portal' },
  { id: 'portal-search', group: 'portals', icon: 'search', area: 'portal' },
];

/** The chapter shown when the help area is opened without a chapter. */
export const HELP_START_CHAPTER = 'getting-started';

/** A chapter of the area the reader may see; {@code audiences} null shows all (staff help, checks). */
export function helpChapter(
  id: string,
  area: HelpArea,
  audiences: readonly string[] | null = null,
): HelpChapter | undefined {
  return helpChapters(area, audiences).find((chapter) => chapter.id === id);
}

export function helpChapters(
  area: HelpArea,
  audiences: readonly string[] | null = null,
): HelpChapter[] {
  return HELP_CHAPTERS.filter(
    (chapter) =>
      chapter.area === area &&
      (!chapter.audience || audiences === null || audiences.includes(chapter.audience)),
  );
}

/** Route of the help area: staff help or portal help. */
export function helpBasePath(area: HelpArea): string {
  return area === 'portal' ? '/portal/help' : '/help';
}

/** Folder of the help files below the application root. */
export const HELP_CONTENT_PATH = 'help-content';
