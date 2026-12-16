import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';

import {
  Api,
  listProperties,
  listSelectionLists,
  listUnits,
  resolveDispatchRecipients,
  sendDispatch,
  uploadLeaseDocument,
} from '../../api';
import { translocoTesting } from '../../../testing/transloco-testing';
import { DispatchDialog, DispatchDialogData } from './dispatch-dialog';

describe('DispatchDialog', () => {
  const close = vi.fn();
  let api: { invoke: ReturnType<typeof vi.fn> };
  let candidates: { contactId: number; name: string; portalAccess: boolean; email: boolean }[];

  async function render(data: DispatchDialogData) {
    close.mockReset();
    await TestBed.configureTestingModule({
      imports: [DispatchDialog, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: MatDialogRef, useValue: { close } },
        { provide: MAT_DIALOG_DATA, useValue: data },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(DispatchDialog);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    const type = async (id: string, value: string) => {
      const input = byTestId(id) as HTMLInputElement;
      input.value = value;
      input.dispatchEvent(new Event('input'));
      await fixture.whenStable();
    };
    const check = async (id: string) => {
      byTestId(id)!.querySelector<HTMLInputElement>('input')!.click();
      await fixture.whenStable();
    };
    return { fixture, byTestId, type, check };
  }

  beforeEach(() => {
    candidates = [
      { contactId: 1, name: 'Schulz, Jonas', portalAccess: true, email: true },
      { contactId: 2, name: 'Wagner, Mia', portalAccess: false, email: false },
    ];
    api = {
      invoke: vi.fn((fn: unknown, params?: { body?: unknown }) => {
        if (fn === listProperties) {
          return Promise.resolve({ items: [{ id: 7, name: 'Lindenhof' }], totalItems: 1 });
        }
        if (fn === listUnits) {
          return Promise.resolve([]);
        }
        if (fn === listSelectionLists) {
          return Promise.resolve({ lists: [] });
        }
        if (fn === resolveDispatchRecipients) {
          return Promise.resolve(candidates);
        }
        if (fn === uploadLeaseDocument) {
          return Promise.resolve({ id: 99, fileName: 'neu.pdf' });
        }
        if (fn === sendDispatch) {
          return Promise.resolve({ dispatch: { id: 5 }, documents: [], recipients: [] });
        }
        return Promise.resolve(params);
      }),
    };
  });

  it('sends the chosen documents to all tenants of the property with subject, note and tags', async () => {
    const { byTestId, type, check } = await render({
      documents: [{ id: 3, fileName: 'Rundschreiben.pdf' }],
      propertyId: 7,
    });
    expect(byTestId('dispatch-send')!.hasAttribute('disabled')).toBe(true);

    await check('dispatch-all-tenants');
    expect(byTestId('dispatch-recipient-count')!.textContent).toContain('2 recipient(s), 1 with');
    expect(byTestId('dispatch-recipients')!.textContent).toContain('no portal access yet');
    await type('dispatch-subject', 'Wartung der Heizung');
    await type('dispatch-note', 'Bitte Zugang ermöglichen');
    byTestId('dispatch-send')!.click();
    await new Promise((resolve) => setTimeout(resolve));

    expect(api.invoke).toHaveBeenCalledWith(resolveDispatchRecipients, {
      body: expect.objectContaining({ tenantsOfPropertyId: 7 }),
    });
    expect(api.invoke).toHaveBeenCalledWith(sendDispatch, {
      body: expect.objectContaining({
        propertyId: 7,
        subject: 'Wartung der Heizung',
        note: 'Bitte Zugang ermöglichen',
        documentIds: [3],
        recipients: expect.objectContaining({ tenantsOfPropertyId: 7 }),
      }),
    });
    expect(close).toHaveBeenCalledWith(expect.objectContaining({ dispatch: { id: 5 } }));
  });

  it('starts with the tenants of the lease and uploads files to the lease', async () => {
    const { byTestId, fixture } = await render({ leaseId: 12 });
    expect(api.invoke).toHaveBeenCalledWith(resolveDispatchRecipients, {
      body: expect.objectContaining({ leaseIds: [12] }),
    });

    const input = byTestId('dispatch-file') as HTMLInputElement;
    Object.defineProperty(input, 'files', {
      value: [new File(['%PDF-1.7'], 'neu.pdf', { type: 'application/pdf' })],
    });
    input.dispatchEvent(new Event('change'));
    await new Promise((resolve) => setTimeout(resolve));
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(uploadLeaseDocument, {
      leaseId: 12,
      body: expect.objectContaining({ category: 'OTHER' }),
    });
    expect(byTestId('dispatch-documents')!.textContent).toContain('neu.pdf');
  });

  it('warns when nobody has portal access and cannot upload without a target', async () => {
    candidates = [{ contactId: 2, name: 'Wagner, Mia', portalAccess: false, email: false }];
    const { byTestId, check } = await render({ propertyId: 7 });
    await check('dispatch-all-owners');

    expect(byTestId('dispatch-no-access')).not.toBeNull();
    expect(byTestId('dispatch-upload')!.hasAttribute('disabled')).toBe(false);
  });

  it('needs a property or a single recipient to upload', async () => {
    const { byTestId } = await render({});

    expect(byTestId('dispatch-upload')!.hasAttribute('disabled')).toBe(true);
    expect(api.invoke).not.toHaveBeenCalledWith(resolveDispatchRecipients, expect.anything());
  });
});
