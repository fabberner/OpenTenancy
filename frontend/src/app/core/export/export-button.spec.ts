import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';

import { translocoTesting } from '../../../testing/transloco-testing';
import { SaveFeedback } from '../forms/save-feedback.service';
import { ExportButton, exportFileName } from './export-button';

describe('ExportButton (requirement 069)', () => {
  it('names the file after the content and the day', () => {
    expect(exportFileName('rent-roll', 'XLSX', new Date('2026-11-28T10:00:00Z'))).toBe(
      'rent-roll_2026-11-28.xlsx',
    );
    expect(exportFileName('leases', 'CSV', new Date('2026-11-28T10:00:00Z'))).toBe(
      'leases_2026-11-28.csv',
    );
  });

  it('loads the chosen format in the UI language', async () => {
    const exporter = vi.fn().mockResolvedValue(new Blob(['x']));
    await TestBed.configureTestingModule({
      imports: [ExportButton, translocoTesting()],
      providers: [
        { provide: SaveFeedback, useValue: { failed: vi.fn() } },
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(ExportButton);
    fixture.componentRef.setInput('exporter', exporter);
    fixture.componentRef.setInput('fileName', 'leases');
    await fixture.whenStable();
    const created = vi.spyOn(URL, 'createObjectURL').mockReturnValue('blob:x');

    (fixture.nativeElement.querySelector('[data-testid="export"]') as HTMLElement).click();
    await fixture.whenStable();
    (document.querySelector('[data-testid="export-csv"]') as HTMLElement).click();
    await fixture.whenStable();

    expect(exporter).toHaveBeenCalledWith('CSV', 'en');
    expect(created).toHaveBeenCalled();
    created.mockRestore();
  });
});
