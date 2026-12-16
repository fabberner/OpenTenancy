/**
 * The steps of the interactive tour (requirement 052, decision 149). Pure data, so the step lists per audience,
 * layout and permission are unit-tested; `TourService` shows them with driver.js.
 */

/** Who takes the tour. */
export type TourAudience = 'staff' | 'portal';

/** The display when the tour starts: phone < 600 px, tablet 600–1,239 px, desktop ≥ 1,240 px. */
export type TourLayout = 'phone' | 'tablet' | 'desktop';

/** Narrow screens, as in the shell (the navigation lies over the page). */
export { PHONE_QUERY } from '../layout/breakpoints';
/**
 * From here on popovers are placed beside their element. Only the placement of the tour uses this width; pages use the
 * breakpoints of `core/layout/breakpoints.ts` (requirement 190).
 */
export const DESKTOP_QUERY = '(min-width: 1240px)';

export type TourSide = 'top' | 'right' | 'bottom' | 'left' | 'over';

export interface TourStep {
  /** Stable ID, also the translation key `tour.steps.<id>.title|text`. */
  readonly id: string;
  /** CSS selector of the highlighted element; none for a centred step (welcome, done). */
  readonly element?: string;
  /** Route the step needs; the tour navigates there before showing the step. */
  readonly route?: string;
  /** Placement of the popover; on phones always a bottom sheet. */
  readonly side?: TourSide;
  /** The element is in the navigation drawer, which is opened first (phone). */
  readonly inDrawer?: boolean;
  /** CSS class of the popover, e.g. the bottom sheet on phones. */
  readonly popoverClass: string;
  /** Translation key below `tour.` of the title and text: `steps.<id>` or `pages.<tour>.<id>`. */
  readonly textKey: string;
  /** Page tours: the tab (`?tab=`) the step opens first. */
  readonly tab?: string;
  /** The start tour: the chapter (main page) of the step, translated `tour.chapters.<chapter>` (requirement 140). */
  readonly chapter?: string;
  /** The start tour: the page tour whose page the step needs; the tour opens it (a detail page with a record). */
  readonly entry?: PageTourName;
}

/** What the steps depend on besides audience and layout. */
export interface TourContext {
  /** Administrators also see the settings step. */
  readonly isAdmin: boolean;
  /** Portal: tenants see "report damage", owners "my properties". */
  readonly tenant: boolean;
  readonly owner: boolean;
}

interface StepDefinition {
  readonly id: string;
  readonly element?: string;
  readonly route?: string;
  readonly inNavigation?: boolean;
  /** Placement on desktops (on tablets below or above the element, on phones a bottom sheet). */
  readonly desktopSide?: TourSide;
  readonly when?: (context: TourContext) => boolean;
  readonly tab?: string;
}

/**
 * The start tour of staff (requirement 140, decision 370): one walk through the main pages in the order of the
 * navigation. A chapter has its own steps or takes the steps of a page tour (requirement 127).
 */
interface Chapter {
  readonly name: string;
  readonly steps?: readonly StepDefinition[];
  readonly page?: PageTourName;
  readonly when?: (context: TourContext) => boolean;
}

const STAFF_CHAPTERS: readonly Chapter[] = [
  {
    name: 'start',
    steps: [
      { id: 'welcome' },
      {
        id: 'navigation',
        element: '[data-tour="navigation"]',
        inNavigation: true,
        desktopSide: 'right',
      },
      // Requirement 141: the global search in the header.
      { id: 'search', element: '[data-tour="search"]', desktopSide: 'bottom' },
    ],
  },
  {
    name: 'dashboard',
    steps: [
      { id: 'dashboard', element: '[data-tour="dashboard"]', route: '/', desktopSide: 'bottom' },
    ],
  },
  {
    name: 'properties',
    steps: [
      { id: 'lists', element: 'ot-list-toolbar', route: '/properties', desktopSide: 'bottom' },
      {
        id: 'detail',
        element: '[data-testid="property-grid"] a, [data-testid="property-table"] tr.mat-mdc-row',
        route: '/properties',
        desktopSide: 'bottom',
      },
    ],
  },
  { name: 'property', page: 'property' },
  {
    name: 'contacts',
    steps: [
      { id: 'contacts', element: 'ot-list-toolbar', route: '/contacts', desktopSide: 'bottom' },
    ],
  },
  { name: 'lease', page: 'lease' },
  { name: 'accounting', page: 'accounting' },
  { name: 'statement', page: 'statement' },
  { name: 'tickets', page: 'tickets' },
  { name: 'letters', page: 'letters' },
  {
    name: 'tasks',
    steps: [
      {
        id: 'tasks',
        element: '[data-testid="nav-tasks"]',
        inNavigation: true,
        desktopSide: 'right',
      },
    ],
  },
  {
    name: 'help',
    steps: [
      { id: 'help', element: 'main ot-help-link', route: '/properties', desktopSide: 'bottom' },
      { id: 'userMenu', element: '[data-testid="user-menu"]', desktopSide: 'bottom' },
    ],
  },
  {
    name: 'settings',
    when: (c) => c.isAdmin,
    steps: [
      {
        id: 'settings',
        element: '[data-testid="nav-settings"]',
        inNavigation: true,
        desktopSide: 'right',
      },
    ],
    page: 'settings',
  },
  { name: 'done', steps: [{ id: 'done' }] },
];

