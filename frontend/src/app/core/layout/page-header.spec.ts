import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { existsSync, readFileSync } from 'node:fs';

import { PageHeader } from './page-header';

@Component({
  imports: [PageHeader],
  template: `
    <ot-page-header [crumbs]="crumbs">
      <h1>WE 01</h1>
      <button pageHeaderActions type="button">Edit</button>
      <p pageHeaderInfo>Last changed</p>
    </ot-page-header>
  `,
})
class Host {
  crumbs: { label: string; link?: string | (string | number)[] }[] = [];
}

/** The detail pages and where their template is (requirement 133). */
const DETAIL_PAGES = [
  'pages/properties/property-detail-page.html',
  'pages/units/unit-detail-page.html',
  'pages/leases/lease-detail-page.html',
  'pages/contacts/contact-detail-page.html',
  'pages/tickets/ticket-detail-page.html',
  'pages/requests/request-detail-page.html',
  'pages/statements/statement-run-page.html',
  'pages/owner-statements/owner-statement-page.html',
  'pages/finance/loan-page.ts',
  'pages/condominium/community-page.ts',
  'pages/condominium/community-statement-page.ts',
  'pages/condominium/meeting-page.ts',
  'pages/condominium/budget-page.ts',
  'pages/condominium/unit-account-page.ts',
  'pages/processes/process-detail-page.ts',
  'pages/sales/sale-page.ts',
];

describe('PageHeader', () => {
  async function render(crumbs: Host['crumbs']) {
    TestBed.configureTestingModule({ imports: [Host], providers: [provideRouter([])] });
    const fixture = TestBed.createComponent(Host);
    fixture.componentInstance.crumbs = crumbs;
    await fixture.whenStable();
    return fixture.nativeElement as HTMLElement;
  }

  it('shows "← parent" with the name of the parent page, never just "Back"', async () => {
    const element = await render([{ label: 'Properties', link: '/properties' }]);
    const back = element.querySelector('a.way-back') as HTMLAnchorElement;
    expect(back.getAttribute('href')).toBe('/properties');
    expect(back.textContent).toContain('Properties');
    expect(element.querySelector('nav')).toBeNull();
  });

  it('shows a breadcrumb for a hierarchy, the current place without link', async () => {
    const element = await render([
      { label: 'Properties', link: '/properties' },
      { label: 'Lindenhof', link: ['/properties', 3] },
      { label: 'WE 01' },
    ]);
    const nav = element.querySelector('nav.crumbs')!;
    expect(Array.from(nav.querySelectorAll('a')).map((a) => a.textContent?.trim())).toEqual([
      'Properties',
      'Lindenhof',
    ]);
    expect(nav.textContent).toContain('WE 01');
  });

  it('puts title, actions and change information into their places', async () => {
    const element = await render([]);
    expect(element.querySelector('.title h1')?.textContent).toBe('WE 01');
    expect(element.querySelector('.actions button')?.textContent).toBe('Edit');
    expect(element.querySelector('ot-page-header > p')?.textContent).toBe('Last changed');
  });

  it('is used by every routed page, the portal included (requirements 192 and 195)', () => {
    const exceptions: Readonly<Record<string, string>> = {
      'help/help.routes': 'help with its own chapter navigation',
      'pages/auth/signed-out-page': 'sign-in screen',
      'pages/placeholder/placeholder-page': 'placeholder',
      'pages/settings/invitation-page': 'public page of an invitation',
      'pages/confirmations/public-confirmation-page': 'public page',
      'pages/reletting/public-application-page': 'public page',
      'pages/reletting/public-listing-page': 'public page',
      'pages/tickets/public-order-page': 'public page',
      'pages/site-inspections/site-inspection-page': 'full-screen walk-through on the phone',
      'pages/settings/settings-shell':
        'frame of the settings pages, which have their headers (requirement 193)',
      'pages/finance/loans-page': 'shows the loan list, which has the header',
      'pages/portal/portal-join-page':
        'entry of the portal invitation, before the portal (requirement 195)',
    };
    const routes = readFileSync('src/app/app.routes.ts', 'utf8');
    const pages = Array.from(routes.matchAll(/import\('\.\/([^']+)'\)/g), (match) => match[1]);
    const without = [...new Set(pages)]
      .filter((page) => !(page in exceptions))
      .filter((page) => {
        const text = ['ts', 'html']
          .map((ext) => `src/app/${page}.${ext}`)
          .filter((file) => existsSync(file))
          .map((file) => readFileSync(file, 'utf8'))
          .join('');
        return !text.includes('<ot-page-header');
      });
    expect(without).toEqual([]);
  });

  it('is used by every detail page (requirement 133)', () => {
    for (const page of DETAIL_PAGES) {
      expect(readFileSync(`src/app/${page}`, 'utf8'), page).toContain('<ot-page-header');
    }
  });
});
