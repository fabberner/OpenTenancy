import { Type } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { FormGroup } from '@angular/forms';
import { MAT_DIALOG_DATA, MatDialog, MatDialogRef } from '@angular/material/dialog';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';

import {
  Api,
  ExternalSharesResponse,
  StatementRunResponse,
  acceptStatementPrepayment,
  advanceStatementRunStep,
  getStatementCompleteness,
  acknowledgeStatementCheck,
  calculateStatementRun,
  createStatementRun,
  finalizeStatementRun,
  getExternalShares,
  getStatement,
  getStatementRun,
  listMeters,
  listStatementRunCosts,
  listStatements,
  saveExternalShares,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { ExternalSharesTab } from './external-shares-tab';
import { StatementDialog } from './statement-dialog';
import { StatementRunDialog } from './statement-run-dialog';
import { StatementRunPage } from './statement-run-page';
import { MeterReadingsDialog } from '../meters/meter-readings-dialog';

const feedback = { saved: vi.fn(), failed: vi.fn() };
const run: StatementRunResponse = {
  id: 3,
  jurisdiction: 'DE',
  propertyId: 7,
  propertyName: 'Lindenhof',
  periodFrom: '2025-01-01',
  periodTo: '2025-12-31',
  status: 'DRAFT',
  calculatedAt: '2026-11-19T10:00:00Z',
  warnings: [
    {
      code: 'MISSING_EXTERNAL_SHARES',
      costTypeId: 4,
      costTypeName: 'Heizung',
      params: {},
      billIds: [],
    },
  ],
  statementCount: 2,
  deadline: '2026-12-31',
  version: 1,
  currentStep: 3,
};

async function setup<T>(component: Type<T>, providers: unknown[]) {
  await TestBed.configureTestingModule({
    imports: [component, translocoTesting()],
    providers: [
      provideRouter([]),
      { provide: SaveFeedback, useValue: feedback },
      { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ...(providers as never[]),
    ],
  }).compileComponents();
  const fixture = TestBed.createComponent(component);
  return fixture;
}

describe('StatementRunPage', () => {
  const dialog = { open: vi.fn() };
  let findings: unknown[] = [];
  let api: { invoke: ReturnType<typeof vi.fn> };

  async function render(completeness: unknown[] = []) {
    findings = completeness;
    dialog.open.mockReset();
    api = {
      invoke: vi.fn((fn: unknown) => {
        if (fn === getStatementRun) return Promise.resolve(run);
        if (fn === listStatementRunCosts)
          return Promise.resolve([
            {
              costTypeId: 1,
              costTypeName: 'Grundsteuer',
              allocationKey: 'AREA',
              unitScope: 'ALL',
              amount: 1200,
              laborCost: 0,
              bills: 1,
            },
          ]);
        if (fn === listStatements)
          return Promise.resolve([
            {
              id: 21,
              runId: 3,
              leaseId: 13,
              leaseReference: 'M-000013',
              tenantNames: ['Gamma, Test'],
              periodFrom: '2025-01-01',
              periodTo: '2025-06-30',
              totalCosts: 625.9,
              totalPrepayments: 360,
              balance: 265.9,
              laborCost: 0,
              billed: true,
              status: 'DRAFT',
              statementVersion: 1,
              version: 0,
            },
          ]);
        if (fn === getExternalShares)
          return Promise.resolve({ costTypes: [], occupancies: [], shares: [] });
        if (fn === getStatementCompleteness) return Promise.resolve(findings);
        if (fn === listMeters)
          return Promise.resolve([{ id: 77, officialId: 'WZ-03', place: 'WE 03', type: 'WATER' }]);
        return Promise.resolve(run);
      }),
    };
    const fixture = await setup(StatementRunPage, [
      { provide: Api, useValue: api },
      { provide: MatDialog, useValue: dialog },
      {
        provide: CurrentUserService,
        useValue: {
          canEditAccounting: () => true,
          canPrepareStatements: () => true,
          canApproveAccounting: () => true,
          canExportDatev: () => true,
          canEditMeterReadings: () => true,
          canDecideRequests: () => false,
        },
      },
    ]);
    fixture.componentRef.setInput('id', '3');
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    return { fixture, element, byTestId };
  }

  it('opens at the furthest step and shows the costs, the deadline and the steps', async () => {
    const { byTestId, element } = await render();

    expect(byTestId('run-title')?.textContent).toContain('Lindenhof');
    expect(element.textContent).toContain('31/12/2026');
    // Requirement 147: the run reached step 3 (costs and keys); steps 1 and 2 are done.
    expect(byTestId('flow-step-3')?.getAttribute('aria-current')).toBe('step');
    expect(byTestId('flow-step-1')?.dataset['state']).toBe('done');
    expect(byTestId('flow-step-2')?.dataset['state']).toBe('done');
    expect(byTestId('run-costs')?.textContent).toContain('Grundsteuer');
  });

  it('continues to the next step and remembers it', async () => {
    const { fixture, byTestId } = await render();

    byTestId('flow-next')!.click();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(advanceStatementRunStep, { id: 3, body: { step: 4 } });
    expect(byTestId('flow-step-4')?.getAttribute('aria-current')).toBe('step');
    expect(byTestId('run-calculate')).not.toBeNull();
  });

  it('blocks step 2 until an error is accepted with a note (requirement 148)', async () => {
    const error = {
      group: 'PERSONS',
      severity: 'ERROR',
      code: 'MISSING_PERSONS',
      leaseId: 13,
      leaseReference: 'M-000013',
      costTypeId: 4,
      costTypeName: 'Müll',
      params: {},
      billIds: [],
      subject: 'COMPLETENESS:MISSING_PERSONS:l13c4',
      blocking: true,
    };
    const { fixture, byTestId, element } = await render([error]);
    byTestId('flow-step-2')!.click();
    await fixture.whenStable();

    expect(byTestId('completeness-PERSONS')?.textContent).toContain('M-000013');
    expect(byTestId('completeness-blocking')).not.toBeNull();
    expect((byTestId('flow-next') as HTMLButtonElement).disabled).toBe(true);
    expect(
      element.querySelector('[data-testid="completeness-PERSONS"] a')?.getAttribute('href'),
    ).toBe('/leases/13');

    dialog.open.mockReturnValue({ afterClosed: () => of({ note: 'Vacant' }) });
    byTestId('finding-accept')!.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(acknowledgeStatementCheck, {
      id: 3,
      subject: 'COMPLETENESS:MISSING_PERSONS:l13c4',
      body: { note: 'Vacant' },
    });
  });

  it('names the meter and date of a missing reading and opens its readings (requirement 213)', async () => {
    const reading = {
      group: 'READINGS',
      severity: 'ERROR',
      code: 'READING_MISSING',
      unitId: 9,
      unitName: 'WE 03',
      params: { meterId: '77', meter: 'WZ-03', date: '2025-06-30', kind: 'CHANGE' },
      billIds: [],
      subject: 'COMPLETENESS:READING_MISSING:u9m77d2025-06-30',
      blocking: true,
    };
    const stock = {
      group: 'HEATING',
      severity: 'ERROR',
      code: 'FUEL_STOCK_MISSING',
      costTypeId: 4,
      params: {},
      billIds: [],
      subject: 'COMPLETENESS:FUEL_STOCK_MISSING:c4',
      blocking: true,
    };
    const { fixture, byTestId, element } = await render([reading, stock]);
    byTestId('flow-step-2')!.click();
    await fixture.whenStable();

    expect(byTestId('completeness-READINGS')?.textContent).toContain(
      'WE 03: meter WZ-03 has no reading within 7 days of 30/06/2025 (change of occupant)',
    );
    expect((byTestId('flow-next') as HTMLButtonElement).disabled).toBe(true);
    expect(byTestId('completeness-HEATING')?.textContent).toContain('Fuel stock');
    expect(
      element.querySelector('[data-testid="finding-open-heating"]')?.getAttribute('href'),
    ).toBe('/properties/7?tab=costs');

    dialog.open.mockReturnValue({ afterClosed: () => of(true) });
    byTestId('finding-record-reading')!.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(listMeters, { propertyId: 7 });
    expect(dialog.open).toHaveBeenCalledWith(MeterReadingsDialog, {
      data: {
        meter: expect.objectContaining({ id: 77 }),
        canRecord: true,
        readingDate: '2025-06-30',
      },
    });
    expect(api.invoke.mock.calls.filter(([fn]) => fn === getStatementCompleteness).length).toBe(2);
  });

  it('calculates in step 4 and finalizes in step 6 after confirmation', async () => {
    const { fixture, byTestId } = await render();
    dialog.open.mockReturnValue({ afterClosed: () => of(true) });

    byTestId('flow-step-4')!.click();
    await fixture.whenStable();
    byTestId('run-calculate')!.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(calculateStatementRun, { id: 3 });

    byTestId('flow-step-6')!.click();
    await fixture.whenStable();
    byTestId('run-finalize')!.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(finalizeStatementRun, {
      id: 3,
      body: { version: 1 },
    });
  });

  it('keeps the rows of the statements when the list reloads, so an open menu stays', async () => {
    const { fixture, element } = await render();
    element.querySelector<HTMLElement>('[data-testid="flow-step-6"]')!.click();
    await fixture.whenStable();
    const row = element.querySelector('[data-testid="statement-M-000013"]');
    expect(row).not.toBeNull();

    // A letter or a sending reloads the list with new objects of the same statements.
    (
      fixture.componentInstance as unknown as { statements: { reload(): void } }
    ).statements.reload();
    await fixture.whenStable();

    expect(api.invoke.mock.calls.filter(([fn]) => fn === listStatements).length).toBeGreaterThan(1);
    expect(element.querySelector('[data-testid="statement-M-000013"]')).toBe(row);
  });
});

describe('StatementRunDialog', () => {
  it('starts a run for the previous calendar year', async () => {
    const dialogRef = { close: vi.fn() };
    const api = { invoke: vi.fn().mockResolvedValue({ id: 9 }) };
    const fixture = await setup(StatementRunDialog, [
      { provide: Api, useValue: api },
      { provide: MatDialogRef, useValue: dialogRef },
      { provide: MAT_DIALOG_DATA, useValue: { properties: [{ id: 7, name: 'Lindenhof' }] } },
    ]);
    await fixture.whenStable();
    const year = new Date().getFullYear() - 1;

    (fixture.nativeElement as HTMLElement)
      .querySelector<HTMLElement>('[data-testid="run-save"]')!
      .click();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(createStatementRun, {
      body: { propertyId: 7, periodFrom: `${year}-01-01`, periodTo: `${year}-12-31` },
    });
    expect(dialogRef.close).toHaveBeenCalledWith({ id: 9 });
  });
});

describe('ExternalSharesTab', () => {
  const view: ExternalSharesResponse = {
    costTypes: [{ id: 4, name: 'Heizung', billTotal: 4000, externalTotal: 4000, entered: 1250.4 }],
    occupancies: [
      {
        unitId: 1,
        unitName: 'A',
        leaseId: 11,
        leaseReference: 'M-000011',
        tenantNames: ['Alpha'],
        periodFrom: '2025-01-01',
        periodTo: '2025-12-31',
      },
      { unitId: 3, unitName: 'C', periodFrom: '2025-07-01', periodTo: '2025-12-31' },
    ],
    shares: [
      {
        unitId: 1,
        leaseId: 11,
        periodFrom: '2025-01-01',
        periodTo: '2025-12-31',
        costTypeId: 4,
        amount: 1250.4,
      },
    ],
  };

  it('prefills the saved amounts, shows the difference and saves all rows', async () => {
    const api = {
      invoke: vi.fn((fn: unknown) =>
        fn === getExternalShares ? Promise.resolve(view) : Promise.resolve(view),
      ),
    };
    const fixture = await setup(ExternalSharesTab, [{ provide: Api, useValue: api }]);
    fixture.componentRef.setInput('runId', 3);
    fixture.componentRef.setInput('editable', true);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const input = (id: string) => element.querySelector<HTMLInputElement>(`[data-testid="${id}"]`)!;

    expect(input('external-amount-0-4').value).toBe('1250.4');
    expect(element.textContent).toContain('Difference');
    input('external-amount-1-4').value = '366.75';
    input('external-amount-1-4').dispatchEvent(new Event('input'));
    input('external-save').click();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(saveExternalShares, {
      id: 3,
      body: {
        totals: [{ costTypeId: 4, amount: 4000 }],
        shares: [
          {
            unitId: 1,
            leaseId: 11,
            periodFrom: '2025-01-01',
            periodTo: '2025-12-31',
            costTypeId: 4,
            amount: 1250.4,
          },
          {
            unitId: 3,
            periodFrom: '2025-07-01',
            periodTo: '2025-12-31',
            costTypeId: 4,
            amount: 366.75,
          },
        ],
      },
    });
  });

  it('is read-only for final runs', async () => {
    const api = { invoke: vi.fn().mockResolvedValue(view) };
    const fixture = await setup(ExternalSharesTab, [{ provide: Api, useValue: api }]);
    fixture.componentRef.setInput('runId', 3);
    fixture.componentRef.setInput('editable', false);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;

    expect(element.querySelector('[data-testid="external-save"]')).toBeNull();
    expect(
      element.querySelector<HTMLInputElement>('[data-testid="external-amount-0-4"]')!.disabled,
    ).toBe(true);
  });
});

describe('StatementDialog', () => {
  it('shows lines and balance and accepts a new prepayment', async () => {
    const api = {
      invoke: vi.fn((fn: unknown) =>
        fn === getStatement
          ? Promise.resolve({
              statement: {
                id: 21,
                runId: 3,
                leaseId: 11,
                tenantNames: ['Alpha'],
                periodFrom: '2025-01-01',
                periodTo: '2025-12-31',
                totalCosts: 1910.4,
                totalPrepayments: 1200,
                balance: 710.4,
                laborCost: 0,
                proposedPrepayment: 160,
                billed: true,
                status: 'DRAFT',
                statementVersion: 1,
                version: 0,
              },
              lines: [
                {
                  costTypeId: 1,
                  costTypeName: 'Grundsteuer',
                  allocationKey: 'AREA',
                  totalAmount: 1200,
                  totalBasis: 73000,
                  basis: 21900,
                  days: 365,
                  amount: 360,
                  laborCost: 0,
                },
              ],
            })
          : Promise.resolve({}),
      ),
    };
    const fixture = await setup(StatementDialog, [
      { provide: Api, useValue: api },
      { provide: MatDialogRef, useValue: { close: vi.fn() } },
      { provide: MAT_DIALOG_DATA, useValue: { statementId: 21, canEdit: true } },
    ]);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;

    expect(element.querySelector('[data-testid="statement-lines"]')?.textContent).toContain(
      '€360.00',
    );
    expect(element.querySelector('[data-testid="statement-balance"]')?.textContent).toContain(
      '€710.40',
    );
    const form = fixture.componentInstance as unknown as {
      prepayment: FormGroup['controls'][string];
    };
    expect(form.prepayment.value).toBe(160);
    form.prepayment.setValue(170);
    element.querySelector<HTMLElement>('[data-testid="statement-prepayment-save"]')!.click();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(acceptStatementPrepayment, {
      id: 21,
      body: { amount: 170, version: 0 },
    });
  });
});