const PORTAL: readonly StepDefinition[] = [
  { id: 'portalWelcome' },
  {
    id: 'portalHome',
    element: '[data-testid="portal-nav-home"]',
    route: '/portal',
    inNavigation: true,
    desktopSide: 'right',
  },
  {
    id: 'portalDocuments',
    element: '[data-testid="portal-nav-documents"]',
    inNavigation: true,
    desktopSide: 'right',
  },
  {
    id: 'portalTickets',
    element: '[data-testid="portal-nav-tickets"]',
    inNavigation: true,
    desktopSide: 'right',
    when: (c) => c.tenant,
  },
  {
    id: 'portalOwnership',
    element: '[data-testid="portal-nav-ownership"]',
    inNavigation: true,
    desktopSide: 'right',
    when: (c) => c.owner,
  },
  {
    id: 'portalProfile',
    element: '[data-testid="portal-nav-profile"]',
    inNavigation: true,
    desktopSide: 'right',
  },
  { id: 'portalUserMenu', element: '[data-testid="user-menu"]', desktopSide: 'bottom' },
  { id: 'portalDone' },
];

/** The layout for a viewport width. */
export function layoutFor(width: number): TourLayout {
  if (width < 600) {
    return 'phone';
  }
  return width < 1240 ? 'tablet' : 'desktop';
}

/**
 * The steps for the audience, layout and context: placement per layout – beside the element on desktops, below or
 * above on tablets, as a bottom sheet on phones, where navigation steps first open the drawer.
 */
export function tourSteps(
  audience: TourAudience,
  layout: TourLayout,
  context: TourContext,
): readonly TourStep[] {
  if (audience === 'staff') {
    return STAFF_CHAPTERS.filter((c) => !c.when || c.when(context)).flatMap((chapter) => [
      ...(chapter.steps ?? [])
        .filter((d) => !d.when || d.when(context))
        .map((d) => ({ ...step(d, layout), chapter: chapter.name })),
      ...(chapter.page
        ? pageTourSteps(chapter.page, layout).map((s) => ({
            ...s,
            chapter: chapter.name,
            entry: chapter.page,
          }))
        : []),
    ]);
  }
  return PORTAL.filter((d) => !d.when || d.when(context)).map((d) => step(d, layout));
}

function step(d: StepDefinition, layout: TourLayout): TourStep {
  return {
    id: d.id,
    ...(d.element ? { element: d.element } : {}),
    ...(d.route ? { route: d.route } : {}),
    ...(d.element ? { side: side(d, layout) } : {}),
    ...(d.inNavigation && layout === 'phone' ? { inDrawer: true } : {}),
    popoverClass: `ot-tour ot-tour-${layout}`,
    textKey: `steps.${d.id}`,
  };
}

function side(definition: StepDefinition, layout: TourLayout): TourSide {
  if (layout === 'phone') {
    return 'top';
  }
  if (layout === 'tablet') {
    return definition.desktopSide === 'right' ? 'bottom' : (definition.desktopSide ?? 'bottom');
  }
  return definition.desktopSide ?? 'bottom';
}

/** The page tours (requirement 127, decision 359): a few steps on one main page, started from its help menu. */
export const PAGE_TOURS = [
  'property',
  'lease',
  'accounting',
  'statement',
  'tickets',
  'letters',
  'settings',
] as const;
export type PageTourName = (typeof PAGE_TOURS)[number];

