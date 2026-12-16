import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { provideRouter } from '@angular/router';

import {
  Api,
  PaperlessExportPreviewResponse,
  createPaperlessBulkExport,
  createPaperlessExport,
  listProperties,
  previewPaperlessBulkExport,
  previewPaperlessExport,
} from '../../api';
import { translocoTesting } from '../../../testing/transloco-testing';
import { PaperlessExportDialog, PaperlessExportDialogData } from './paperless-export-dialog';

const STARTED = {
  id: 3,
  bulk: false,
  total: 3,
  open: 2,
  sent: 0,
  failed: 0,
  skipped: 1,
  failures: [],
};

describe('PaperlessExportDialog', () => {
  async function render(data: PaperlessExportDialogData, preview: PaperlessExportPreviewResponse) {
    const api = {
      invoke: vi.fn((fn: unknown) => {
        if (fn === listProperties) {
          return Promise.resolve({ items: [{ id: 7, name: 'Lindenhof' }], totalItems: 1 });
        }
        if (fn === previewPaperlessExport || fn === previewPaperlessBulkExport) {
          return Promise.resolve(preview);
        }
        return Promise.resolve(STARTED);
      }),
    };
    const close = vi.fn();
    TestBed.configureTestingModule({
      imports: [PaperlessExportDialog, translocoTesting()],
      providers: [
        provideRouter([]),
        { provide: Api, useValue: api },
        { provide: MAT_DIALOG_DATA, useValue: data },
        { provide: MatDialogRef, useValue: { close } },
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ],
    });
    const fixture = TestBed.createComponent(PaperlessExportDialog);
    await fixture.whenStable();
    await new Promise((resolve) => setTimeout(resolve, 250));
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    return { fixture, api, close, byTestId };
  }

  it('names what is sent and skipped and warns about personal data, but sends anyway', async () => {
    const { fixture, api, close, byTestId } = await render(
      { documentIds: [1, 2, 3] },
      { total: 3, toSend: 2, personalData: 1, skipped: { IN_PAPERLESS: 1 } },
    );

    expect(api.invoke).toHaveBeenCalledWith(previewPaperlessExport, {
      body: { documentIds: [1, 2, 3] },
    });
    expect(byTestId('paperless-export-count')?.textContent).toContain('2 of 3 documents');
    expect(byTestId('paperless-export-skipped')?.textContent).toContain('1 already in Paperless');
    expect(byTestId('paperless-export-personal')?.textContent).toContain('personal data');

    byTestId('paperless-export-confirm')?.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(createPaperlessExport, {
      body: { documentIds: [1, 2, 3] },
    });
    expect(close).toHaveBeenCalledWith(STARTED);
  });

  it('cannot send when nothing is left to send', async () => {
    const { byTestId } = await render(
      { documentIds: [1] },
      { total: 1, toSend: 0, personalData: 0, skipped: { PICTURE: 1 } },
    );

    expect((byTestId('paperless-export-confirm') as HTMLButtonElement).disabled).toBe(true);
    expect(byTestId('paperless-export-personal')).toBeNull();
  });

  it('sends a bulk export with the filters of the administrator', async () => {
    const { fixture, api, byTestId } = await render(
      { bulk: true },
      { total: 5, toSend: 5, personalData: 0, skipped: {} },
    );
    expect(api.invoke).toHaveBeenCalledWith(previewPaperlessBulkExport, { body: {} });

    byTestId('paperless-export-confirm')?.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(createPaperlessBulkExport, { body: {} });
  });
});
