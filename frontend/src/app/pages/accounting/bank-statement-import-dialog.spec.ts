import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';

import { Api, ManagedBankAccountResponse, importBankStatement } from '../../api';
import { translocoTesting } from '../../../testing/transloco-testing';
import {
  BankStatementImportData,
  BankStatementImportDialog,
  accountGroups,
  accountsFor,
} from './bank-statement-import-dialog';

const account = (id: number, propertyIds: number[]): ManagedBankAccountResponse => ({
  id,
  name: `Konto ${id}`,
  iban: 'DE02120300000000202051',
  propertyIds,
  version: 0,
});

describe('BankStatementImportDialog', () => {
  const forA = account(1, [10]);
  const forB = account(2, [20]);
  const forAll = account(3, []);

  it('offers for a property its accounts and those for all properties (requirement 115)', () => {
    expect(accountsFor([forA, forB, forAll], 10)).toEqual([forA, forAll]);
    expect(accountsFor([forA, forB, forAll], undefined)).toEqual([forA, forB, forAll]);
  });

  const properties = [
    { id: 20, name: 'Gartenstraße 3' },
    { id: 10, name: 'Lindenhof' },
  ];

  it('groups all accounts by property, sorted by name, with a last group for all properties', () => {
    const forBoth = account(4, [10, 20]);

    const groups = accountGroups([forA, forB, forAll, forBoth], properties)!;

    expect(groups.map((g) => g.name)).toEqual(['Gartenstraße 3', 'Lindenhof', null]);
    expect(groups[0].accounts).toEqual([forB, forBoth]);
    expect(groups[1].accounts).toEqual([forA, forBoth]);
    expect(groups[2].accounts).toEqual([forAll]);
  });

  it('leaves out empty groups and falls back to the plain list for unknown properties', () => {
    expect(accountGroups([forA], properties)!.map((g) => g.key)).toEqual(['10']);
    expect(accountGroups([forA, account(5, [99])], properties)).toBeNull();
  });

  async function render(data: BankStatementImportData) {
    const api = {
      invoke: vi.fn(() => Promise.resolve({ id: 1, read: 3, allocated: 1, open: 1, skipped: 1 })),
    };
    const close = vi.fn();
    await TestBed.configureTestingModule({
      imports: [BankStatementImportDialog, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: MAT_DIALOG_DATA, useValue: data },
        { provide: MatDialogRef, useValue: { close } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(BankStatementImportDialog);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    return { fixture, api, close, byTestId };
  }

  it('imports into the only account of the property and closes with the result', async () => {
    const { fixture, api, close, byTestId } = await render({
      accounts: [forA, forB],
      propertyId: 10,
    });

    const file = new File(['<Document/>'], 'auszug.xml', { type: 'text/xml' });
    const input = byTestId('import-file') as HTMLInputElement;
    Object.defineProperty(input, 'files', { value: [file] });
    input.dispatchEvent(new Event('change'));
    await fixture.whenStable();
    byTestId('import-run')!.click();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(importBankStatement, { id: 1, body: { file } });
    expect(byTestId('import-result')?.textContent).toContain('1 allocated automatically');
    byTestId('import-close')!.click();
    expect(close).toHaveBeenCalledWith(true);
  });

  async function openAccounts(fixture: { whenStable(): Promise<unknown> }, element: HTMLElement) {
    element
      .querySelector<HTMLElement>('[data-testid="import-account"] .mat-mdc-select-trigger')!
      .click();
    await fixture.whenStable();
    return document.querySelector<HTMLElement>('.cdk-overlay-container')!;
  }

  it('shows the accounts grouped by property with "All properties"', async () => {
    const forBoth = account(4, [10, 20]);
    const { fixture } = await render({ accounts: [forA, forB, forAll, forBoth], properties });

    const overlay = await openAccounts(fixture, fixture.nativeElement as HTMLElement);

    const labels = [...overlay.querySelectorAll('mat-optgroup')].map((g) =>
      g.querySelector('.mat-mdc-optgroup-label')?.textContent?.trim(),
    );
    expect(labels).toEqual(['Gartenstraße 3', 'Lindenhof', 'For all properties']);
    expect(overlay.querySelector('[data-testid="import-account-20-4"]')).not.toBeNull();
    expect(overlay.querySelector('[data-testid="import-account-10-4"]')).not.toBeNull();
    expect(overlay.querySelector('[data-testid="import-account-all-3"]')).not.toBeNull();
  });

  it('keeps the plain list with a property chosen', async () => {
    const { fixture } = await render({
      accounts: [forA, forB, forAll],
      propertyId: 10,
      properties,
    });

    const overlay = await openAccounts(fixture, fixture.nativeElement as HTMLElement);

    expect(overlay.querySelectorAll('mat-optgroup')).toHaveLength(0);
    expect(overlay.querySelector('[data-testid="import-account-1"]')).not.toBeNull();
    expect(overlay.querySelector('[data-testid="import-account-3"]')?.textContent).toContain(
      'for all properties',
    );
    expect(overlay.querySelector('[data-testid="import-account-2"]')).toBeNull();
  });

  it('says when no account is used for the property', async () => {
    const { byTestId } = await render({ accounts: [forB], propertyId: 10 });

    expect(byTestId('import-no-account')).not.toBeNull();
    expect((byTestId('import-run') as HTMLButtonElement).disabled).toBe(true);
  });
});
