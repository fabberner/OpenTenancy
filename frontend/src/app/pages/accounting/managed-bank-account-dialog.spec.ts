import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';

import {
  Api,
  CsvPreviewResponse,
  createManagedBankAccount,
  listProperties,
  previewCsvStatement,
} from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { ManagedBankAccountDialog } from './managed-bank-account-dialog';

describe('ManagedBankAccountDialog', () => {
  const feedback = { saved: vi.fn(), failed: vi.fn() };
  const close = vi.fn();
  let api: { invoke: ReturnType<typeof vi.fn> };

  beforeEach(async () => {
    api = {
      invoke: vi.fn((fn: unknown) =>
        fn === listProperties
          ? Promise.resolve({ items: [], page: 0, size: 100, totalItems: 0 })
          : Promise.resolve({ id: 1 }),
      ),
    };
    await TestBed.configureTestingModule({
      imports: [ManagedBankAccountDialog, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: SaveFeedback, useValue: feedback },
        { provide: MatDialogRef, useValue: { close } },
        { provide: MAT_DIALOG_DATA, useValue: undefined },
      ],
    }).compileComponents();
  });

  it('records an account with the savings bank CSV format', async () => {
    const fixture = TestBed.createComponent(ManagedBankAccountDialog);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    const type = (id: string, value: string) => {
      const input = byTestId(id) as HTMLInputElement;
      input.value = value;
      input.dispatchEvent(new Event('input'));
    };

    type('account-name', 'Mietkonto');
    type('account-iban', 'DE02 1203 0000 0000 2020 51');
    byTestId('account-csv')!.querySelector('input')!.click();
    await fixture.whenStable();
    byTestId('account-csv-preset')!.click();
    await fixture.whenStable();
    byTestId('account-save')!.click();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(createManagedBankAccount, {
      body: {
        name: 'Mietkonto',
        iban: 'DE02 1203 0000 0000 2020 51',
        propertyIds: [],
        csvMapping: {
          delimiter: ';',
          encoding: 'ISO-8859-1',
          dateFormat: 'dd.MM.yy',
          decimalSeparator: ',',
          bookingDateColumn: 'Buchungstag',
          valueDateColumn: 'Valutadatum',
          amountColumn: 'Betrag',
          counterpartyNameColumn: 'Beguenstigter/Zahlungspflichtiger',
          counterpartyIbanColumn: 'Kontonummer/IBAN',
          purposeColumn: 'Verwendungszweck',
        },
      },
    });
  });

  it('tests the mapping with a file and names the columns not found (requirement 214, L19)', async () => {
    const preview: CsvPreviewResponse = {
      columns: ['Buchungstag', 'Valutadatum', 'Betrag', 'Verwendungszweck'],
      missingColumns: ['Beguenstigter/Zahlungspflichtiger', 'Kontonummer/IBAN'],
      rows: [
        { line: 2, bookingDate: '2026-11-03', amount: 950, direction: 'IN', purpose: 'Miete' },
        { line: 3, amount: 89.9, direction: 'OUT', purpose: 'Rechnung', error: 'InvalidDate' },
      ],
    };
    api.invoke.mockImplementation((fn: unknown) =>
      fn === listProperties
        ? Promise.resolve({ items: [], page: 0, size: 100, totalItems: 0 })
        : fn === previewCsvStatement
          ? Promise.resolve(preview)
          : Promise.resolve({ id: 1 }),
    );
    const fixture = TestBed.createComponent(ManagedBankAccountDialog);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    byTestId('account-csv')!.querySelector('input')!.click();
    await fixture.whenStable();
    byTestId('account-csv-preset')!.click();
    await fixture.whenStable();

    const file = new File(['Buchungstag;Betrag'], 'umsaetze.csv', { type: 'text/csv' });
    const input = byTestId('account-preview-file') as HTMLInputElement;
    Object.defineProperty(input, 'files', { value: [file], configurable: true });
    input.dispatchEvent(new Event('change'));
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(previewCsvStatement, {
      body: {
        file,
        mapping: expect.objectContaining({
          bookingDateColumn: 'Buchungstag',
          amountColumn: 'Betrag',
        }),
      },
    });
    expect(byTestId('account-preview-missing')!.textContent).toContain(
      'Columns not found: Beguenstigter/Zahlungspflichtiger, Kontonummer/IBAN. Columns in the file: Buchungstag, Valutadatum, Betrag, Verwendungszweck',
    );
    const rows = byTestId('account-preview-rows')!.querySelectorAll('tbody tr');
    expect(rows).toHaveLength(2);
    expect(rows[0].textContent).toContain('+€950.00');
    expect(rows[1].textContent).toContain('Row 3: the date does not match the date format.');
    expect(rows[1].textContent).toContain('−€89.90');

    // Test again with a changed mapping: the same file, the new column name.
    const amount = byTestId('account-amountColumn') as HTMLInputElement;
    amount.value = 'Umsatz';
    amount.dispatchEvent(new Event('input'));
    byTestId('account-preview-again')!.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenLastCalledWith(previewCsvStatement, {
      body: { file, mapping: expect.objectContaining({ amountColumn: 'Umsatz' }) },
    });
    expect(api.invoke).not.toHaveBeenCalledWith(createManagedBankAccount, expect.anything());
  });
});