interface PageTourDefinition {
  /** The path of the page. */
  readonly path: RegExp;
  /** Where the tour starts from elsewhere (help page): the list, and the row that opens a record. */
  readonly list: string;
  readonly row?: string;
  readonly steps: readonly StepDefinition[];
}

const PAGE_TOUR_DEFINITIONS: Record<PageTourName, PageTourDefinition> = {
  property: {
    path: /^\/properties\/\d+$/,
    list: '/properties',
    row: '[data-testid="property-grid"] a, [data-testid="property-table"] tr.mat-mdc-row',
    steps: [
      { id: 'groups', element: '[data-testid="property-tabs"]' },
      { id: 'notes', element: 'ot-notes-card' },
      { id: 'serialLetter', element: '[data-testid="property-serial-letter"]' },
      { id: 'history', element: '[data-testid="history-open"]' },
    ],
  },
  lease: {
    path: /^\/leases\/\d+$/,
    list: '/leases',
    row: '[data-testid="lease-table"] tr.mat-mdc-row',
    steps: [
      { id: 'finances', element: '[data-testid="lease-group-finances"]' },
      { id: 'rent', element: '[data-testid="rent-section"]', tab: 'rent' },
      { id: 'file', element: '[data-testid="lease-group-file"]', tab: 'documents' },
      { id: 'letter', element: '[data-testid="lease-write-letter"]' },
    ],
  },
  accounting: {
    path: /^\/accounting$/,
    list: '/accounting',
    steps: [
      { id: 'open', element: '[data-testid="open-payments"]' },
      { id: 'import', element: '[data-testid="import-open"]' },
      { id: 'bills', element: '[data-testid="to-bills"]' },
      { id: 'dunning', element: '[data-testid="to-dunning"]' },
    ],
  },
  statement: {
    path: /^\/accounting\/statements\/\d+$/,
    list: '/accounting/statements',
    row: '[data-testid="runs"] tr.mat-mdc-row',
    steps: [
      { id: 'period', element: '[data-testid="run-title"]' },
      // Requirement 147: the six steps of the flow.
      { id: 'costs', element: '[data-testid="flow"]' },
      { id: 'calculate', element: '[data-testid="flow-step-4"]' },
      { id: 'send', element: '[data-testid="flow-step-6"]' },
    ],
  },
  tickets: {
    path: /^\/tickets$/,
    list: '/tickets',
    steps: [
      { id: 'views', element: '[data-testid="ticket-view"]' },
      { id: 'add', element: '[data-testid="ticket-add"]' },
      { id: 'order', element: '[data-testid="tickets"]' },
    ],
  },
  letters: {
    path: /^\/correspondence$/,
    list: '/correspondence',
    steps: [
      { id: 'list', element: '[data-testid="letters-tabs"] .mat-mdc-tab-header' },
      { id: 'write' },
      { id: 'serial' },
      { id: 'templates', element: '[data-testid="letters-tabs"] [role="tab"]:last-child' },
    ],
  },
  settings: {
    path: /^\/settings(\/organization)?$/,
    list: '/settings',
    steps: [
      { id: 'tabs', element: '[data-testid="settings-tabs"]' },
      { id: 'organization', element: '[data-testid="organization-name"]' },
      { id: 'appearance', element: '[data-testid="colour-scheme"]' },
      { id: 'users', element: '[data-testid="settings-tab-users"]' },
    ],
  },
};

/** Whether the path (without query) is the page of the tour. */
export function isPageOfTour(name: PageTourName, path: string): boolean {
  return PAGE_TOUR_DEFINITIONS[name].path.test(path);
}

/** Where a tour started elsewhere opens its page: the list, and the row of the first record for detail pages. */
export function pageTourEntry(name: PageTourName): {
  readonly list: string;
  readonly row?: string;
} {
  const { list, row } = PAGE_TOUR_DEFINITIONS[name];
  return row ? { list, row } : { list };
}

/**
 * The steps of a page tour for the layout. Steps whose element the page does not show (no data, no permission) are
 * left out by `TourService`; steps without element explain something centred.
 */
export function pageTourSteps(name: PageTourName, layout: TourLayout): readonly TourStep[] {
  return PAGE_TOUR_DEFINITIONS[name].steps.map((d) => ({
    id: `${name}.${d.id}`,
    ...(d.element ? { element: d.element, side: side(d, layout) } : {}),
    ...(d.tab ? { tab: d.tab } : {}),
    popoverClass: `ot-tour ot-tour-${layout}`,
    textKey: `pages.${name}.${d.id}`,
  }));
}
