import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';

import { Api, checkPropertyWorkbook, importPropertyWorkbook } from '../../api';
import { translocoTesting } from '../../../testing/transloco-testing';
import { PropertyWorkbookDialog } from './property-workbook-dialog';

describe('PropertyWorkbookDialog', () => {
  const outcome = {
    properties: 1,
    buildings: 1,
    units: 2,
    created: { OWNERS: 1, TENANTS: 2, LEASES: 1 },
    problems: [{ sheet: 'LEASES', row: 3, column: 'UNITS', code: 'UnitExists' }],
    reused: [
      { sheet: 'OWNERS', row: 3, contactId: 5, name: 'Beispiel, Anna' },
      { sheet: 'LEASES', row: 2, contactId: 8, name: 'Schulz, Jonas' },
    ],
  };

  it('checks a dropped workbook, shows what it creates and the problems, then imports it', async () => {
    const api = { invoke: vi.fn().mockResolvedValue(outcome) };
    const close = vi.fn();
    const file = new File(['xlsx'], 'Liegenschaft.xlsx');
    await TestBed.configureTestingModule({
      imports: [PropertyWorkbookDialog, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: MatDialogRef, useValue: { close } },
        { provide: MAT_DIALOG_DATA, useValue: { file } },
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(PropertyWorkbookDialog);
    await fixture.whenStable();
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);

    expect(api.invoke).toHaveBeenCalledWith(checkPropertyWorkbook, { body: { file } });
    expect(element.textContent).toContain('1 properties with 2 units');
    expect(byTestId('workbook-problems')?.textContent).toContain('unit not found');
    // Requirement 222: the existing contacts the import uses, with sheet and row.
    expect(element.textContent).toContain('Existing contacts used (2)');
    const reused = Array.from(byTestId('workbook-reused')?.querySelectorAll('li') ?? []).map((li) =>
      li.textContent?.trim(),
    );
    expect(reused).toEqual(['Owners, row 3: Beispiel, Anna', 'Leases, row 2: Schulz, Jonas']);

    byTestId('workbook-run')?.click();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(api.invoke).toHaveBeenCalledWith(importPropertyWorkbook, { body: { file } });
    expect(byTestId('workbook-result')?.textContent).toContain('6 records imported');
    byTestId('workbook-close')?.click();
    expect(close).toHaveBeenCalledWith(true);
  });
});
