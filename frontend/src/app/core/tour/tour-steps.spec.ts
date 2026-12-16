import de from '../../../../public/i18n/de.json';
import en from '../../../../public/i18n/en.json';
import {
  PAGE_TOURS,
  isPageOfTour,
  layoutFor,
  pageTourEntry,
  pageTourSteps,
  tourSteps,
} from './tour-steps';

describe('tour steps', () => {
  const staff = { isAdmin: false, tenant: false, owner: false };

  it('chooses the layout by the width of the display', () => {
    expect(layoutFor(390)).toBe('phone');
    expect(layoutFor(599)).toBe('phone');
    expect(layoutFor(600)).toBe('tablet');
    expect(layoutFor(1239)).toBe('tablet');
    expect(layoutFor(1240)).toBe('desktop');
  });

  it('walks through all main pages in chapters, settings only for administrators (requirement 140)', () => {
    const steps = (isAdmin: boolean) => tourSteps('staff', 'desktop', { ...staff, isAdmin });
    const chapters = (isAdmin: boolean) => [...new Set(steps(isAdmin).map((s) => s.chapter))];
    expect(chapters(false)).toEqual([
      'start',
      'dashboard',
      'properties',
      'property',
      'contacts',
      'lease',
      'accounting',
      'statement',
      'tickets',
      'letters',
      'tasks',
      'help',
      'done',
    ]);
    expect(chapters(true)).toContain('settings');
    // The steps of the page tours are reused and know the page they need.
    expect(steps(false).find((s) => s.id === 'lease.rent')).toMatchObject({
      chapter: 'lease',
      entry: 'lease',
      tab: 'rent',
    });
    expect(steps(false).map((s) => s.id)).not.toContain('settings.users');
    expect(steps(true).map((s) => s.id)).toContain('settings.users');
  });

  it('places popovers beside the element on desktops, below on tablets and as sheet on phones', () => {
    const navigation = (layout: 'phone' | 'tablet' | 'desktop') =>
      tourSteps('staff', layout, staff).find((s) => s.id === 'navigation')!;

    expect(navigation('desktop')).toMatchObject({
      side: 'right',
      popoverClass: 'ot-tour ot-tour-desktop',
    });
    expect(navigation('desktop').inDrawer).toBeUndefined();
    expect(navigation('tablet')).toMatchObject({
      side: 'bottom',
      popoverClass: 'ot-tour ot-tour-tablet',
    });
    // On phones the drawer is opened for the steps in the menu and every step is a bottom sheet.
    expect(navigation('phone')).toMatchObject({
      side: 'top',
      inDrawer: true,
      popoverClass: 'ot-tour ot-tour-phone',
    });
    expect(
      tourSteps('staff', 'phone', staff).find((s) => s.id === 'dashboard')!.inDrawer,
    ).toBeUndefined();
    // Centred steps have no element and no placement.
    expect(tourSteps('staff', 'phone', staff)[0]).toEqual({
      id: 'welcome',
      popoverClass: 'ot-tour ot-tour-phone',
      textKey: 'steps.welcome',
      chapter: 'start',
    });
  });

  it('has a short portal tour for tenants, owners or both', () => {
    const ids = (tenant: boolean, owner: boolean) =>
      tourSteps('portal', 'phone', { isAdmin: false, tenant, owner }).map((s) => s.id);
    expect(ids(true, false)).toEqual([
      'portalWelcome',
      'portalHome',
      'portalDocuments',
      'portalTickets',
      'portalProfile',
      'portalUserMenu',
      'portalDone',
    ]);
    expect(ids(false, true)).toContain('portalOwnership');
    expect(ids(false, true)).not.toContain('portalTickets');
    expect(ids(true, true)).toEqual(expect.arrayContaining(['portalTickets', 'portalOwnership']));
  });

  it('routes the steps that need a page', () => {
    const steps = tourSteps('staff', 'desktop', staff);
    expect(steps.find((s) => s.id === 'dashboard')!.route).toBe('/');
    expect(steps.find((s) => s.id === 'lists')!.route).toBe('/properties');
  });

  describe('page tours (requirement 127)', () => {
    it('has seven tours of three to five steps with texts in both languages', () => {
      expect(PAGE_TOURS).toHaveLength(7);
      for (const name of PAGE_TOURS) {
        const steps = pageTourSteps(name, 'desktop');
        expect(steps.length, name).toBeGreaterThanOrEqual(3);
        expect(steps.length, name).toBeLessThanOrEqual(5);
        for (const step of steps) {
          for (const texts of [en, de]) {
            const entry = step.textKey
              .split('.')
              .reduce<unknown>(
                (node, key) => (node as Record<string, unknown>)[key],
                texts.tour,
              ) as { title?: string; text?: string };
            expect(entry?.title, step.textKey).toBeTruthy();
            expect(entry?.text, step.textKey).toBeTruthy();
          }
        }
        expect(en.help.pageTourNames[name]).toBeTruthy();
        expect(de.help.pageTourNames[name]).toBeTruthy();
      }
    });

    it('recognizes its page and opens detail pages from their list', () => {
      expect(isPageOfTour('property', '/properties/12')).toBe(true);
      expect(isPageOfTour('property', '/properties')).toBe(false);
      expect(isPageOfTour('statement', '/accounting/statements/3')).toBe(true);
      expect(isPageOfTour('accounting', '/accounting/statements/3')).toBe(false);
      expect(isPageOfTour('settings', '/settings')).toBe(true);
      expect(pageTourEntry('lease')).toEqual({
        list: '/leases',
        row: '[data-testid="lease-table"] tr.mat-mdc-row',
      });
      expect(pageTourEntry('tickets')).toEqual({ list: '/tickets' });
    });

    it('places page steps like the general tour and opens the tab of a step', () => {
      const [first] = pageTourSteps('lease', 'phone');
      expect(first).toEqual({
        id: 'lease.finances',
        element: '[data-testid="lease-group-finances"]',
        side: 'top',
        popoverClass: 'ot-tour ot-tour-phone',
        textKey: 'pages.lease.finances',
      });
      expect(pageTourSteps('lease', 'desktop')[1].tab).toBe('rent');
    });
  });
});
