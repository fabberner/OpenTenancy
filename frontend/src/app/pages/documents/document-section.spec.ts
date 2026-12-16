import { TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';

import {
  Api,
  DocumentResponse,
  deleteDocument,
  downloadDocument,
  listContactDocuments,
  listPropertyDocuments,
  listTicketDocuments,
  setDocumentPortalVisibility,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { DispatchDialog } from '../dispatches/dispatch-dialog';
import { DocumentEditDialog } from './document-edit-dialog';
import { DocumentActions } from './document-actions.service';
import { DocumentSection } from './document-section';
import { DocumentOwner, DocumentUploadDialog } from './document-upload-dialog';
import { dialogSize } from '../../core/dialog/dialog-size';
import { findWithMenus } from '../../testing/menu-items';
import { isDisabled } from '../../../testing/disabled';

describe('DocumentSection', () => {
  const dialog = { open: vi.fn() };
  const feedback = { saved: vi.fn(), failed: vi.fn() };
  const propertyOwner: DocumentOwner = {
    kind: 'property',
    propertyId: 7,
    units: [{ id: 21, label: 'WE 01 (Haus A)' }],
  };
  const doc = (overrides: Partial<DocumentResponse>): DocumentResponse => ({
    id: 1,
    propertyId: 7,
    fileName: 'Grundriss.pdf',
    mimeType: 'application/pdf',
    sizeBytes: 1_468_006,
    category: 'PLAN',
    retained: false,
    portalVisible: false,
    portalAudience: 'NONE',
    createdAt: '2026-11-18T09:15:00Z',
    eInvoice: false,
    version: 0,
    ...overrides,
  });
  const currentUser = {
    canInvitePortal: vi.fn(() => true),
    canWriteLetters: vi.fn(() => true),
    canSeePersonalData: vi.fn(() => true),
    canEditAccounting: vi.fn(() => false),
  };
  let documents: DocumentResponse[];
  let api: { invoke: ReturnType<typeof vi.fn> };

  beforeEach(async () => {
    dialog.open.mockReset();
    documents = [
      doc({ id: 1 }),
      doc({
        id: 2,
        unitId: 21,
        unitName: 'WE 01',
        fileName: 'Rechnung.pdf',
        category: 'BILL',
        retained: true,
        retentionUntil: '2036-12-31',
        description: 'Heizung',
        eInvoice: true,
      }),
    ];
    api = {
      invoke: vi.fn((fn: unknown) =>
        fn === listPropertyDocuments || fn === listContactDocuments || fn === listTicketDocuments
          ? Promise.resolve({ items: documents, page: 0, size: 20, totalItems: documents.length })
          : fn === downloadDocument
            ? Promise.resolve(new Blob(['%PDF-']))
            : Promise.resolve(undefined),
      ),
    };
    await TestBed.configureTestingModule({
      imports: [DocumentSection, translocoTesting()],
      providers: [
        provideRouter([]),
        { provide: Api, useValue: api },
        { provide: MatDialog, useValue: dialog },
        { provide: SaveFeedback, useValue: feedback },
        { provide: CurrentUserService, useValue: currentUser },
      ],
    }).compileComponents();
  });

  async function render(owner: DocumentOwner = propertyOwner, canEdit = true) {
    const fixture = TestBed.createComponent(DocumentSection);
    fixture.componentRef.setInput('owner', owner);
    fixture.componentRef.setInput('canEdit', canEdit);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => findWithMenus(element, id, () => fixture.detectChanges());
    return { fixture, byTestId };
  }

  it('offers a ticket from a document to users who may change it (requirement 170)', async () => {
    const actions = TestBed.inject(DocumentActions);
    const createTicket = vi.spyOn(actions, 'createTicket').mockResolvedValue(undefined);
    const { fixture, byTestId } = await render();

    byTestId('document-actions-1')?.click();
    await fixture.whenStable();
    const item = document.querySelector<HTMLElement>('[data-testid="document-create-ticket-1"]');
    expect(item).not.toBeNull();
    expect(document.querySelector('[data-testid="document-record-bill-1"]')).toBeNull();
    item!.click();
    expect(createTicket).toHaveBeenCalledWith(expect.objectContaining({ id: 1 }));
  });

  it('offers no new ticket for a document of a ticket, but for one only linked to it (requirement 170)', async () => {
    documents = [doc({ id: 1, ticketId: 5 }), doc({ id: 3 })];
    const { fixture, byTestId } = await render({ kind: 'ticket', ticketId: 5 });

    byTestId('document-actions-1')?.click();
    await fixture.whenStable();
    expect(document.querySelector('[data-testid="document-create-ticket-1"]')).toBeNull();
    expect(document.querySelector('[data-testid="document-record-termination-1"]')).not.toBeNull();
    document.querySelector<HTMLElement>('.cdk-overlay-backdrop')?.click();
    await fixture.whenStable();

    byTestId('document-actions-3')?.click();
    await fixture.whenStable();
    expect(document.querySelector('[data-testid="document-create-ticket-3"]')).not.toBeNull();
  });

  it('leads from a document of a bill to the bill instead of recording it again (decision 627)', async () => {
    currentUser.canEditAccounting.mockReturnValue(true);
    documents = [
      doc({
        id: 1,
        category: 'BILL',
        bill: { id: 4, invoiceNumber: '4711', invoiceDate: '2026-03-12' },
      }),
      doc({ id: 2, category: 'BILL', bill: { id: 6, invoiceDate: '2026-04-01' } }),
      doc({ id: 3, category: 'BILL' }),
    ];
    try {
      const { fixture, byTestId } = await render();

      byTestId('document-actions-1')?.click();
      await fixture.whenStable();
      const link = document.querySelector<HTMLAnchorElement>('[data-testid="document-bill-1"]');
      expect(link?.textContent).toContain('Belongs to bill 4711 of 12/03/2026');
      expect(link?.getAttribute('href')).toBe('/accounting/bills?bill=4');
      expect(document.querySelector('[data-testid="document-record-bill-1"]')).toBeNull();
      document.querySelector<HTMLElement>('.cdk-overlay-backdrop')?.click();
      await fixture.whenStable();

      byTestId('document-actions-2')?.click();
      await fixture.whenStable();
      expect(document.querySelector('[data-testid="document-bill-2"]')?.textContent).toContain(
        'Belongs to the bill of 01/04/2026',
      );
      document.querySelector<HTMLElement>('.cdk-overlay-backdrop')?.click();
      await fixture.whenStable();

      byTestId('document-actions-3')?.click();
      await fixture.whenStable();
      expect(document.querySelector('[data-testid="document-record-bill-3"]')).not.toBeNull();
      expect(document.querySelector('[data-testid="document-bill-3"]')).toBeNull();
    } finally {
      currentUser.canEditAccounting.mockReturnValue(false);
    }
  });

  it('lists the documents of the property and its units, newest first', async () => {
    const { byTestId } = await render();

    expect(api.invoke).toHaveBeenCalledWith(listPropertyDocuments, {
      page: 0,
      size: 20,
      sort: 'createdAt,desc',
      propertyId: 7,
      includeUnits: true,
    });
    const first = byTestId('document-row-1')!.textContent!;
    expect(first).toContain('Grundriss.pdf');
    expect(first).toContain('Plan');
    expect(first).toContain('Whole property');
    expect(first).toContain('1.4 MB');
    const second = byTestId('document-row-2')!.textContent!;
    expect(second).toContain('WE 01 (Haus A)');
    expect(second).toContain('Heizung');
    expect(byTestId('document-retained-2')).not.toBeNull();
    // Requirement 182: a detected e-invoice is marked.
    expect(byTestId('document-e-invoice-2')?.textContent).toContain('E-invoice');
    expect(byTestId('document-e-invoice-1')).toBeNull();
    expect(isDisabled(byTestId('document-delete-2'))).toBe(true);
    expect(isDisabled(byTestId('document-delete-1'))).toBe(false);
  });

  it('shares a document with the portal and shows shared ones to everyone (requirement 027)', async () => {
    documents[1] = { ...documents[1], portalVisible: true, portalAudience: 'TENANTS' };
    const { fixture, byTestId } = await render();

    byTestId('document-portal-1')!.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(setDocumentPortalVisibility, {
      id: 1,
      body: { audience: 'TENANTS', version: 0 },
    });
    expect(byTestId('document-portal-2')!.getAttribute('aria-pressed')).toBe('true');

    // Property documents can be shared with the owners as well (requirement 032).
    byTestId('document-owners-2')!.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(setDocumentPortalVisibility, {
      id: 2,
      body: { audience: 'BOTH', version: documents[1].version },
    });

    currentUser.canInvitePortal.mockReturnValue(false);
    const reader = await render();
    expect(reader.byTestId('document-portal-1')).toBeNull();
    expect(reader.byTestId('document-shared-2')).not.toBeNull();
    currentUser.canInvitePortal.mockReturnValue(true);
  });

  it('lists contact documents without a scope column', async () => {
    const { byTestId } = await render({ kind: 'contact', contactId: 3 });

    expect(api.invoke).toHaveBeenCalledWith(listContactDocuments, {
      page: 0,
      size: 20,
      sort: 'createdAt,desc',
      contactId: 3,
    });
    expect(byTestId('document-row-1')!.textContent).not.toContain('Whole property');
  });

  it('opens the upload dialog for the owner and reloads after storing files', async () => {
    dialog.open.mockReturnValue({ afterClosed: () => of(2) });
    const { fixture, byTestId } = await render();

    byTestId('document-add')!.click();
    await fixture.whenStable();

    expect(dialog.open).toHaveBeenCalledWith(DocumentUploadDialog, { data: propertyOwner });
    expect(api.invoke.mock.calls.filter(([fn]) => fn === listPropertyDocuments)).toHaveLength(2);
  });

  it('edits and deletes documents after confirmation', async () => {
    dialog.open.mockReturnValue({ afterClosed: () => of(true) });
    const { fixture, byTestId } = await render();

    byTestId('document-edit-1')!.click();
    await fixture.whenStable();
    expect(dialog.open).toHaveBeenCalledWith(DocumentEditDialog, { data: documents[0] });

    byTestId('document-delete-1')!.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(deleteDocument, { id: 1, version: 0 });
  });

  it('opens PDFs in a new tab with the downloaded content', async () => {
    const tab = { location: { href: '' }, close: vi.fn() };
    const open = vi.spyOn(window, 'open').mockReturnValue(tab as unknown as Window);
    // Only the object URL functions are replaced; the router still needs the URL class.
    const createObjectURL = vi.spyOn(URL, 'createObjectURL').mockReturnValue('blob:document');
    const revokeObjectURL = vi.spyOn(URL, 'revokeObjectURL').mockImplementation(() => undefined);
    const { fixture, byTestId } = await render();

    byTestId('document-open-1')!.click();
    await fixture.whenStable();

    expect(open).toHaveBeenCalledWith('', '_blank');
    expect(api.invoke).toHaveBeenCalledWith(downloadDocument, { id: 1 });
    expect(tab.location.href).toBe('blob:document');
    createObjectURL.mockRestore();
    revokeObjectURL.mockRestore();
    open.mockRestore();
  });

  it('offers no changes without permission', async () => {
    const { byTestId } = await render(propertyOwner, false);

    expect(byTestId('document-add')).toBeNull();
    expect(byTestId('document-edit-1')).toBeNull();
    expect(byTestId('document-open-1')).not.toBeNull();
  });

  it('sends the chosen documents to the portal with the property as context (requirement 092)', async () => {
    dialog.open.mockReturnValue({ afterClosed: () => of(undefined) });
    const { fixture, byTestId } = await render();
    const send = byTestId('document-dispatch') as HTMLButtonElement;
    expect(isDisabled(send)).toBe(true);

    byTestId('document-select-2')!.querySelector('input')!.click();
    await fixture.whenStable();
    expect(isDisabled(send)).toBe(false);
    expect(send.textContent).toContain('1');
    send.click();
    await fixture.whenStable();

    expect(dialog.open).toHaveBeenCalledWith(DispatchDialog, {
      data: { documents: [{ id: 2, fileName: 'Rechnung.pdf' }], propertyId: 7 },
      ...dialogSize('m'),
    });
  });

  it('offers no sending without the portal permission', async () => {
    currentUser.canInvitePortal.mockReturnValue(false);
    try {
      const { byTestId } = await render();

      expect(byTestId('document-dispatch')).toBeNull();
      expect(byTestId('document-select-1')).toBeNull();
    } finally {
      currentUser.canInvitePortal.mockReturnValue(true);
    }
  });
});
