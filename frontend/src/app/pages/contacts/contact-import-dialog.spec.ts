import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MatDialogRef } from '@angular/material/dialog';

import {
  Api,
  ContactImportCheck,
  checkContactImport,
  importContacts,
  readContactImportColumns,
} from '../../api';
import { translocoTesting } from '../../../testing/transloco-testing';
import { ContactImportDialog } from './contact-import-dialog';

describe('ContactImportDialog', () => {
  const check: ContactImportCheck = {
    valid: 1,
    invalid: 1,
    duplicates: 1,
    rows: [
      { row: 2, name: 'Musterfrau, Erika', status: 'VALID', errors: [] },
      {
        row: 3,
        name: 'Kaputt, Max',
        status: 'INVALID',
        errors: [{ field: 'email', code: 'Email' }],
        values: ['Max', 'Kaputt', 'max@kaputt'],
      },
      { row: 4, name: 'Weber KG', status: 'DUPLICATE', errors: [], duplicateName: 'Weber KG' },
    ],
  };
  let api: { invoke: ReturnType<typeof vi.fn> };
  let close: ReturnType<typeof vi.fn>;

  beforeEach(() => {
    api = {
      invoke: vi.fn((fn: unknown) => {
        switch (fn) {
          case readContactImportColumns:
            return Promise.resolve({
              headers: ['Vorname', 'Nachname', 'E-Mail'],
              proposal: { FIRST_NAME: 0, LAST_NAME: 1, EMAIL: 2 },
              rowCount: 3,
            });
          case checkContactImport:
            return Promise.resolve(check);
          default:
            return Promise.resolve({ created: 2, skipped: 0, invalid: 1 });
        }
      }),
    };
    close = vi.fn();
    TestBed.configureTestingModule({
      imports: [ContactImportDialog, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: MatDialogRef, useValue: { close } },
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ],
    });
  });

  it('proposes the mapping, checks the rows and imports the valid rows and the chosen duplicates', async () => {
    const fixture = TestBed.createComponent(ContactImportDialog);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    const file = new File(['Vorname;Nachname;E-Mail\n'], 'contacts.csv', { type: 'text/csv' });

    const input = byTestId('import-file') as HTMLInputElement;
    Object.defineProperty(input, 'files', { value: [file] });
    input.dispatchEvent(new Event('change'));
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(readContactImportColumns, { body: { file } });
    expect(byTestId('import-map-LAST_NAME')?.textContent).toContain('Nachname');

    byTestId('import-check')!.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(checkContactImport, {
      body: { file, mapping: ['FIRST_NAME:0', 'LAST_NAME:1', 'EMAIL:2'] },
    });
    expect(byTestId('import-summary')?.textContent).toContain(
      '1 valid, 1 invalid, 1 possible duplicates',
    );
    expect(byTestId('import-row-3')?.textContent).toContain('Email: not a valid email address');

    byTestId('import-duplicate-4')!.querySelector('input')!.click();
    await fixture.whenStable();
    expect(byTestId('import-run')?.textContent).toContain('Import contacts (2)');
    byTestId('import-run')!.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(importContacts, {
      body: { file, mapping: ['FIRST_NAME:0', 'LAST_NAME:1', 'EMAIL:2'], importDuplicates: [4] },
    });
    expect(byTestId('import-result')?.textContent).toContain('2 contacts created');

    byTestId('import-close')!.click();
    expect(close).toHaveBeenCalledWith(true);
  });

  it('needs a name column before checking', async () => {
    const fixture = TestBed.createComponent(ContactImportDialog);
    await fixture.whenStable();
    const dialog = fixture.componentInstance as unknown as {
      step: { set(step: string): void };
      map(field: string, column: number | null): void;
    };
    dialog.step.set('mapping');
    dialog.map('EMAIL', 0);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;

    expect(element.querySelector('[data-testid="import-name-required"]')).not.toBeNull();
    expect(element.querySelector<HTMLButtonElement>('[data-testid="import-check"]')!.disabled).toBe(
      true,
    );
  });
});
