import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { provideRouter, Router } from '@angular/router';

import {
  Api,
  DocumentListItemResponse,
  DocumentResponse,
  downloadDocument,
  listDocuments,
  listPaperlessInbox,
  listProperties,
} from '../../api';
import { translocoTesting } from '../../../testing/transloco-testing';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { PaperlessStatus } from '../paperless/paperless-status';
import { TaskBadgeService } from '../tasks/task-badge.service';
import { DocumentsPage, documentSubject } from './documents-page';

function documentOf(overrides: Partial<DocumentResponse>): DocumentResponse {
  return {
    id: 1,
    fileName: 'Grundriss.pdf',
    mimeType: 'application/pdf',
    sizeBytes: 2048,
    category: 'PLAN',
    retained: false,
    portalVisible: false,
    portalAudience: 'NONE',
    createdAt: '2026-11-20T10:00:00Z',
    eInvoice: false,
    version: 0,
    ...overrides,
  };
}

const ITEMS: DocumentListItemResponse[] = [
  {
    document: documentOf({ id: 1, propertyId: 7 }),
    propertyId: 7,
    propertyName: 'Lindenhof',
  },
  {
    document: documentOf({ id: 2, fileName: 'Mietvertrag.pdf', category: 'CONTRACT', leaseId: 5 }),
    propertyId: 7,
    propertyName: 'Lindenhof',
    leaseReference: 'M-000001',
  },
];

describe('documentSubject', () => {
  it('links each document to the record it belongs to', () => {
    expect(documentSubject(ITEMS[0])).toEqual({
      link: ['/properties', 7],
      kind: 'property',
      name: 'Lindenhof',
    });
    expect(documentSubject(ITEMS[1])).toEqual({
      link: ['/leases', 5],
      kind: 'lease',
      name: 'M-000001',
    });
    expect(
      documentSubject({
        document: documentOf({ propertyId: 7, unitId: 3, unitName: 'WE 01' }),
        propertyName: 'Lindenhof',
      }),
    ).toEqual({ link: ['/properties', 7], kind: 'unit', name: 'Lindenhof · WE 01' });
    expect(
      documentSubject({ document: documentOf({ ticketId: 9 }), ticketTitle: 'Wasserschaden' }),
    ).toEqual({ link: ['/tickets', 9], kind: 'ticket', name: 'Wasserschaden' });
    expect(
      documentSubject({ document: documentOf({ contactId: 4 }), contactName: 'Alt, Anna' }),
    ).toEqual({ link: ['/contacts', 4], kind: 'contact', name: 'Alt, Anna' });
  });
});

