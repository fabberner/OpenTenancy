import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { provideRouter } from '@angular/router';

import { Api, getPortalMe, getSystemAbout } from '../api';
import { CurrentUserService } from './auth/current-user.service';
import { translocoTesting } from '../../testing/transloco-testing';
import { AboutDialog } from './about-dialog';
import { DONATION_URL } from './donation/donation';

describe('AboutDialog', () => {
  async function render(
    license: string,
    {
      portal = false,
      owner = false,
      donations = false,
      donationUrl = 'https://www.paypal.com/donate/?hosted_button_id=TEST' as string | null,
    } = {},
  ) {
    const about = {
      version: '2026.12.0-alpha.1',
      license,
      sourceUrl: 'https://github.com/fabberner/OpenTenancy/tree/v2026.12.0-alpha.1',
    };
    const api = {
      invoke: vi.fn((fn: unknown) => Promise.resolve(fn === getPortalMe ? { owner } : about)),
    };
    await TestBed.configureTestingModule({
      imports: [AboutDialog, translocoTesting()],
      providers: [
        provideRouter([]),
        { provide: Api, useValue: api },
        { provide: MatDialogRef, useValue: { close: vi.fn() } },
        { provide: MAT_DIALOG_DATA, useValue: { licensesPath: '/portal/help/licenses', portal } },
        { provide: CurrentUserService, useValue: { canSeeDonationNotice: () => donations } },
        { provide: DONATION_URL, useValue: donationUrl },
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(AboutDialog);
    await fixture.whenStable();
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    return {
      api,
      byTestId: (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`),
    };
  }

  it('shows version, license and the source of this version (requirement 101)', async () => {
    const { api, byTestId } = await render('AGPL-3.0-only');

    expect(api.invoke).toHaveBeenCalledWith(getSystemAbout);
    expect(byTestId('about-subtitle')?.textContent).toContain('Property management for landlords');
    expect(byTestId('about-version')?.textContent).toContain('2026.12.0-alpha.1');
    expect(byTestId('about-license')?.textContent).toContain('AGPL-3.0');
    const source = byTestId('about-source') as HTMLAnchorElement;
    expect(source.href).toBe('https://github.com/fabberner/OpenTenancy/tree/v2026.12.0-alpha.1');
    expect(source.rel).toContain('noopener');
    expect(byTestId('about-licenses')?.getAttribute('href')).toBe('/portal/help/licenses');
  });

  it('links the website and says that OpenTenancy is a hobby project (decision 581)', async () => {
    const { byTestId } = await render('AGPL-3.0-only');

    const website = byTestId('about-website') as HTMLAnchorElement;
    expect(website.href).toBe('https://opentenancy.org/');
    expect(website.rel).toContain('noopener');
    expect(byTestId('about-maintenance')?.textContent).toContain('hobby project');
  });

  it('shows the SPDX identifier of any other license as it is', async () => {
    const { byTestId } = await render('AGPL-3.0-or-later');
    expect(byTestId('about-license')?.textContent?.trim()).toBe('AGPL-3.0-or-later');
  });

  it('links donations for administrators, managers and owners only (decision 582)', async () => {
    const staff = await render('AGPL-3.0-only', { donations: true });
    expect((staff.byTestId('about-donation') as HTMLAnchorElement).href).toContain(
      'paypal.com/donate',
    );

    TestBed.resetTestingModule();
    const clerk = await render('AGPL-3.0-only');
    expect(clerk.byTestId('about-donation')).toBeNull();

    TestBed.resetTestingModule();
    const owner = await render('AGPL-3.0-only', { portal: true, owner: true });
    expect(owner.byTestId('about-donation')).not.toBeNull();

    TestBed.resetTestingModule();
    const tenant = await render('AGPL-3.0-only', { portal: true, donations: true });
    expect(tenant.byTestId('about-donation')).toBeNull();
  });

  it('shows no donation link without a donation page', async () => {
    const staff = await render('AGPL-3.0-only', { donations: true, donationUrl: null });
    expect(staff.byTestId('about-donation')).toBeNull();

    TestBed.resetTestingModule();
    const owner = await render('AGPL-3.0-only', { portal: true, owner: true, donationUrl: null });
    expect(owner.byTestId('about-donation')).toBeNull();
    expect(owner.api.invoke).not.toHaveBeenCalledWith(getPortalMe);
  });
});
