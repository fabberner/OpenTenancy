import { TestBed } from '@angular/core/testing';

import { translocoTesting } from '../../../testing/transloco-testing';
import {
  DONATION_HIDE_MS,
  DONATION_URL,
  DonationNotice,
  donationsAllowed,
  inMobileApp,
} from './donation';

const PAGE = 'https://www.paypal.com/donate/?hosted_button_id=TEST';

describe('donations (requirement 205, decision 582)', () => {
  beforeEach(() => localStorage.clear());
  afterEach(() => localStorage.clear());

  async function render(url: string | null = PAGE) {
    await TestBed.configureTestingModule({
      imports: [DonationNotice, translocoTesting()],
      providers: [{ provide: DONATION_URL, useValue: url }],
    }).compileComponents();
    const fixture = TestBed.createComponent(DonationNotice);
    fixture.detectChanges();
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    return {
      fixture,
      byTestId: (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`),
    };
  }

  it('links the PayPal donation page of the project in a new window', async () => {
    const { byTestId } = await render();

    const link = byTestId('donation-link') as HTMLAnchorElement;
    expect(link.href).toBe(PAGE);
    expect(link.target).toBe('_blank');
    expect(link.rel).toContain('noopener');
    expect(byTestId('donation-notice')?.textContent).toContain('hobby project');
  });

  it('shows nothing without a donation page', async () => {
    const { byTestId } = await render(null);
    expect(byTestId('donation-notice')).toBeNull();
  });

  it('is switched off until the PayPal account accepts donations', () => {
    expect(TestBed.inject(DONATION_URL)).toBeNull();
  });

  it('stays hidden for half a year after "Hide"', async () => {
    const { fixture, byTestId } = await render();

    byTestId('donation-hide')?.click();
    fixture.detectChanges();

    expect(byTestId('donation-notice')).toBeNull();
    const until = Number(localStorage.getItem('ot.donation.hiddenUntil'));
    expect(until - Date.now()).toBeGreaterThan(DONATION_HIDE_MS - 60_000);
  });

  it('comes back when the half year is over', async () => {
    localStorage.setItem('ot.donation.hiddenUntil', String(Date.now() - 1));
    const { byTestId } = await render();
    expect(byTestId('donation-notice')).not.toBeNull();
  });

  it('is never shown in the apps for Android and iOS', () => {
    const app =
      'Mozilla/5.0 (Linux; Android 15) AppleWebKit/537.36 Chrome/140.0 Mobile Safari/537.36 OpenTenancyApp';
    expect(inMobileApp(app)).toBe(true);
    expect(donationsAllowed(PAGE, app)).toBe(false);
    expect(
      donationsAllowed(PAGE, 'Mozilla/5.0 (Macintosh) AppleWebKit/605.1.15 Safari/605.1.15'),
    ).toBe(true);
    expect(donationsAllowed(PAGE, 'Mozilla/5.0 OpenTenancy/2026.12.0 Electron/39.0.0')).toBe(true);
  });
});