describe('DocumentsPage', () => {
  let items = ITEMS;
  let accounting = false;
  afterEach(() => {
    items = ITEMS;
    accounting = false;
  });

  /** Paperless connected and the inbox permission: the page gets the inbox tab (requirement 166). */
  interface Inbox {
    readonly connected: boolean;
    readonly permitted: boolean;
    readonly tab?: string;
  }

  async function render(inbox?: Inbox) {
    const api = {
      invoke: vi.fn((fn: unknown) => {
        if (fn === listProperties) {
          return Promise.resolve({ items: [{ id: 7, name: 'Lindenhof' }], totalItems: 1 });
        }
        if (fn === listPaperlessInbox) {
          return Promise.resolve({ items: [], totalItems: 0, inboxTagMissing: false });
        }
        if (fn === downloadDocument) {
          return Promise.resolve(new Blob(['pdf']));
        }
        return Promise.resolve({ items, totalItems: items.length, page: 0, size: 20 });
      }),
    };
    TestBed.configureTestingModule({
      imports: [DocumentsPage, translocoTesting()],
      providers: [
        provideRouter([]),
        { provide: Api, useValue: api },
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
        ...(inbox
          ? [
              {
                provide: PaperlessStatus,
                useValue: {
                  connected: () => inbox.connected,
                  lastFetchAt: () => null,
                  lastProblem: () => null,
                  documentLink: () => null,
                  reload: vi.fn(),
                },
              },
              {
                provide: CurrentUserService,
                useValue: {
                  canUseDocumentInbox: () => inbox.permitted,
                  canEditMasterData: () => true,
                  canEditAccounting: () => accounting,
                },
              },
              { provide: TaskBadgeService, useValue: { documentInbox: () => 3 } },
            ]
          : []),
      ],
    });
    if (inbox?.tab) {
      await TestBed.inject(Router).navigateByUrl(`/?tab=${inbox.tab}`);
    }
    const fixture = TestBed.createComponent(DocumentsPage);
    await fixture.whenStable();
    return { fixture, api, element: fixture.nativeElement as HTMLElement };
  }

  it('lists the documents newest first with what they belong to', async () => {
    const { api, element } = await render();

    expect(api.invoke).toHaveBeenCalledWith(listDocuments, {
      page: 0,
      size: 20,
      sort: 'createdAt,desc',
    });
    expect(element.querySelector('[data-testid="document-open-2"]')?.textContent).toContain(
      'Mietvertrag.pdf',
    );
    const lease = element.querySelector('[data-testid="document-subject-2"]');
    expect(lease?.textContent?.trim()).toBe('Lease M-000001');
    expect(lease?.getAttribute('href')).toBe('/leases/5?tab=documents');
    expect(element.querySelector('[data-testid="document-subject-1"]')?.textContent?.trim()).toBe(
      'Lindenhof',
    );
  });

  it('filters by category and property', async () => {
    const { api, fixture } = await render();
    const page = fixture.componentInstance as unknown as {
      list: { setFilter(name: string, values: string[]): void };
    };

    page.list.setFilter('category', ['CONTRACT']);
    page.list.setFilter('propertyId', ['7']);
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenLastCalledWith(
      listDocuments,
      expect.objectContaining({
        page: 0,
        size: 20,
        sort: 'createdAt,desc',
        category: 'CONTRACT',
        propertyId: 7,
      }),
    );
  });

  it('opens the file of a document', async () => {
    const { api, element } = await render();
    const open = vi.spyOn(window, 'open').mockReturnValue(null);
    const createObjectURL = vi.fn(() => 'blob:document');
    const original = URL.createObjectURL;
    URL.createObjectURL = createObjectURL;
    try {
      element.querySelector<HTMLButtonElement>('[data-testid="document-open-1"]')!.click();
      await vi.waitFor(() => expect(createObjectURL).toHaveBeenCalled());
      expect(open).toHaveBeenCalledWith('', '_blank');
      expect(api.invoke).toHaveBeenCalledWith(downloadDocument, { id: 1 });
    } finally {
      URL.createObjectURL = original;
      open.mockRestore();
    }
  });

  it('has no tabs without a Paperless connection (requirement 166)', async () => {
    const { element } = await render({ connected: false, permitted: true });

    expect(element.querySelector('mat-tab-group')).toBeNull();
    expect(element.querySelector('[data-testid="document-search"]')).not.toBeNull();
  });

  it('has no inbox tab without the inbox permission', async () => {
    const { element } = await render({ connected: true, permitted: false });

    expect(element.querySelector('mat-tab-group')).toBeNull();
  });

  it('shows the inbox as second tab with its count', async () => {
    const { element } = await render({ connected: true, permitted: true });

    const labels = [...element.querySelectorAll('[role="tab"]')].map((tab) =>
      tab.textContent?.trim(),
    );
    expect(labels).toHaveLength(2);
    expect(labels[0]).toContain('All documents');
    expect(element.querySelector('[data-testid="documents-tab-inbox"]')?.textContent).toContain(
      'Inbox (3)',
    );
    expect(element.querySelector('[data-testid="document-search"]')).not.toBeNull();
  });

  it('opens the inbox tab from the URL', async () => {
    const { element } = await render({ connected: true, permitted: true, tab: 'inbox' });

    const selected = element.querySelector('[role="tab"][aria-selected="true"]');
    expect(selected?.textContent).toContain('Inbox');
    expect(element.querySelector('[data-testid="document-inbox-search"]')).not.toBeNull();
  });

  it('offers no new ticket for a ticket document and leads to the bill of a bill document (requirement 170)', async () => {
    accounting = true;
    items = [
      {
        document: documentOf({ id: 3, ticketId: 9, category: 'PICTURE' }),
        ticketTitle: 'Wasserschaden',
      },
      {
        document: documentOf({
          id: 4,
          propertyId: 7,
          category: 'BILL',
          bill: { id: 12, invoiceNumber: 'R-77', invoiceDate: '2026-02-03' },
        }),
        propertyId: 7,
        propertyName: 'Lindenhof',
      },
      { document: documentOf({ id: 5, propertyId: 7, category: 'BILL' }), propertyId: 7 },
    ];
    const { fixture, element } = await render({ connected: false, permitted: false });
    const open = async (id: number) => {
      document.querySelector<HTMLElement>('.cdk-overlay-backdrop')?.click();
      element.querySelector<HTMLElement>(`[data-testid="documents-actions-${id}"]`)?.click();
      fixture.detectChanges();
      await fixture.whenStable();
    };

    await open(3);
    expect(document.querySelector('[data-testid="documents-create-ticket-3"]')).toBeNull();
    await open(4);
    expect(document.querySelector('[data-testid="documents-create-ticket-4"]')).not.toBeNull();
    const link = document.querySelector('[data-testid="documents-bill-4"]');
    expect(link?.textContent).toContain('Belongs to bill R-77 of 03/02/2026');
    expect(link?.getAttribute('href')).toBe('/accounting/bills?bill=12');
    expect(document.querySelector('[data-testid="documents-record-bill-4"]')).toBeNull();
    await open(5);
    expect(document.querySelector('[data-testid="documents-record-bill-5"]')).not.toBeNull();
    expect(document.querySelector('[data-testid="documents-bill-5"]')).toBeNull();
  });
});
