import { HttpErrorResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MatDialog } from '@angular/material/dialog';
import { MatSnackBar } from '@angular/material/snack-bar';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';

import {
  Api,
  filePaperlessDocument,
  getPaperlessDocumentFile,
  filePaperlessBill,
  getPaperlessBillProposal,
  ignorePaperlessDocument,
  listCostTypes,
  listPaperlessInbox,
  listProperties,
  listUnits,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { DocumentInboxPage } from './document-inbox-page';
import { PaperlessStatus } from './paperless-status';

const INVOICE = {
  id: 11,
  title: 'Rechnung Hausmeisterdienst November 2026',
  created: '2026-11-28',
  correspondent: 'Hausmeisterservice Schmidt GmbH',
  documentType: 'Rechnung',
  tags: ['Wohnanlage Lindenhof'],
  mimeType: 'application/pdf',
  suggestion: { propertyId: 1, propertyName: 'Wohnanlage Lindenhof', category: 'BILL' },
};
const LETTER = {
  id: 12,
  title: 'Schreiben Max Mustermann',
  created: '2026-11-30',
  tags: [],
  mimeType: 'application/pdf',
  suggestion: {},
  filing: { outcome: 'FILED', documentId: 5, tagsUpdated: false, at: '2026-12-01T08:00:00Z' },
};

describe('DocumentInboxPage', () => {
  async function render(
    options: {
      canFile?: boolean;
      fileFailure?: string;
      canRecordBills?: boolean;
      dialogResult?: unknown;
    } = {},
  ) {
    let failures = options.fileFailure ? 1 : 0;
    const api = {
      invoke: vi.fn((fn: unknown) => {
        if (fn === filePaperlessDocument && failures > 0) {
          failures--;
          return Promise.reject(
            new HttpErrorResponse({ status: 409, error: { code: options.fileFailure } }),
          );
        }
        return Promise.resolve(
          fn === listPaperlessInbox
            ? { items: [INVOICE, LETTER], totalItems: 2, inboxTagMissing: false }
            : fn === listProperties
              ? { items: [{ id: 1, name: 'Wohnanlage Lindenhof' }], totalItems: 1 }
              : fn === listUnits
                ? [{ id: 7, name: 'WE 01' }]
                : fn === getPaperlessDocumentFile
                  ? new Blob(['%PDF'])
                  : fn === filePaperlessDocument
                    ? { documentId: 9, tagsUpdated: true }
                    : fn === ignorePaperlessDocument || fn === filePaperlessBill
                      ? { tagsUpdated: true }
                      : fn === listCostTypes
                        ? [{ id: 3, code: 'BETRKV_14_CARETAKER', name: 'Hauswart', active: true }]
                        : fn === getPaperlessBillProposal
                          ? {
                              title: 'Rechnung Hausmeisterdienst November 2026',
                              invoiceNumber: 'HS-2026-117',
                              invoiceDate: '2026-11-28',
                              grossAmount: 357,
                              vendorContactId: 8,
                              vendorName: 'Hausmeisterservice Schmidt GmbH',
                              vendorSource: 'SIMILAR',
                              propertyId: 1,
                              propertySource: 'TAG',
                              costTypeId: 3,
                              missingFields: [],
                              missingFieldNames: [],
                            }
                          : undefined,
        );
      }),
    };
    const snackBar = { open: vi.fn() };
    // Confirmations accept (true); the bill dialog returns the saved bill.
    const dialog = {
      open: vi.fn(() => ({ afterClosed: () => of(options.dialogResult ?? true) })),
    };
    URL.createObjectURL = vi.fn(() => 'blob:preview');
    URL.revokeObjectURL = vi.fn();
    await TestBed.configureTestingModule({
      imports: [DocumentInboxPage, translocoTesting()],
      providers: [
        provideRouter([]),
        { provide: Api, useValue: api },
        { provide: MatSnackBar, useValue: snackBar },
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
        {
          provide: CurrentUserService,
          useValue: {
            canEditMasterData: () => options.canFile ?? true,
            canEditAccounting: () => options.canRecordBills ?? false,
          },
        },
        {
          provide: PaperlessStatus,
          useValue: {
            connected: () => true,
            lastFetchAt: () => null,
            lastProblem: () => null,
            documentLink: (id: number) => `https://paperless.example/documents/${id}/details`,
            reload: vi.fn(),
          },
        },
      ],
    })
      .overrideProvider(MatDialog, { useValue: dialog })
      .compileComponents();
    const fixture = TestBed.createComponent(DocumentInboxPage);
    await fixture.whenStable();
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    return { fixture, element, byTestId, api, snackBar, dialog };
  }

  it('lists the documents and files the first one with the suggested property', async () => {
    const { fixture, element, byTestId, api, snackBar } = await render();

    const titles = Array.from(
      element.querySelectorAll('[data-testid="document-inbox-item-title"]'),
      (e) => e.textContent?.trim(),
    );
    expect(titles).toEqual([
      'Rechnung Hausmeisterdienst November 2026',
      'Schreiben Max Mustermann',
    ]);
    expect(byTestId('document-inbox-filing-12')?.textContent).toContain('tags not yet updated');
    expect(byTestId('document-inbox-detail')?.textContent).toContain('Suggested');
    expect(byTestId('document-inbox-paperless-link')?.getAttribute('href')).toBe(
      'https://paperless.example/documents/11/details',
    );

    byTestId('document-inbox-file')?.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(filePaperlessDocument, {
      id: 11,
      body: {
        propertyId: 1,
        category: 'BILL',
        description: 'Rechnung Hausmeisterdienst November 2026',
      },
    });
    expect(snackBar.open).toHaveBeenCalledWith('Document filed.', undefined, { duration: 8000 });
  });

  it('searches with the list toolbar of the other lists (requirement 166)', async () => {
    const { fixture, element, api } = await render();

    const input = element.querySelector<HTMLInputElement>(
      'ot-list-toolbar input[data-testid="document-inbox-search"]',
    );
    expect(input).not.toBeNull();
    input!.value = 'Schmidt';
    input!.dispatchEvent(new Event('input'));
    await new Promise((resolve) => setTimeout(resolve, 350));
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(listPaperlessInbox, {
      page: 0,
      size: 20,
      q: 'Schmidt',
    });
  });

  it('asks before filing a document filed before', async () => {
    const { fixture, byTestId, api, dialog } = await render({
      fileFailure: 'PAPERLESS_ALREADY_FILED',
    });
    byTestId('document-inbox-file')?.click();
    await fixture.whenStable();
    await fixture.whenStable();
    expect(dialog.open).toHaveBeenCalled();
    expect(api.invoke).toHaveBeenCalledWith(filePaperlessDocument, {
      id: 11,
      body: expect.objectContaining({ confirmed: true }),
    });
  });

  it('lets users without master data permission only ignore', async () => {
    const { fixture, byTestId, api } = await render({ canFile: false });
    expect(byTestId('document-inbox-file')).toBeNull();
    expect(byTestId('document-inbox-no-filing')).not.toBeNull();
    byTestId('document-inbox-ignore')?.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(ignorePaperlessDocument, { id: 11 });
  });

  it('records an invoice as bill with the values of Paperless', async () => {
    const { fixture, byTestId, api, dialog, snackBar } = await render({
      canRecordBills: true,
      dialogResult: { id: 33, possibleDuplicate: false },
    });
    byTestId('document-inbox-record-bill')?.click();
    await vi.waitFor(() => expect(snackBar.open).toHaveBeenCalled(), { timeout: 5000 });
    await fixture.whenStable();
    expect(dialog.open).toHaveBeenCalledWith(
      expect.anything(),
      expect.objectContaining({
        data: expect.objectContaining({
          propertyId: 1,
          prefill: expect.objectContaining({
            invoiceNumber: 'HS-2026-117',
            grossAmount: 357,
            vendor: { id: 8, displayName: 'Hausmeisterservice Schmidt GmbH' },
            costTypeId: 3,
            missingFields: [],
            sources: expect.objectContaining({ invoiceNumber: 'paperless', vendor: 'suggested' }),
          }),
        }),
      }),
    );
    expect(api.invoke).toHaveBeenCalledWith(filePaperlessBill, { id: 11, body: { billId: 33 } });
    expect(snackBar.open).toHaveBeenCalledWith('Bill recorded.', undefined, { duration: 8000 });
  });
});
