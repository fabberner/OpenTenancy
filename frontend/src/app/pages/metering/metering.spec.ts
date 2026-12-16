import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialog, MatDialogRef } from '@angular/material/dialog';
import { MatSnackBar } from '@angular/material/snack-bar';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';

import {
  Api,
  MeteringServiceResponse,
  createMeteringService,
  fetchMeteringService,
  generateConsumptionInformation,
  getUnitConsumption,
  importMeteringFile,
  listMeteringBillingUnits,
  listMeteringServices,
  listPortalConsumption,
  listProperties,
  listUnits,
  mapMeteringBillingUnit,
  previewMeteringFile,
  testMeteringService,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { PortalConsumptionPage } from '../portal/portal-consumption-page';
import { ConsumptionChart } from './consumption-chart';
import { MeteringImportDialog } from './metering-import-dialog';
import { MeteringPage } from './metering-page';
import { MeteringServiceDialog } from './metering-service-dialog';
import { UnitConsumptionSection } from './unit-consumption-section';

const service: MeteringServiceResponse = {
  id: 4,
  name: 'Messdienst Nord',
  authType: 'BASIC',
  baseUrl: 'https://eed.example.com',
  username: 'ot',
  secretStored: true,
  failures: 0,
  billingUnits: 1,
  unmapped: 1,
  version: 2,
};

const billingUnit = {
  id: 7,
  mscNumber: '4711',
  pmNumber: 'Lindenhof',
  consumptionData: true,
  remarkCodes: [],
  residentialUnits: [
    {
      id: 9,
      mscNumber: '0001',
      pmNumber: 'WE 01',
      remarkCodes: ['NO_RADIO_EQUIPMENT'],
      version: 0,
    },
  ],
  version: 0,
};

describe('MeteringPage (requirement 183)', () => {
  let api: { invoke: ReturnType<typeof vi.fn> };
  const snackBar = { open: vi.fn() };

  async function render(admin = true) {
    api = {
      invoke: vi.fn((fn: unknown) => {
        if (fn === listMeteringServices) return Promise.resolve([service]);
        if (fn === listMeteringBillingUnits) return Promise.resolve([billingUnit]);
        if (fn === listProperties)
          return Promise.resolve({ items: [{ id: 3, name: 'Lindenhof' }], totalItems: 1 });
        if (fn === listUnits) return Promise.resolve([{ id: 21, name: 'WE 01' }]);
        if (fn === testMeteringService) return Promise.resolve({ billingUnits: 1 });
        if (fn === fetchMeteringService)
          return Promise.resolve({
            billingUnits: 1,
            residentialUnits: 1,
            values: 6,
            unmapped: 0,
            problems: [],
          });
        if (fn === generateConsumptionInformation)
          return Promise.resolve({ portal: 2, email: 1, letter: 0 });
        return Promise.resolve({});
      }),
    };
    await TestBed.configureTestingModule({
      imports: [MeteringPage, translocoTesting()],
      providers: [
        provideRouter([]),
        { provide: Api, useValue: api },
        { provide: MatSnackBar, useValue: snackBar },
        { provide: SaveFeedback, useValue: { saved: vi.fn(), failed: vi.fn() } },
        {
          provide: CurrentUserService,
          useValue: { isAdmin: () => admin, canWriteLetters: () => true },
        },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(MeteringPage);
    await fixture.whenStable();
    fixture.detectChanges();
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    return { fixture, byTestId };
  }

  it('lists the accesses with their billing units, tests and fetches', async () => {
    const { fixture, byTestId } = await render();
    expect(byTestId('metering-service-4')?.textContent).toContain('Messdienst Nord');
    expect(byTestId('metering-billing-unit-4711')?.textContent).toContain('Lindenhof');
    expect(byTestId('metering-residential-unit-0001')?.textContent).toContain('No radio equipment');

    byTestId('metering-test-4')!.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(testMeteringService, { id: 4 });
    expect(snackBar.open).toHaveBeenCalledWith(
      'Connection works: 1 billing units.',
      undefined,
      expect.anything(),
    );

    byTestId('metering-fetch-4')!.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(fetchMeteringService, { id: 4 });
  });

  it('assigns a billing unit and creates the information of a month', async () => {
    const { fixture, byTestId } = await render();
    const page = fixture.componentInstance as unknown as {
      mapProperty: (unit: typeof billingUnit, id: number | null) => Promise<void>;
      month: { set: (value: string) => void };
    };
    await page.mapProperty(billingUnit, 3);
    expect(api.invoke).toHaveBeenCalledWith(mapMeteringBillingUnit, {
      id: 7,
      body: { propertyId: 3, version: 0 },
    });

    page.month.set('2026-11');
    fixture.detectChanges();
    byTestId('metering-generate')!.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(generateConsumptionInformation, { month: '2026-11' });
    expect(snackBar.open).toHaveBeenCalledWith(
      'Created: 2 in the portal, 1 by email, 0 as letter.',
      undefined,
      expect.anything(),
    );
  });

  it('lets only administrators add or change accesses', async () => {
    const { byTestId } = await render(false);
    expect(byTestId('metering-add')).toBeNull();
    expect(byTestId('metering-edit-4')).toBeNull();
    expect(byTestId('metering-import-4')).not.toBeNull();
  });
});

describe('MeteringServiceDialog', () => {
  it('sends a web service with its secret and nothing of the other sign-in', async () => {
    const api = { invoke: vi.fn(() => Promise.resolve({ ...service, id: 5 })) };
    const dialogRef = { close: vi.fn() };
    await TestBed.configureTestingModule({
      imports: [MeteringServiceDialog, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: SaveFeedback, useValue: { saved: vi.fn(), failed: vi.fn() } },
        { provide: MatDialogRef, useValue: dialogRef },
        { provide: MAT_DIALOG_DATA, useValue: {} },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(MeteringServiceDialog);
    await fixture.whenStable();
    const form = (
      fixture.componentInstance as unknown as {
        form: { patchValue: (v: object) => void };
      }
    ).form;
    form.patchValue({
      name: ' Messdienst Süd ',
      authType: 'OAUTH2',
      baseUrl: 'https://eed.example.com',
      username: 'ignored',
      tokenUrl: 'https://login.example.com/token',
      clientId: 'cid',
      secret: 's3cret',
    });
    fixture.detectChanges();
    (fixture.nativeElement as HTMLElement)
      .querySelector<HTMLElement>('[data-testid="metering-save"]')!
      .click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(createMeteringService, {
      body: {
        name: 'Messdienst Süd',
        authType: 'OAUTH2',
        baseUrl: 'https://eed.example.com',
        tokenUrl: 'https://login.example.com/token',
        clientId: 'cid',
        secret: 's3cret',
      },
    });
    expect(dialogRef.close).toHaveBeenCalledWith(expect.objectContaining({ id: 5 }));
  });
});

describe('MeteringImportDialog', () => {
  it('takes the saved columns and imports the file', async () => {
    const api = {
      invoke: vi.fn((fn: unknown) =>
        Promise.resolve(
          fn === previewMeteringFile
            ? {
                headers: ['Liegenschaft', 'Nutzeinheit', 'Monat', 'Dienst', 'Verbrauch', 'Einheit'],
                rows: [['4711', '0001', '2026-11', 'Heizung', '412,5', 'kWh']],
              }
            : { billingUnits: 1, residentialUnits: 1, values: 1, unmapped: 0, problems: [] },
        ),
      ),
    };
    await TestBed.configureTestingModule({
      imports: [MeteringImportDialog, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: SaveFeedback, useValue: { saved: vi.fn(), failed: vi.fn() } },
        { provide: MatDialogRef, useValue: { close: vi.fn() } },
        {
          provide: MAT_DIALOG_DATA,
          useValue: {
            service: {
              ...service,
              authType: 'FILE',
              fileProfile: {
                billingUnit: 'Liegenschaft',
                residentialUnit: 'Nutzeinheit',
                month: 'Monat',
                service: 'Dienst',
                amount: 'Verbrauch',
                unit: 'Einheit',
                benchmark: 'Durchschnitt',
              },
            },
          },
        },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(MeteringImportDialog);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const input = element.querySelector<HTMLInputElement>('[data-testid="metering-file"]')!;
    const file = new File(['x'], 'verbrauch.csv');
    Object.defineProperty(input, 'files', { value: [file] });
    input.dispatchEvent(new Event('change'));
    await fixture.whenStable();
    fixture.detectChanges();

    element.querySelector<HTMLElement>('[data-testid="metering-import-start"]')!.click();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(api.invoke).toHaveBeenCalledWith(importMeteringFile, {
      id: 4,
      billingUnit: 'Liegenschaft',
      residentialUnit: 'Nutzeinheit',
      month: 'Monat',
      service: 'Dienst',
      amount: 'Verbrauch',
      unit: 'Einheit',
      body: { file },
    });
    expect(element.querySelector('[data-testid="metering-import-result"]')?.textContent).toContain(
      '1 values',
    );
  });
});

describe('consumption views', () => {
  it('draws a bar per month with a tooltip and offers a table', async () => {
    await TestBed.configureTestingModule({
      imports: [ConsumptionChart, translocoTesting()],
    }).compileComponents();
    const fixture = TestBed.createComponent(ConsumptionChart);
    fixture.componentRef.setInput('unit', 'kWh');
    fixture.componentRef.setInput('bars', [
      { period: '2026-10', amount: 275, benchmark: 300, estimated: false, errors: false },
      { period: '2026-11', amount: 412.5, benchmark: 500, estimated: true, errors: false },
      { period: '2026-12', estimated: false, errors: true },
    ]);
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    expect(element.querySelectorAll('path.bar')).toHaveLength(2);
    expect(element.querySelectorAll('path.bar.estimated')).toHaveLength(1);
    expect(element.querySelectorAll('line.benchmark')).toHaveLength(2);
    expect(element.querySelector('circle.error title')?.textContent).toContain('no value');
    expect(element.textContent).toContain('Average user');

    element.querySelector<HTMLButtonElement>('button.table-toggle')!.click();
    fixture.detectChanges();
    expect(element.querySelector('table')?.textContent).toContain('412.5 *');
  });

  it('shows the months of the unit for staff', async () => {
    const api = {
      invoke: vi.fn((fn: unknown) =>
        Promise.resolve(
          fn === getUnitConsumption
            ? {
                months: [
                  {
                    period: '2026-11',
                    service: 'HEATING',
                    unitOfMeasure: 'KWH',
                    amount: 412.5,
                    converted: false,
                    estimated: false,
                    errors: false,
                    remarkCodes: ['PARTLY_ESTIMATED'],
                  },
                ],
                sent: [{ period: '2026-11', leaseId: 2, channel: 'PORTAL' }],
              }
            : {},
        ),
      ),
    };
    await TestBed.configureTestingModule({
      imports: [UnitConsumptionSection, translocoTesting()],
      providers: [provideRouter([]), { provide: Api, useValue: api }],
    }).compileComponents();
    const fixture = TestBed.createComponent(UnitConsumptionSection);
    fixture.componentRef.setInput('unitId', 21);
    await fixture.whenStable();
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    expect(
      element.querySelector('[data-testid="unit-consumption-HEATING"]')?.textContent,
    ).toContain('Partly estimated');
    expect(element.querySelector('[data-testid="unit-consumption-sent"]')?.textContent).toContain(
      'portal',
    );
  });

  it('shows the tenant the months with the comparisons', async () => {
    const api = {
      invoke: vi.fn((fn: unknown) =>
        Promise.resolve(
          fn === listPortalConsumption
            ? [
                {
                  period: '2026-11',
                  leaseId: 2,
                  unitName: 'WE 03',
                  documentId: 77,
                  lines: [
                    {
                      service: 'HEATING',
                      unitOfMeasure: 'KWH',
                      converted: false,
                      amount: 412.5,
                      previousMonth: 275,
                      changeToPreviousMonth: 50,
                      previousYear: 450,
                      changeToPreviousYear: -8,
                      benchmark: 500,
                      changeToBenchmark: -18,
                      estimated: false,
                      errors: false,
                    },
                  ],
                },
              ]
            : new Blob(['%PDF']),
        ),
      ),
    };
    await TestBed.configureTestingModule({
      imports: [PortalConsumptionPage, translocoTesting()],
      providers: [
        provideRouter([]),
        { provide: Api, useValue: api },
        { provide: MatDialog, useValue: { open: vi.fn(() => ({ afterClosed: () => of() })) } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(PortalConsumptionPage);
    await fixture.whenStable();
    fixture.detectChanges();
    const month = (fixture.nativeElement as HTMLElement).querySelector(
      '[data-testid="portal-consumption-2026-11"]',
    )!;
    expect(month.textContent).toContain('412.5 kWh');
    expect(month.textContent).toContain('+50 %');
    expect(month.textContent).toContain('−8 %');
    expect(month.textContent).toContain('−18 %');
    expect(month.querySelector('[data-testid="portal-consumption-pdf-2026-11"]')).not.toBeNull();
  });
});
