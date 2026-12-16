import { TestBed } from '@angular/core/testing';
import { MatSnackBar } from '@angular/material/snack-bar';
import { provideRouter } from '@angular/router';

import {
  Api,
  ContractorOrderResponse,
  PublicOrderResponse,
  TicketResponse,
  acceptPublicOrder,
  confirmContractorSlot,
  declinePublicOrder,
  getContractorOrder,
  getPublicOrder,
  proposePublicOrderSlots,
  sendContractorLink,
  setTicketContactRelease,
} from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { ContractorOrderSection } from './contractor-order-section';
import { PublicOrderPage, TIMES, berlinInstant } from './public-order-page';

const publicOrder: PublicOrderResponse = {
  active: true,
  actionsAllowed: true,
  reference: 'T-000012',
  status: 'SENT',
  title: 'Wasserhahn tropft',
  description: 'Küche',
  address: 'Lindenstraße 12, 10969 Berlin',
  unitName: 'WE 01',
  note: 'Schlüssel beim Hausmeister',
  costLimit: 500,
  reportedAt: '2026-12-01',
  management: 'Demo Hausverwaltung',
  managementEmail: 'info@verwaltung.example',
  photoIds: [7],
  slots: [],
  messages: [],
};

describe('berlinInstant', () => {
  it('turns Berlin local time into UTC in winter and summer', () => {
    expect(berlinInstant('2026-12-14', '08:30')).toBe('2026-12-14T07:30:00.000Z');
    expect(berlinInstant('2026-07-14', '08:30')).toBe('2026-07-14T06:30:00.000Z');
    expect(TIMES[0]).toBe('06:00');
    expect(TIMES[TIMES.length - 1]).toBe('21:00');
  });
});

describe('PublicOrderPage (requirement 184)', () => {
  let api: { invoke: ReturnType<typeof vi.fn> };

  async function render(order: PublicOrderResponse | Error) {
    api = {
      invoke: vi.fn((fn: unknown) =>
        fn === getPublicOrder
          ? order instanceof Error
            ? Promise.reject(order)
            : Promise.resolve(order)
          : Promise.resolve(undefined),
      ),
    };
    await TestBed.configureTestingModule({
      imports: [PublicOrderPage, translocoTesting()],
      providers: [{ provide: Api, useValue: api }],
    }).compileComponents();
    const fixture = TestBed.createComponent(PublicOrderPage);
    fixture.componentRef.setInput('token', 'tok');
    await fixture.whenStable();
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    return { fixture, element, byTestId };
  }

  it('shows the order with the management as contact and accepts it', async () => {
    const { fixture, element, byTestId } = await render(publicOrder);
    expect(byTestId('public-order-title')?.textContent).toContain('Wasserhahn tropft');
    expect(byTestId('public-order-address')?.textContent).toContain('WE 01');
    expect(byTestId('public-order-contact')?.textContent).toContain('info@verwaltung.example');
    expect(element.querySelector('img')?.getAttribute('src')).toBe(
      '/api/v1/public/orders/tok/photos/7',
    );
    // Done and invoice only after accepting.
    expect(byTestId('public-order-done')).toBeNull();

    byTestId('public-order-accept')!.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(acceptPublicOrder, { token: 'tok' });
  });

  it('declines with a reason and proposes dates in Berlin time', async () => {
    const { fixture, byTestId } = await render(publicOrder);
    const page = fixture.componentInstance as unknown as {
      reason: string;
      slots: { day: string; from: string; to: string }[];
      decline: () => Promise<void>;
      propose: () => Promise<void>;
    };
    page.reason = ' Keine Kapazität ';
    await page.decline();
    expect(api.invoke).toHaveBeenCalledWith(declinePublicOrder, {
      token: 'tok',
      body: { reason: 'Keine Kapazität' },
    });

    page.slots = [{ day: '2026-12-14', from: '08:00', to: '10:00' }];
    await page.propose();
    expect(api.invoke).toHaveBeenCalledWith(proposePublicOrderSlots, {
      token: 'tok',
      body: {
        slots: [{ startsAt: '2026-12-14T07:00:00.000Z', endsAt: '2026-12-14T09:00:00.000Z' }],
      },
    });
    fixture.detectChanges();
    expect(byTestId('public-order-message')).not.toBeNull();
  });

  it('shows the tenant only when released and offers done after accepting', async () => {
    const { byTestId } = await render({
      ...publicOrder,
      status: 'ACCEPTED',
      tenantName: 'Schulz, Jonas',
      tenantPhone: '+49 170 1234567',
    });
    expect(byTestId('public-order-contact')?.textContent).toContain('Schulz, Jonas');
    expect(byTestId('public-order-contact')?.querySelector('a')?.getAttribute('href')).toBe(
      'tel:+49 170 1234567',
    );
    expect(byTestId('public-order-done')).not.toBeNull();
    expect(byTestId('public-order-invoice')).not.toBeNull();
    expect(byTestId('public-order-answer')).toBeNull();
  });

  it('names a cancelled order and an unknown link', async () => {
    const cancelled = await render({ ...publicOrder, active: false, actionsAllowed: false });
    expect(cancelled.byTestId('public-order-inactive')?.textContent).toContain('no longer active');
    TestBed.resetTestingModule();
    const gone = await render(new Error('404'));
    expect(gone.byTestId('public-order-gone')).not.toBeNull();
  });
});

