/** The pages of a navigation entry that combines several (decision 541); each keeps its own address. */
export interface AreaTab {
  /** Route path, also the translation key suffix of the tab label: nav.<path>. */
  readonly path: string;
  readonly icon: string;
}

/** Areas of several pages, shown as tabs at the top of each of their list pages (decision 541). */
export const AREAS = {
  leases: [
    { path: 'leases', icon: 'contract' },
    // Requirement 180.
    { path: 'listings', icon: 'real_estate_agent' },
  ],
  concerns: [
    { path: 'tickets', icon: 'build' },
    { path: 'requests', icon: 'inbox' },
  ],
  tasks: [
    { path: 'tasks', icon: 'task_alt' },
    { path: 'processes', icon: 'account_tree' },
  ],
  maintenance: [
    // Requirement 175.
    { path: 'inspections', icon: 'fact_check' },
    // Requirement 174.
    { path: 'service-contracts', icon: 'handshake' },
  ],
  communication: [
    { path: 'inbox', icon: 'alternate_email' },
    { path: 'correspondence', icon: 'mail' },
    { path: 'dispatches', icon: 'outbox' },
  ],
} as const satisfies Record<string, readonly AreaTab[]>;

export type AreaKey = keyof typeof AREAS;

export interface NavigationItem {
  /** Translation key suffix of the label (nav.<key>) and test id (nav-<key>). */
  readonly key: string;
  /** Route path the entry opens. */
  readonly path: string;
  readonly icon: string;
  /** Further paths that belong to the entry and mark it active. */
  readonly also?: readonly string[];
}

export interface NavigationGroup {
  /** Translation key suffix of the heading: nav.groups.<key>. */
  readonly key: string;
  readonly items: readonly NavigationItem[];
}

function area(key: AreaKey, icon: string): NavigationItem {
  const [first, ...rest] = AREAS[key];
  return { key, path: first.path, icon, also: rest.map((tab) => tab.path) };
}

/** Main navigation in groups (decision 541): stock, operations, communication and documents, finance. */
export const NAVIGATION_GROUPS: readonly NavigationGroup[] = [
  {
    key: 'stock',
    items: [
      { key: 'properties', path: 'properties', icon: 'apartment' },
      { key: 'contacts', path: 'contacts', icon: 'contacts' },
      area('leases', 'contract'),
    ],
  },
  {
    key: 'operations',
    items: [
      area('concerns', 'build'),
      area('tasks', 'task_alt'),
      // Requirement 177.
      { key: 'calendar', path: 'calendar', icon: 'calendar_month' },
      area('maintenance', 'engineering'),
    ],
  },
  {
    key: 'communication',
    items: [
      area('communication', 'forum'),
      // Requirement 164: the Paperless inbox is a tab of "Documents".
      { key: 'documents', path: 'documents', icon: 'folder', also: ['document-inbox'] },
    ],
  },
  {
    key: 'finance',
    items: [
      { key: 'accounting', path: 'accounting', icon: 'account_balance' },
      { key: 'reports', path: 'reports', icon: 'monitoring' },
    ],
  },
];

/** All entries of the main navigation. */
export const NAVIGATION: readonly NavigationItem[] = NAVIGATION_GROUPS.flatMap((g) => g.items);

/** Entries below the domain areas, each with its own route. */
export const SECONDARY_NAVIGATION: readonly NavigationItem[] = [
  { key: 'settings', path: 'settings', icon: 'settings' },
  // User documentation (requirement 033), always the last entry.
  { key: 'help', path: 'help', icon: 'help' },
];

/** Whether the address belongs to the entry: its path, a further path or a page below them. */
export function belongsTo(item: NavigationItem, url: string): boolean {
  const path = url.split(/[?#]/)[0];
  return [item.path, ...(item.also ?? [])].some(
    (p) => path === '/' + p || path.startsWith('/' + p + '/'),
  );
}

/** Portal navigation for tenants and owners (requirement 027); labels: portal.nav.<key>. */
export interface PortalNavigationItem {
  readonly key: string;
  readonly link: string;
  readonly icon: string;
}

export const PORTAL_NAVIGATION: readonly PortalNavigationItem[] = [
  { key: 'home', link: '/portal', icon: 'home' },
  { key: 'documents', link: '/portal/documents', icon: 'description' },
  { key: 'confirmations', link: '/portal/confirmations', icon: 'how_to_reg' },
  { key: 'tickets', link: '/portal/tickets', icon: 'build' },
  { key: 'requests', link: '/portal/requests', icon: 'forum' },
  { key: 'appointments', link: '/portal/appointments', icon: 'event' },
  { key: 'notices', link: '/portal/notices', icon: 'campaign' },
  { key: 'meterReadings', link: '/portal/meter-readings', icon: 'speed' },
  { key: 'consumption', link: '/portal/consumption', icon: 'monitoring' },
  { key: 'ownership', link: '/portal/ownership', icon: 'apartment' },
  { key: 'profile', link: '/portal/profile', icon: 'person' },
  { key: 'help', link: '/portal/help', icon: 'help' },
];
