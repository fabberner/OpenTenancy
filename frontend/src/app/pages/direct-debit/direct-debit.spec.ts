import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MAT_DIALOG_DATA, MatDialog, MatDialogRef } from '@angular/material/dialog';
import { provideRouter } from '@angular/router';

import {
  Api,
  DirectDebitRunResponse,
  SepaMandateResponse,
  createDirectDebitFile,
  createDirectDebitRun,
  createMandate,
  getCreditorId,
  getDirectDebitRun,
  listDirectDebitRuns,
  listLeaseMandates,
  listManagedBankAccounts,
  sendDirectDebitPreNotifications,
  updateMandate,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { DirectDebitPage } from './direct-debit-page';
import { SepaMandateDialog } from './sepa-mandate-dialog';
import { SepaMandatesSection, returnReason } from './sepa-mandates-section';
import { isDisabled } from '../../../testing/disabled';

const run: DirectDebitRunResponse = {
  id: 7,
  bankAccountId: 2,
  bankAccountName: 'Mietkonto',
  month: '2027-01-01',
  collectionDate: '2027-01-04',
  status: 'DRAFT',
  lineCount: 1,
  total: 1095,
  returned: 0,
  version: 0,
  lines: [
    {
      id: 11,
      mandateId: 5,
      leaseId: 9,
      debtorName: 'Jonas Schulz',
      mandateReference: 'MV-0001-01',
      amount: 1095,
      included: true,
      sequenceType: 'FRST',
      status: 'PLANNED',
      notifyNeeded: true,
      version: 0,
    },
  ],
};
const mandate: SepaMandateResponse = {
  id: 5,
  leaseId: 9,
  debtorName: 'Jonas Schulz',
  iban: 'DE89370400440532013000',
  reference: 'MV-0001-01',
  signedOn: '2026-12-01',
  status: 'SUSPENDED',
  lastReturnReason: 'MD06',
  version: 1,
};
const can = (value: boolean) => () => value;
const user = {
  canEditAccounting: can(true),
  canEditAccountingSettings: can(true),
  canReadFinances: can(true),
  canEditMasterData: () => false,
  canExportDatev: can(true),
};

describe('Direct debit', () => {
  const feedback = { saved: vi.fn(), failed: vi.fn() };

  it('labels return reasons with code and text, unknown codes by code', () => {
    const t = (key: string, params?: object) =>
      key === 'directDebit.reasons.MD06'
        ? 'Disputed'
        : key === 'directDebit.reasonUnknown'
          ? `Reason ${(params as { code: string }).code}`
          : key;
    expect(returnReason('MD06', t)).toBe('MD06 – Disputed');
    expect(returnReason('ZZ99', t)).toBe('Reason ZZ99');
  });

  async function renderPage(creditorId?: string) {
    const api = {
      invoke: vi.fn((fn: unknown) =>
        Promise.resolve(
          fn === listDirectDebitRuns
            ? { items: [run], totalItems: 1, page: 0, size: 50 }
            : fn === listManagedBankAccounts
              ? [
                  {
                    id: 2,
                    name: 'Mietkonto',
                    iban: 'DE02120300000000202051',
                    propertyIds: [],
                    version: 0,
                  },
                ]
              : fn === getCreditorId
                ? { creditorId, accounts: [{ bankAccountId: 2, name: 'Mietkonto' }] }
                : fn === getDirectDebitRun || fn === createDirectDebitRun
                  ? run
                  : fn === sendDirectDebitPreNotifications
                    ? { withoutEmail: [11] }
                    : fn === createDirectDebitFile
                      ? new Blob(['<xml/>'])
                      : undefined,
        ),
      ),
    };
    await TestBed.configureTestingModule({
      imports: [DirectDebitPage, translocoTesting()],
      providers: [
        provideRouter([]),
        { provide: Api, useValue: api },
        { provide: SaveFeedback, useValue: feedback },
        { provide: CurrentUserService, useValue: user },
        { provide: MatDialog, useValue: { open: vi.fn() } },
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(DirectDebitPage);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    return { fixture, api, element };
  }

  it('blocks new runs without a creditor identifier', async () => {
    const { element } = await renderPage(undefined);
    expect(element.querySelector('[data-testid="creditor-missing"]')).not.toBeNull();
    expect(isDisabled(element.querySelector('[data-testid="run-add"]'))).toBe(true);
  });

  it('opens a run, shows its lines and sends pre-notifications', async () => {
    const { fixture, api, element } = await renderPage('DE98ZZZ09999999999');
    expect(element.querySelector('[data-testid="creditor-missing"]')).toBeNull();
    (element.querySelector('[data-testid="run-7"]') as HTMLButtonElement).click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(getDirectDebitRun, { id: 7 });
    const line = element.querySelector('[data-testid="run-line-11"]')!;
    expect(line.textContent).toContain('Jonas Schulz');
    expect(line.querySelector('[data-testid="line-notify-needed"]')).not.toBeNull();

    (element.querySelector('[data-testid="run-pre-notify"]') as HTMLButtonElement).click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(sendDirectDebitPreNotifications, { id: 7 });

    (element.querySelector('[data-testid="run-create-file"]') as HTMLButtonElement).click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(createDirectDebitFile, { id: 7 });
  });

  it('creates a run for the month of the picker', async () => {
    const { fixture, api } = await renderPage('DE98ZZZ09999999999');
    const page = fixture.componentInstance as unknown as {
      month: { set(v: string): void };
      collectionDate: { set(v: string): void };
      create(): Promise<void>;
    };
    page.month.set('2027-01-01');
    page.collectionDate.set('2027-01-04');
    await page.create();
    expect(api.invoke).toHaveBeenCalledWith(createDirectDebitRun, {
      body: {
        bankAccountId: 2,
        month: '2027-01',
        collectionDate: '2027-01-04',
        withStatements: false,
      },
    });
  });

  it('lists mandates with status and return reason', async () => {
    const api = { invoke: vi.fn(() => Promise.resolve([mandate])) };
    await TestBed.configureTestingModule({
      imports: [SepaMandatesSection, translocoTesting()],
      providers: [
        provideRouter([]),
        { provide: Api, useValue: api },
        { provide: SaveFeedback, useValue: feedback },
        { provide: MatDialog, useValue: { open: vi.fn() } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(SepaMandatesSection);
    fixture.componentRef.setInput('leaseId', 9);
    fixture.componentRef.setInput('canEdit', true);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    expect(api.invoke).toHaveBeenCalledWith(listLeaseMandates, { leaseId: 9 });
    expect(element.textContent).toContain('MV-0001-01');
    expect(element.textContent).toContain('DE89 3704 0044 0532 0130 00');
    expect(element.querySelector('[data-testid="mandate-return"]')?.textContent).toContain('MD06');
  });

  async function renderDialog(data: object) {
    const api = { invoke: vi.fn(() => Promise.resolve(mandate)) };
    const close = vi.fn();
    await TestBed.configureTestingModule({
      imports: [SepaMandateDialog, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: SaveFeedback, useValue: feedback },
        { provide: MatDialogRef, useValue: { close } },
        { provide: MAT_DIALOG_DATA, useValue: data },
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(SepaMandateDialog);
    await fixture.whenStable();
    const dialog = fixture.componentInstance as unknown as {
      form: { patchValue(v: object): void; invalid: boolean };
      save(): Promise<void>;
    };
    return { api, close, dialog };
  }

  it('creates a mandate with normalized IBAN and rejects a wrong check digit', async () => {
    const { api, close, dialog } = await renderDialog({ leaseId: 9, debtorName: 'Jonas Schulz' });
    dialog.form.patchValue({ iban: 'DE89 3704 0044 0532 0130 01' });
    await dialog.save();
    expect(api.invoke).not.toHaveBeenCalled();

    dialog.form.patchValue({ iban: 'de89 3704 0044 0532 0130 00', bic: 'cobadeffxxx' });
    await dialog.save();
    expect(api.invoke).toHaveBeenCalledWith(createMandate, {
      body: {
        debtorName: 'Jonas Schulz',
        iban: 'DE89370400440532013000',
        bic: 'COBADEFFXXX',
        leaseId: 9,
      },
    });
    expect(close).toHaveBeenCalledWith(mandate);
  });

  it('updates a mandate with its version', async () => {
    const { api, dialog } = await renderDialog({ mandate });
    await dialog.save();
    expect(api.invoke).toHaveBeenCalledWith(updateMandate, {
      id: 5,
      body: {
        debtorName: 'Jonas Schulz',
        iban: 'DE89370400440532013000',
        signedOn: '2026-12-01',
        version: 1,
      },
    });
  });
});
