import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';

import {
  Api,
  TerminationProposalResponse,
  getTerminationProposal,
  listContactLeases,
  recordTermination,
} from '../../api';
import { translocoTesting } from '../../../testing/transloco-testing';
import { TerminationDialog, TerminationDialogData } from './termination-dialog';

const PROPOSAL: TerminationProposalResponse = {
  leaseId: 5,
  reference: 'M-000005',
  propertyName: 'Wohnanlage Lindenhof',
  tenants: ['Schulz, Jonas'],
  endDate: '2027-02-28',
  deadline: '2026-12-03',
  months: 3,
  inTime: true,
  basis: 'RESIDENTIAL',
  processRunning: false,
  version: 4,
};

describe('TerminationDialog', () => {
  async function render(data: TerminationDialogData, proposal = PROPOSAL, leasesFail = false) {
    const api = {
      invoke: vi.fn((fn: unknown) => {
        if (fn === getTerminationProposal) {
          return Promise.resolve(proposal);
        }
        if (fn === listContactLeases && leasesFail) {
          return Promise.reject(new Error('offline'));
        }
        if (fn === listContactLeases) {
          return Promise.resolve([
            {
              id: 5,
              reference: 'M-000005',
              tenantNames: ['Schulz, Jonas'],
              propertyName: 'Wohnanlage Lindenhof',
              status: 'ACTIVE',
            },
          ]);
        }
        return Promise.resolve({ leaseId: 5, endDate: '2027-02-28', processId: 9, documentId: 44 });
      }),
    };
    const close = vi.fn();
    TestBed.configureTestingModule({
      imports: [TerminationDialog, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: MAT_DIALOG_DATA, useValue: data },
        { provide: MatDialogRef, useValue: { close } },
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ],
    });
    const fixture = TestBed.createComponent(TerminationDialog);
    await fixture.whenStable();
    await new Promise((resolve) => setTimeout(resolve, 0));
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    return { fixture, api, close, byTestId };
  }

  it('suggests the end by § 573c with its explanation and records the notice', async () => {
    const { fixture, api, close, byTestId } = await render({
      fileName: 'Kuendigung.pdf',
      receivedOn: '2026-12-02',
      documentId: 44,
      contactId: 30,
    });

    expect(api.invoke).toHaveBeenCalledWith(getTerminationProposal, {
      id: 5,
      receivedOn: '2026-12-02',
    });
    expect(byTestId('termination-explanation')?.textContent).toContain('3rd working day');
    expect((byTestId('termination-end') as HTMLInputElement).value).not.toBe('');
    expect(byTestId('termination-all-tenants')).toBeNull();

    byTestId('termination-save')?.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(recordTermination, {
      id: 5,
      body: { version: 4, receivedOn: '2026-12-02', endDate: '2027-02-28', documentId: 44 },
    });
    expect(close).toHaveBeenCalled();
  });

  it('warns when several tenants rent and needs "replace" for an end set before', async () => {
    const { byTestId } = await render(
      { fileName: 'K.pdf', receivedOn: '2026-12-02', leaseId: 5 },
      { ...PROPOSAL, tenants: ['Schulz, Jonas', 'Schulz, Mia'], currentEndDate: '2027-12-31' },
    );

    expect(byTestId('termination-all-tenants')?.textContent).toContain('all tenants');
    expect(byTestId('termination-replace')).not.toBeNull();
    expect((byTestId('termination-save') as HTMLButtonElement).disabled).toBe(true);
  });

  it('leaves the lease to the user when the leases of the contact cannot be loaded', async () => {
    const { api, byTestId } = await render(
      { fileName: 'K.pdf', receivedOn: '2026-12-02', contactId: 30 },
      PROPOSAL,
      true,
    );

    expect(api.invoke).toHaveBeenCalledWith(listContactLeases, { contactId: 30 });
    expect(api.invoke).not.toHaveBeenCalledWith(getTerminationProposal, expect.anything());
    expect((byTestId('termination-save') as HTMLButtonElement).disabled).toBe(true);
  });

  it('gives no suggestion for a fixed-term lease', async () => {
    const { byTestId } = await render(
      { fileName: 'K.pdf', receivedOn: '2026-12-02', leaseId: 5 },
      { ...PROPOSAL, endDate: undefined, basis: 'FIXED_TERM', months: 0 },
    );

    expect(byTestId('termination-explanation')?.textContent).toContain('fixed term');
    expect((byTestId('termination-end') as HTMLInputElement).value).toBe('');
  });

  it('files an inbox document with the lease before recording', async () => {
    const fileWithLease = vi.fn().mockResolvedValue(77);
    const { fixture, api, byTestId } = await render({
      fileName: 'Paperless.pdf',
      receivedOn: '2026-12-02',
      leaseId: 5,
      fileWithLease,
    });

    byTestId('termination-save')?.click();
    await fixture.whenStable();
    expect(fileWithLease).toHaveBeenCalledWith(5);
    expect(api.invoke).toHaveBeenCalledWith(recordTermination, {
      id: 5,
      body: expect.objectContaining({ documentId: 77 }),
    });
  });
});