describe('ContractorOrderSection', () => {
  const order: ContractorOrderResponse = {
    id: 3,
    contactId: 9,
    contactName: 'Sanitär Krüger GmbH',
    status: 'ACCEPTED',
    sentAt: '2026-12-07T09:00:00Z',
    link: 'https://app.example/order/tok',
    slots: [
      { id: 5, startsAt: '2026-12-14T07:00:00Z', endsAt: '2026-12-14T09:00:00Z', confirmed: false },
    ],
    messages: [{ at: '2026-12-07T10:00:00Z', fromContractor: true, text: 'Ersatzteil bestellt' }],
    contactConsent: false,
    contactRelease: false,
    emailSent: false,
  };
  const ticket = { id: 12, version: 4 } as TicketResponse;

  it('shows answer, dates and messages, confirms a date and releases the contact', async () => {
    const api = {
      invoke: vi.fn((fn: unknown) =>
        Promise.resolve(
          fn === getContractorOrder || fn === confirmContractorSlot
            ? order
            : fn === sendContractorLink
              ? { ...order, emailSent: true }
              : undefined,
        ),
      ),
    };
    const snackBar = { open: vi.fn() };
    await TestBed.configureTestingModule({
      imports: [ContractorOrderSection, translocoTesting()],
      providers: [
        provideRouter([]),
        { provide: Api, useValue: api },
        { provide: MatSnackBar, useValue: snackBar },
        { provide: SaveFeedback, useValue: { saved: vi.fn(), failed: vi.fn() } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(ContractorOrderSection);
    fixture.componentRef.setInput('ticket', ticket);
    fixture.componentRef.setInput('canEdit', true);
    await fixture.whenStable();
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    expect(byTestId('contractor-order-status')?.textContent).toContain(
      'Sanitär Krüger GmbH accepted the order',
    );
    expect(byTestId('contractor-messages')?.textContent).toContain('Ersatzteil bestellt');

    byTestId('contractor-confirm-5')!.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(confirmContractorSlot, { id: 3, slotId: 5 });

    byTestId('contractor-contact-release')!.querySelector('button')!.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(setTicketContactRelease, {
      id: 12,
      body: { release: true },
    });

    byTestId('contractor-send-link')!.click();
    await fixture.whenStable();
    expect(snackBar.open).toHaveBeenCalledWith(
      'The link was emailed to Sanitär Krüger GmbH.',
      undefined,
      expect.anything(),
    );
  });
});
