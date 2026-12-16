import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MAT_DIALOG_DATA, MatDialog, MatDialogRef } from '@angular/material/dialog';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';

import {
  Api,
  CircularResponse,
  getCircular,
  getProperty,
  listCircularRecipients,
  listLetterTemplates,
  listUnits,
  previewCircular,
  sendCircular,
  withdrawCircular,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { CircularDetailDialog } from './circular-detail-dialog';
import { CircularDialog, CircularDialogData } from './circular-dialog';
import { isDisabled } from '../../../testing/disabled';

const TEMPLATES = [
  {
    id: 1,
    code: 'CIRCULAR_WATER',
    name: 'Rundschreiben: Wasserabsperrung',
    category: 'CIRCULAR',
    subject: 'Wasserabsperrung am {{circular.date}}',
    body: 'Liebe Bewohner,\n\n**Datum:** {{circular.date}}',
    active: true,
    language: 'de',
  },
  {
    id: 2,
    code: 'CIRCULAR_GENERAL',
    name: 'Rundschreiben: Allgemein',
    category: 'CIRCULAR',
    subject: 'Mitteilung',
    body: 'Text',
    active: true,
    language: 'de',
  },
  {
    id: 3,
    code: 'TENANT_LETTER',
    name: 'Schreiben an Mieter',
    category: 'TENANT',
    subject: 'x',
    body: 'y',
    active: true,
    language: 'de',
  },
];

const CIRCULAR = {
  id: 9,
  propertyId: 7,
  propertyName: 'Lindenhof',
  subject: 'Wasserabsperrung am 12.01.2028',
  body: 'Liebe Bewohner,\n\n**Datum:** 12.01.2028',
  language: 'de',
  referenceDate: '2028-01-05',
  visibleFrom: '2028-01-05',
  visibleTo: '2028-01-13',
  channels: ['PORTAL', 'LETTER'],
  includeOwners: false,
  buildingIds: [],
  unitIds: [],
  status: 'SENT',
  hasLetters: true,
  hasNotice: false,
  createdAt: '2028-01-05T09:00:00Z',
  recipients: 2,
  read: 1,
  version: 1,
} as CircularResponse;

function api(jurisdiction = 'DE') {
  return {
    invoke: vi.fn((...args: unknown[]) => {
      const fn = args[0];
      if (fn === listLetterTemplates) {
        return Promise.resolve(TEMPLATES);
      }
      if (fn === listUnits) {
        return Promise.resolve([{ id: 5, name: 'WE 01', buildingId: 2 }]);
      }
      if (fn === getProperty) {
        return Promise.resolve({ id: 7, jurisdiction, buildings: [{ id: 2, name: 'Haus A' }] });
      }
      if (fn === previewCircular) {
        return Promise.resolve({
          subject: 'Wasserabsperrung am 12.01.2028',
          paragraphs: [{ spans: [{ text: 'Liebe Bewohner,', bold: false }] }],
          missing: [],
          language: 'de',
          households: [
            {
              leaseId: 1,
              name: 'M-1 – Schulz, Jonas',
              channels: ['PORTAL', 'EMAIL'],
              language: 'de',
            },
            { leaseId: 2, name: 'M-2 – Klein, Paul', channels: ['LETTER'], language: 'de' },
          ],
          buildings: ['Lindenstraße 12'],
          visibleFrom: '2028-01-05',
          visibleTo: '2028-01-13',
        });
      }
      if (fn === sendCircular) {
        return Promise.resolve(CIRCULAR);
      }
      if (fn === getCircular) {
        return Promise.resolve(CIRCULAR);
      }
      if (fn === listCircularRecipients) {
        return Promise.resolve([
          {
            id: 1,
            leaseId: 1,
            name: 'M-1 – Schulz, Jonas',
            channel: 'PORTAL',
            language: 'de',
            readAt: '2028-01-05T10:00:00Z',
          },
          { id: 2, leaseId: 2, name: 'M-2 – Klein, Paul', channel: 'LETTER', language: 'de' },
        ]);
      }
      if (fn === withdrawCircular) {
        return Promise.resolve({ ...CIRCULAR, status: 'WITHDRAWN' });
      }
      return Promise.resolve([]);
    }),
  };
}

describe('circular dialog (requirement 178)', () => {
  async function render(data: CircularDialogData, jurisdiction = 'DE') {
    const mock = api(jurisdiction);
    const close = vi.fn();
    TestBed.configureTestingModule({
      imports: [CircularDialog, translocoTesting()],
      providers: [
        { provide: Api, useValue: mock },
        { provide: MatDialogRef, useValue: { close } },
        { provide: MAT_DIALOG_DATA, useValue: data },
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
        provideRouter([]),
      ],
    });
    const fixture = TestBed.createComponent(CircularDialog);
    await fixture.whenStable();
    fixture.detectChanges();
    await fixture.whenStable();
    return { api: mock, close, fixture, element: fixture.nativeElement as HTMLElement };
  }

  it('starts with the requested circular template and only offers circular templates', async () => {
    const { element } = await render({ propertyId: 7, templateCode: 'CIRCULAR_WATER' });
    const subject = element.querySelector<HTMLInputElement>('[data-testid="circular-subject"]')!;
    expect(subject.value).toBe('Wasserabsperrung am {{circular.date}}');
    expect(element.querySelector('[data-testid="circular-property"]')).toBeNull();
  });

  it('previews the households with their channels and sends with the prefilled values', async () => {
    const {
      api: mock,
      close,
      fixture,
      element,
    } = await render({
      propertyId: 7,
      templateCode: 'CIRCULAR_WATER',
      eventDate: '2028-01-12',
      fromTime: '08:00',
      toTime: '12:00',
      place: 'Keller',
      appointmentId: 4,
    });
    element.querySelector<HTMLButtonElement>('[data-testid="circular-preview-button"]')!.click();
    await fixture.whenStable();
    fixture.detectChanges();
    const households = element.querySelector('[data-testid="circular-households"]')!;
    expect(households.textContent).toContain('Schulz, Jonas');
    expect(households.querySelectorAll('tr')).toHaveLength(2);
    expect(element.querySelector('[data-testid="circular-preview"]')!.textContent).toContain(
      'Wasserabsperrung am 12.01.2028',
    );

    element.querySelector<HTMLButtonElement>('[data-testid="circular-send"]')!.click();
    await fixture.whenStable();
    const request = mock.invoke.mock.calls.find((c) => c[0] === sendCircular)![1] as {
      body: Record<string, unknown>;
    };
    expect(request.body).toMatchObject({
      propertyId: 7,
      templateId: 1,
      eventDate: '2028-01-12',
      fromTime: '08:00',
      toTime: '12:00',
      place: 'Keller',
      appointmentId: 4,
      channels: ['PORTAL', 'EMAIL', 'LETTER', 'NOTICE'],
    });
    expect(close).toHaveBeenCalledWith(CIRCULAR);
  });

  it('warns about German law in the text for a property outside Germany (requirement 217)', async () => {
    const { fixture, element } = await render({ propertyId: 7 }, 'CH');
    const body = element.querySelector<HTMLTextAreaElement>('[data-testid="circular-body"]')!;
    const warning = () => element.querySelector('[data-testid="circular-jurisdiction-warning"]');

    body.value = 'Gemäß § 554 BGB kündigen wir die Arbeiten an.';
    body.dispatchEvent(new Event('input'));
    await fixture.whenStable();
    fixture.detectChanges();
    expect(warning()?.textContent).toContain('refers to German law');

    body.value = 'Wir kündigen die Arbeiten an.';
    body.dispatchEvent(new Event('input'));
    await fixture.whenStable();
    fixture.detectChanges();
    expect(warning()).toBeNull();
  });

  it('cannot send without a channel', async () => {
    const { fixture, element } = await render({ propertyId: 7 });
    for (const channel of ['PORTAL', 'EMAIL', 'LETTER', 'NOTICE']) {
      element
        .querySelector<HTMLInputElement>(`[data-testid="circular-channel-${channel}"] input`)!
        .click();
    }
    fixture.detectChanges();
    expect(isDisabled(element.querySelector('[data-testid="circular-send"]'))).toBe(true);
  });
});

describe('circular detail (requirement 178)', () => {
  it('shows read status per household and withdraws after confirmation', async () => {
    const mock = api();
    TestBed.configureTestingModule({
      imports: [CircularDetailDialog, translocoTesting()],
      providers: [
        { provide: Api, useValue: mock },
        { provide: MAT_DIALOG_DATA, useValue: { id: 9 } },
        { provide: CurrentUserService, useValue: { canWriteLetters: () => true } },
        provideRouter([]),
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ],
    });
    // MatDialogModule provides its own MatDialog; the confirmation is answered with "yes".
    TestBed.overrideProvider(MatDialog, {
      useValue: { open: () => ({ afterClosed: () => of(true) }) },
    });
    const fixture = TestBed.createComponent(CircularDetailDialog);
    await fixture.whenStable();
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    const recipients = element.querySelector('[data-testid="circular-recipients"]')!;
    expect(recipients.querySelectorAll('tr')).toHaveLength(2);
    expect(element.querySelector('[data-testid="circular-letters"]')).not.toBeNull();
    expect(element.querySelector('[data-testid="circular-notice"]')).toBeNull();
    element.querySelector<HTMLButtonElement>('[data-testid="circular-withdraw"]')!.click();
    await new Promise((resolve) => setTimeout(resolve));
    await fixture.whenStable();
    expect(mock.invoke).toHaveBeenCalledWith(withdrawCircular, { id: 9, body: { version: 1 } });
  });
});
