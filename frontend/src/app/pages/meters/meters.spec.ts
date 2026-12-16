import { Type } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { FormArray, FormGroup } from '@angular/forms';
import { MAT_DIALOG_DATA, MatDialog, MatDialogRef } from '@angular/material/dialog';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';

import {
  Api,
  BuildingResponse,
  LeaseResponse,
  MeterResponse,
  UnitResponse,
  createMeter,
  createMeterReading,
  listMeterReadings,
  listMeters,
  recordLeaseMeterReadings,
  replaceMeter,
} from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { LeaseMeterReadingsDialog } from './lease-meter-readings-dialog';
import { MeterDialog } from './meter-dialog';
import { MeterReadingsDialog } from './meter-readings-dialog';
import { MeterReplaceDialog } from './meter-replace-dialog';
import { MeterSection } from './meter-section';

const meter = (overrides: Partial<MeterResponse>): MeterResponse => ({
  id: 1,
  propertyId: 7,
  unitId: 21,
  place: 'WE 01',
  officialId: 'KW-1',
  type: 'COLD_WATER',
  measurementUnit: 'M3',
  calibratedUntil: '2031-12-31',
  calibrationExpired: false,
  lastReadingDate: '2025-12-31',
  lastReadingValue: 170.5,
  readByService: false,
  version: 0,
  ...overrides,
});
const feedback = { saved: vi.fn(), failed: vi.fn() };

async function dialog<T>(component: Type<T>, data: unknown, api: unknown) {
  const dialogRef = { close: vi.fn() };
  await TestBed.configureTestingModule({
    imports: [component, translocoTesting()],
    providers: [
      provideRouter([]),
      { provide: Api, useValue: api },
      { provide: SaveFeedback, useValue: feedback },
      { provide: MatDialogRef, useValue: dialogRef },
      { provide: MAT_DIALOG_DATA, useValue: data },
    ],
  }).compileComponents();
  const fixture = TestBed.createComponent(component);
  await fixture.whenStable();
  const element = fixture.nativeElement as HTMLElement;
  const click = async (testId: string) => {
    element.querySelector<HTMLElement>(`[data-testid="${testId}"]`)!.click();
    await fixture.whenStable();
  };
  const form = (fixture.componentInstance as unknown as { form: FormGroup }).form;
  return { fixture, element, form, click, dialogRef };
}

