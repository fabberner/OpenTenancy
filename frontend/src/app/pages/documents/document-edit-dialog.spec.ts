import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';

import { Api, DocumentResponse, updateDocument } from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { DocumentEditDialog } from './document-edit-dialog';

describe('DocumentEditDialog', () => {
  const feedback = { saved: vi.fn(), failed: vi.fn() };
  const close = vi.fn();
  let api: { invoke: ReturnType<typeof vi.fn> };

  async function render(document: DocumentResponse) {
    close.mockReset();
    api = { invoke: vi.fn(() => Promise.resolve(document)) };
    await TestBed.configureTestingModule({
      imports: [DocumentEditDialog, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: SaveFeedback, useValue: feedback },
        { provide: MatDialogRef, useValue: { close } },
        { provide: MAT_DIALOG_DATA, useValue: document },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(DocumentEditDialog);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    const type = (testId: string, value: string) => {
      const input = byTestId(testId) as HTMLInputElement;
      input.value = value;
      input.dispatchEvent(new Event('input'));
      input.dispatchEvent(new Event('blur'));
    };
    const save = async () => {
      byTestId('document-edit-save')!.click();
      await fixture.whenStable();
    };
    return { fixture, byTestId, type, save };
  }

  const base: DocumentResponse = {
    id: 5,
    propertyId: 7,
    fileName: 'Rechnung.pdf',
    mimeType: 'application/pdf',
    sizeBytes: 100,
    category: 'BILL',
    retained: false,
    portalVisible: false,
    portalAudience: 'NONE',
    createdAt: '2026-11-18T09:15:00Z',
    eInvoice: false,
    version: 3,
  };

  it('saves category, description and retention with the version', async () => {
    const { type, save } = await render(base);

    type('document-edit-description', ' Heizung 2026 ');
    type('document-edit-retention', '2036-12-31');
    await save();

    expect(api.invoke).toHaveBeenCalledWith(updateDocument, {
      id: 5,
      body: {
        category: 'BILL',
        description: 'Heizung 2026',
        retentionUntil: '2036-12-31',
        version: 3,
      },
    });
    expect(close).toHaveBeenCalled();
  });

  it('does not allow shortening a running retention', async () => {
    const { type, save, byTestId } = await render({
      ...base,
      retained: true,
      retentionUntil: '2036-12-31',
    });

    type('document-edit-retention', '2030-01-01');
    await save();

    expect(api.invoke).not.toHaveBeenCalled();
    expect(byTestId('document-edit-retention-error')?.textContent).toContain('cannot be shortened');
  });
});
