import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MatDialog } from '@angular/material/dialog';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';

import {
  Api,
  downloadExport,
  getExportSchedule,
  listTransfers,
  requestExport,
  requestImport,
} from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { TransferSection } from './transfer-section';

describe('TransferSection', () => {
  /** `answers`: what the dialogs close with, one after another (true: confirmed; a text: the password). */
  async function render(importPossible: boolean, answers: unknown[] = []) {
    const api = {
      invoke: vi.fn((fn: unknown) =>
        Promise.resolve(
          fn === listTransfers
            ? {
                importPossible,
                transfers: [
                  {
                    id: 3,
                    kind: 'EXPORT',
                    status: 'DONE',
                    counts: { property: 2, unit: 5, 'document.missing': 4 },
                    createdAt: '2026-12-03T10:00:00Z',
                    expiresAt: '2026-12-04T10:00:00Z',
                    downloadable: true,
                  },
                  {
                    id: 4,
                    kind: 'IMPORT',
                    status: 'DONE',
                    counts: {
                      property: 2,
                      document: 3,
                      'document.skipped': 1,
                      'lease.skipped': 2,
                      'charge.skipped': 5,
                      'document.downloadOnly': 2,
                    },
                    createdAt: '2026-12-03T11:00:00Z',
                    downloadable: false,
                  },
                  {
                    id: 5,
                    kind: 'AUTOMATIC',
                    status: 'DONE',
                    counts: { property: 2 },
                    createdAt: '2026-12-06T04:00:00Z',
                    downloadable: false,
                    fileName: 'opentenancy-export-2026-12-06-050000.zip',
                  },
                ],
              }
            : fn === downloadExport
              ? new Blob(['zip'])
              : fn === getExportSchedule
                ? { enabled: false, folder: 'NOT_SET' }
                : {},
        ),
      ),
    };
    await TestBed.configureTestingModule({
      imports: [TransferSection, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
        { provide: SaveFeedback, useValue: { failed: vi.fn() } },
        provideRouter([]),
        {
          provide: MatDialog,
          useValue: {
            open: () => ({
              afterClosed: () => of(answers.length > 0 ? answers.shift() : true),
            }),
          },
        },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(TransferSection);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    return { fixture, byTestId, api };
  }

  it('starts an export and lists finished exports with their size and a download', async () => {
    const { fixture, byTestId, api } = await render(false);

    expect(byTestId('transfer-3')?.textContent).toContain('7 records');
    expect(byTestId('transfer-import')).toBeNull();
    byTestId('transfer-export')?.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(requestExport);
    byTestId('transfer-download-3')?.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(downloadExport, { id: 3 });
  });

  it('names the imported files that are kept as download only (decision 545)', async () => {
    const { byTestId } = await render(false);

    expect(byTestId('transfer-4')?.textContent).toContain('5 records');
    expect(byTestId('transfer-download-only-4')?.textContent).toContain('2 files only as download');
    expect(byTestId('transfer-download-only-3')).toBeNull();
  });

  it('names what an export or import could not take along (requirement 210)', async () => {
    const { byTestId } = await render(false);

    expect(byTestId('transfer-remarks-3')?.textContent).toContain(
      'Documents exported without their file: 4.',
    );
    const imported = byTestId('transfer-remarks-4')?.textContent;
    expect(imported).toContain('Documents not imported: 1.');
    expect(imported).toContain('Rows not imported: 7, from lease (2), charge (5).');
    expect(byTestId('transfer-remarks-5')).toBeNull();
  });

  it('imports a chosen file after confirmation while the organization is empty', async () => {
    const { fixture, byTestId, api } = await render(true);

    const input = byTestId('transfer-import-file') as HTMLInputElement;
    const file = new File(['zip'], 'export.zip', { type: 'application/zip' });
    Object.defineProperty(input, 'files', { value: [file] });
    input.dispatchEvent(new Event('change'));
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(requestImport, { body: file });
  });

  it('asks for the password of a protected export (requirement 206)', async () => {
    const protectedZip = () =>
      new File([new Uint8Array([0x50, 0x4b, 3, 4, 51, 0, 1, 0, 9])], 'export.zip');
    const choose = async (file: File, ...answers: unknown[]) => {
      TestBed.resetTestingModule();
      const { fixture, byTestId, api } = await render(true, answers);
      const input = byTestId('transfer-import-file') as HTMLInputElement;
      Object.defineProperty(input, 'files', { value: [file] });
      input.dispatchEvent(new Event('change'));
      await vi.waitFor(() => expect(answers).toHaveLength(0));
      await new Promise((resolve) => setTimeout(resolve));
      await fixture.whenStable();
      return api;
    };

    const file = protectedZip();
    const api = await choose(file, true, 'Geheim-2026!');
    expect(api.invoke).toHaveBeenCalledWith(requestImport, {
      body: file,
      'X-Export-Password': 'Geheim-2026!',
    });
    // Cancelled: nothing is uploaded.
    const cancelled = await choose(protectedZip(), true, undefined);
    expect(cancelled.invoke).not.toHaveBeenCalledWith(requestImport, expect.anything());
  });

  it('names the file of an automatic export, which is in the folder and not for download', async () => {
    const { byTestId } = await render(false);

    expect(byTestId('transfer-5')?.textContent).toContain('Automatic export');
    expect(byTestId('transfer-5')?.textContent).toContain(
      'opentenancy-export-2026-12-06-050000.zip',
    );
    expect(byTestId('transfer-download-5')).toBeNull();
  });
});
