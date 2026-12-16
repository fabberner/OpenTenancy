import { TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';

import {
  Api,
  MeterResponse,
  ReadingResponse,
  RequestResponse,
  checkMeterReading,
  listMeterReadings,
  listMeters,
} from '../../api';
import { translocoTesting } from '../../../testing/transloco-testing';
import { MeterReadingReview } from './meter-reading-review';

/** Requirement 220 (L28, L29) with the reference example: 950.000 on 31/12/2025, 1,000.000 on 31/12/2026. */
describe('MeterReadingReview', () => {
  let api: { invoke: ReturnType<typeof vi.fn> };
  const dialog = { open: vi.fn() };
  let meters: MeterResponse[];

  const reading = (
    id: number,
    readingDate: string,
    value: number,
    extra: Partial<ReadingResponse> = {},
  ): ReadingResponse => ({
    id,
    meterId: 7,
    readingDate,
    value,
    reason: 'REGULAR',
    estimated: false,
    readerType: 'STAFF',
    version: 0,
    ...extra,
  });
  const stored = [
    reading(5, '2027-12-31', 1200),
    reading(4, '2027-06-30', 1035, { readerType: 'TENANT_PORTAL', portalRequestId: 5 }),
    reading(3, '2026-12-31', 1000),
    reading(2, '2025-12-31', 950, { readerType: 'TENANT_PORTAL', estimated: true }),
    reading(1, '2024-12-31', 900),
  ];
  const meter = (id: number, officialId: string, extra: Partial<MeterResponse> = {}) =>
    ({
      id,
      propertyId: 3,
      place: 'WE 01',
      officialId,
      type: 'COLD_WATER',
      measurementUnit: 'M3',
      calibrationExpired: false,
      readByService: false,
      version: 0,
      ...extra,
    }) as MeterResponse;

  function request(status: RequestResponse['status']): RequestResponse {
    return {
      id: 5,
      type: 'METER_READING',
      status,
      contactId: 3,
      contactName: 'Schulz, Jonas',
      propertyId: 3,
      leaseId: 9,
      payload: {
        readings: [
          {
            meterId: 7,
            officialId: '12345678',
            type: 'COLD_WATER',
            measurementUnit: 'M3',
            unitName: 'WE 01',
            readingDate: '2027-06-30',
            value: '1035.000',
            level: 'OK',
            factor: '1.412',
            lastReadingDate: '2026-12-31',
            lastReadingValue: '1000.000',
            photoDocumentId: 12,
          },
        ],
      },
      submittedAt: '2027-07-01T09:00:00Z',
      legalDeclaration: false,
      messages: [],
      attachments: [
        {
          id: 12,
          fileName: 'zaehler.jpg',
          mimeType: 'image/jpeg',
          sizeBytes: 3,
          createdAt: '2027-07-01T09:00:00Z',
        },
      ],
      followUps: [],
      version: 1,
    };
  }

  beforeEach(async () => {
    dialog.open.mockReset();
    meters = [meter(7, '12345678')];
    api = {
      invoke: vi.fn((fn: unknown, params: { body?: { value: number } }) => {
        if (fn === listMeterReadings) return Promise.resolve(stored);
        if (fn === listMeters) return Promise.resolve(meters);
        if (fn === checkMeterReading) {
          const high = params.body!.value === 1075.5;
          return Promise.resolve({
            level: high ? 'HIGH' : 'OK',
            factor: high ? 3.045 : 1.21,
            errors: [],
          });
        }
        return Promise.resolve(undefined);
      }),
    };
    await TestBed.configureTestingModule({
      imports: [MeterReadingReview, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: MatDialog, useValue: dialog },
      ],
    }).compileComponents();
  });

  async function render(status: RequestResponse['status'] = 'IN_REVIEW', editable = true) {
    const fixture = TestBed.createComponent(MeterReadingReview);
    fixture.componentRef.setInput('request', request(status));
    fixture.componentRef.setInput('editable', editable);
    await fixture.whenStable();
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    const type = (testId: string, value: string) => {
      const input = byTestId(testId) as HTMLInputElement;
      input.value = value;
      input.dispatchEvent(new Event('input'));
    };
    return { fixture, byTestId, type, review: fixture.componentInstance };
  }

  it('opens the photo of the open request in the dialog', async () => {
    const { byTestId } = await render();

    byTestId('review-photo-7')!.click();

    const [component, config] = dialog.open.mock.calls[0];
    expect((component as { name: string }).name).toContain('MeterPhotoDialog');
    expect(config.data).toEqual({
      requestId: 5,
      documentId: 12,
      attachment: true,
      title: 'Cold water · 12345678',
    });
  });

  it('shows the two readings before the reported date without the one of the request', async () => {
    const { byTestId } = await render('APPROVED', false);

    const text = byTestId('review-previous-7')!.textContent!.replace(/\s+/g, ' ');
    expect(text).toContain('31/12/2026: 1,000 m³ (Management)');
    expect(text).toContain('31/12/2025: 950 m³ (Tenant (portal), estimated)');
    expect(text).not.toContain('2024');
    expect(text).not.toContain('1,035');
    expect(text).not.toContain('1,200');
  });

  it('says so when there is no earlier reading', async () => {
    stored.splice(2, 3);
    try {
      const { byTestId } = await render();
      expect(byTestId('review-previous-7')!.textContent).toContain('No earlier reading');
    } finally {
      stored.push(
        reading(3, '2026-12-31', 1000),
        reading(2, '2025-12-31', 950, { readerType: 'TENANT_PORTAL', estimated: true }),
        reading(1, '2024-12-31', 900),
      );
    }
  });

  it('a meter replaced after the reading date takes the reading for the old meter', async () => {
    meters = [
      meter(7, '12345678', { removedDate: '2027-07-15', replacedByMeterId: 8 }),
      meter(8, '87654321'),
    ];
    const { byTestId, review } = await render();

    const notice = byTestId('review-replaced-7')!;
    expect(notice.textContent).toContain('Replaced on 15/07/2027 by meter 87654321');
    expect(notice.classList).toContain('tone-info');
    expect(review.decisionData().readings[0].approve).toBe(true);
  });

  it('a meter replaced before the reading date starts unticked with a warning', async () => {
    meters = [
      meter(7, '12345678', { removedDate: '2027-06-15', replacedByMeterId: 8 }),
      meter(8, '87654321'),
    ];
    const { byTestId, review } = await render();

    const notice = byTestId('review-replaced-7')!;
    expect(notice.textContent).toContain('Replaced on 15/06/2027, before this reading date');
    expect(notice.classList).toContain('tone-warning');
    expect(review.decisionData().readings[0].approve).toBe(false);
  });

  it('shows no replacement hint once the request is decided', async () => {
    meters = [meter(7, '12345678', { removedDate: '2027-06-15', replacedByMeterId: 8 })];
    const { byTestId } = await render('APPROVED', false);

    expect(byTestId('review-replaced-7')).toBeNull();
    expect(api.invoke).not.toHaveBeenCalledWith(listMeters, expect.anything());
  });

  it('checks a corrected value as it is typed and reports it as unusual', async () => {
    const { fixture, byTestId, type, review } = await render();

    type('review-value-7', '1075.500');
    type('review-note-7', 'Read from the photo');
    await vi.waitFor(() =>
      expect(api.invoke).toHaveBeenCalledWith(checkMeterReading, {
        meterId: 7,
        body: { readingDate: '2027-06-30', value: 1075.5 },
      }),
    );
    await fixture.whenStable();
    fixture.detectChanges();

    expect(byTestId('review-corrected-level-7')!.textContent).toContain(
      'Corrected value: Unusually high: 3 × the usual consumption',
    );
    expect(await review.unusualCorrections()).toEqual([
      { meterId: 7, officialId: '12345678', factor: 3.045 },
    ]);
    expect(review.decisionData(new Set([7]))).toEqual({
      readings: [
        {
          meterId: 7,
          approve: true,
          value: '1075.500',
          note: 'Read from the photo',
          confirmed: true,
        },
      ],
    });
  });

  it('a usual correction needs no confirmation', async () => {
    const { type, review } = await render();

    type('review-value-7', '1030');

    expect(await review.unusualCorrections()).toEqual([]);
    expect(review.decisionData().readings[0]).toEqual({ meterId: 7, approve: true, value: '1030' });
  });
});