describe('MeterSection', () => {
  const dialogs = { open: vi.fn() };
  const buildings: BuildingResponse[] = [
    { id: 11, name: 'Haus A', historicPreservation: false, version: 0 },
  ];
  const units = [{ id: 21, buildingId: 11, name: 'WE 01' }] as UnitResponse[];
  let api: { invoke: ReturnType<typeof vi.fn> };

  async function render(canEdit: boolean, canRecord: boolean) {
    dialogs.open.mockReset();
    api = {
      invoke: vi.fn().mockResolvedValue([
        meter({}),
        meter({ id: 2, officialId: 'WW-1', type: 'HOT_WATER', calibrationExpired: true }),
        meter({
          id: 3,
          officialId: 'KW-0',
          removedDate: '2024-06-30',
          lastReadingDate: undefined,
        }),
      ]),
    };
    await TestBed.configureTestingModule({
      imports: [MeterSection, translocoTesting()],
      providers: [
        provideRouter([]),
        { provide: Api, useValue: api },
        { provide: MatDialog, useValue: dialogs },
        { provide: SaveFeedback, useValue: feedback },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(MeterSection);
    fixture.componentRef.setInput('propertyId', 7);
    fixture.componentRef.setInput('buildings', buildings);
    fixture.componentRef.setInput('units', units);
    fixture.componentRef.setInput('canEdit', canEdit);
    fixture.componentRef.setInput('canRecord', canRecord);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    return { fixture, byTestId };
  }

  it('lists meters with last reading, expired calibration and replaced meters', async () => {
    const { byTestId } = await render(true, true);

    expect(api.invoke).toHaveBeenCalledWith(listMeters, { propertyId: 7 });
    expect(byTestId('meter-KW-1')?.textContent).toContain('170.5');
    expect(byTestId('meter-expired-2')).not.toBeNull();
    expect(byTestId('meter-KW-0')?.classList).toContain('removed');
    expect(byTestId('meter-actions-3')).toBeNull();
  });

  it('opens the meter dialog with buildings and units as places', async () => {
    const { fixture, byTestId } = await render(true, true);
    dialogs.open.mockReturnValue({ afterClosed: () => of(undefined) });

    byTestId('meter-add')!.click();
    await fixture.whenStable();

    expect(dialogs.open).toHaveBeenCalledWith(MeterDialog, {
      data: {
        propertyId: 7,
        places: [
          { value: 'b11', label: 'Haus A' },
          { value: 'u21', label: 'WE 01' },
        ],
        meter: undefined,
      },
    });
  });

  it('lets accountants open the readings but not change meters', async () => {
    const { fixture, byTestId } = await render(false, true);
    dialogs.open.mockReturnValue({ afterClosed: () => of(true) });

    expect(byTestId('meter-add')).toBeNull();
    byTestId('meter-readings-1')!.click();
    await fixture.whenStable();

    expect(dialogs.open).toHaveBeenCalledWith(MeterReadingsDialog, {
      data: { meter: expect.objectContaining({ id: 1 }), canRecord: true },
    });
    expect(api.invoke).toHaveBeenCalledTimes(2);
  });
});

describe('MeterDialog', () => {
  it('creates a unit meter; the unit of measure follows the type', async () => {
    const api = { invoke: vi.fn().mockResolvedValue({ id: 5 }) };
    const { form, click, dialogRef } = await dialog(
      MeterDialog,
      { propertyId: 7, places: [{ value: 'u21', label: 'WE 01' }] },
      api,
    );

    form.patchValue({ place: 'u21', officialId: ' WMZ-1 ', type: 'HEATING' });
    expect(form.value.measurementUnit).toBe('KWH');
    await click('meter-save');

    expect(api.invoke).toHaveBeenCalledWith(createMeter, {
      propertyId: 7,
      body: {
        unitId: 21,
        officialId: 'WMZ-1',
        type: 'HEATING',
        measurementUnit: 'KWH',
        readByService: false,
      },
    });
    expect(dialogRef.close).toHaveBeenCalledWith({ id: 5 });
  });
});

describe('MeterReadingsDialog', () => {
  it('records a reading and requires a comment for special readings', async () => {
    const api = {
      invoke: vi.fn((fn: unknown) =>
        fn === listMeterReadings ? Promise.resolve([]) : Promise.resolve({ id: 9 }),
      ),
    };
    const { fixture, form, click, dialogRef } = await dialog(
      MeterReadingsDialog,
      { meter: meter({}), canRecord: true },
      api,
    );

    form.patchValue({ readingDate: '2026-06-30', value: 175.25, reason: 'SPECIAL' });
    await click('reading-save');
    expect(api.invoke).not.toHaveBeenCalledWith(createMeterReading, expect.anything());

    form.patchValue({ comment: 'Leck repariert' });
    await click('reading-save');
    expect(api.invoke).toHaveBeenCalledWith(createMeterReading, {
      meterId: 1,
      body: {
        readingDate: '2026-06-30',
        value: 175.25,
        reason: 'SPECIAL',
        comment: 'Leck repariert',
      },
    });

    await click('readings-close');
    expect(dialogRef.close).toHaveBeenCalledWith(true);
    expect(fixture).toBeTruthy();
  });

  it('shows no form to readers', async () => {
    const api = { invoke: vi.fn().mockResolvedValue([]) };
    const { element } = await dialog(
      MeterReadingsDialog,
      { meter: meter({}), canRecord: false },
      api,
    );

    expect(element.querySelector('[data-testid="reading-save"]')).toBeNull();
  });
});

describe('MeterReplaceDialog', () => {
  it('replaces the meter with final and start reading', async () => {
    const api = { invoke: vi.fn().mockResolvedValue({ id: 4 }) };
    const { form, click } = await dialog(MeterReplaceDialog, meter({ version: 3 }), api);

    form.patchValue({ date: '2026-07-01', finalValue: 180, officialId: 'KW-2' });
    await click('replace-save');

    expect(api.invoke).toHaveBeenCalledWith(replaceMeter, {
      propertyId: 7,
      meterId: 1,
      body: { date: '2026-07-01', finalValue: 180, officialId: 'KW-2', startValue: 0, version: 3 },
    });
  });
});

describe('LeaseMeterReadingsDialog', () => {
  const lease = { id: 3, startDate: '2019-04-01', endDate: '2026-06-30' } as LeaseResponse;

  it('suggests move-out on the end date and sends only entered values', async () => {
    const api = { invoke: vi.fn().mockResolvedValue([]) };
    const { form, click } = await dialog(
      LeaseMeterReadingsDialog,
      { lease, meters: [meter({}), meter({ id: 2, officialId: 'WW-1' })] },
      api,
    );

    expect(form.value.reason).toBe('MOVE_OUT');
    expect(form.value.readingDate).toBe('2026-06-30');
    (form.get('values') as FormArray).at(0).setValue(180.5);
    await click('lease-readings-save');

    expect(api.invoke).toHaveBeenCalledWith(recordLeaseMeterReadings, {
      leaseId: 3,
      body: {
        readingDate: '2026-06-30',
        reason: 'MOVE_OUT',
        readings: [{ meterId: 1, value: 180.5 }],
      },
    });
  });

  it('switches to the start date for move-in and needs at least one value', async () => {
    const api = { invoke: vi.fn() };
    const { form, click, element } = await dialog(
      LeaseMeterReadingsDialog,
      { lease, meters: [meter({})] },
      api,
    );

    form.controls['reason'].setValue('MOVE_IN');
    expect(form.value.readingDate).toBe('2019-04-01');
    await click('lease-readings-save');

    expect(api.invoke).not.toHaveBeenCalled();
    expect(element.textContent).toContain('Enter at least one reading.');
  });
});
