import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';

import { Api, getLease, listProperties, listUnits } from '../../api';
import { translocoTesting } from '../../../testing/transloco-testing';
import { DropFilesDialog } from './drop-files-dialog';

describe('DropFilesDialog', () => {
  async function render(files: File[], context: object) {
    const close = vi.fn();
    const api = {
      invoke: vi.fn((fn: unknown) =>
        Promise.resolve(
          fn === listProperties
            ? { items: [{ id: 7, name: 'Lindenhof' }] }
            : fn === listUnits
              ? [{ id: 3, name: 'WE 01' }]
              : fn === getLease
                ? { id: 12, reference: 'M-000012' }
                : {},
        ),
      ),
    };
    await TestBed.configureTestingModule({
      imports: [DropFilesDialog, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: MatDialogRef, useValue: { close } },
        { provide: MAT_DIALOG_DATA, useValue: { files, context } },
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(DropFilesDialog);
    await fixture.whenStable();
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    return { fixture, byTestId, close };
  }

  it('files a document with the property of the page and offers a bill for one file', async () => {
    const { fixture, byTestId, close } = await render([new File(['%PDF'], 'Rechnung.pdf')], {
      propertyId: 7,
    });
    fixture.detectChanges();
    expect(byTestId('drop-imports')).toBeNull();
    expect(byTestId('drop-bill')).not.toBeNull();
    byTestId('drop-file')?.click();
    expect(close).toHaveBeenCalledWith({
      kind: 'document',
      owner: { kind: 'property', propertyId: 7, units: [{ id: 3, label: 'WE 01' }] },
    });
  });

  it('files with the lease of the page', async () => {
    const { byTestId, close } = await render([new File(['%PDF'], 'Protokoll.pdf')], {
      leaseId: 12,
    });
    byTestId('drop-file')?.click();
    expect(close).toHaveBeenCalledWith({ kind: 'document', owner: { kind: 'lease', leaseId: 12 } });
  });

  it('offers the imports for a table', async () => {
    const { byTestId, close } = await render([new File(['x'], 'Liegenschaft.xlsx')], {});
    byTestId('drop-workbook')?.click();
    expect(close).toHaveBeenCalledWith({ kind: 'workbook' });
  });
});
