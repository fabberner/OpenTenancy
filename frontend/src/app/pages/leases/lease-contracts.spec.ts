import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialog, MatDialogRef } from '@angular/material/dialog';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';

import {
  Api,
  LeaseContractDraftResponse,
  createLeaseContract,
  getLeaseContractDraft,
  signLeaseContract,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { LetterActions } from '../letters/letter-actions.service';
import { LeaseContractSection } from './lease-contract-section';
import { LeaseContractWizard } from './lease-contract-wizard';
import { isDisabled } from '../../../testing/disabled';

const draft: LeaseContractDraftResponse = {
  jurisdiction: 'DE',
  gaps: [],
  landlords: [{ name: 'Ahorn, Olivia', address: 'Ahornweg 5, 10115 Berlin' }],
  tenants: [{ name: 'Weber, Anna' }],
  units: [{ name: 'W5', type: 'APARTMENT', areaSqm: 58.4, floor: '2. OG' }],
  clauses: [
    { clause: 'FIXED_TERM', optional: false, chosenByDefault: true },
    { clause: 'COSMETIC_REPAIRS', optional: true, chosenByDefault: false },
    { clause: 'SMALL_REPAIRS', optional: true, chosenByDefault: true },
    { clause: 'PETS', optional: true, chosenByDefault: true },
  ],
  attachments: [
    { documentId: 4, category: 'HOUSE_RULES', fileName: 'Hausordnung.pdf', pdf: true },
    { documentId: 5, category: 'ENERGY_CERTIFICATE', fileName: 'Ausweis.jpg', pdf: false },
  ],
  equipment: ['Einbauküche'],
  depositLimit: 2040,
  smallRepairDefault: 100,
  contracts: [],
};

describe('LeaseContractWizard', () => {
  const close = vi.fn();

  async function render(data: LeaseContractDraftResponse = draft) {
    close.mockReset();
    const api = { invoke: vi.fn(() => Promise.resolve({ id: 9 })) };
    await TestBed.configureTestingModule({
      imports: [LeaseContractWizard, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: MatDialogRef, useValue: { close } },
        { provide: MAT_DIALOG_DATA, useValue: { leaseId: 3, draft: data } },
        { provide: SaveFeedback, useValue: { saved: vi.fn(), failed: vi.fn() } },
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(LeaseContractWizard);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    const component = fixture.componentInstance as unknown as {
      step: { set(v: number): void };
      fixedTermReason: { set(v: string): void };
      setState(v: string): void;
      toggle(clause: string, checked: boolean): void;
      toggleAttachment(id: number, checked: boolean): void;
      attachments(): ReadonlySet<number>;
      request(): Record<string, unknown>;
    };
    return { fixture, api, element, byTestId, component };
  }

  it('shows the data and the gaps and blocks the next step while data is missing', async () => {
    const { byTestId } = await render({ ...draft, gaps: ['NO_OWNER'] });

    expect(byTestId('contract-facts')?.textContent).toContain('Ahorn, Olivia');
    expect(byTestId('contract-gaps')?.textContent).toContain('no owner');
    expect(isDisabled(byTestId('contract-next'))).toBe(true);
  });

  it('needs the reason of a fixed term and offers cosmetic repairs only for a renovated flat', async () => {
    const { fixture, byTestId, component } = await render();
    component.step.set(1);
    fixture.detectChanges();

    expect(isDisabled(byTestId('contract-next'))).toBe(true);
    component.fixedTermReason.set('OWN_USE');
    fixture.detectChanges();
    expect(isDisabled(byTestId('contract-next'))).toBe(false);
    expect(isDisabled(byTestId('contract-clause-COSMETIC_REPAIRS')?.querySelector('input'))).toBe(
      true,
    );

    component.setState('RENOVATED');
    component.toggle('COSMETIC_REPAIRS', true);
    expect(component.request()['clauses']).toEqual(['SMALL_REPAIRS', 'PETS', 'COSMETIC_REPAIRS']);
    // Leaving "renovated" drops the clause again.
    component.setState('NOT_RENOVATED');
    expect(component.request()['clauses']).toEqual(['SMALL_REPAIRS', 'PETS']);
  });

  it('builds the request with condition, equipment, small repair limit and attachments', async () => {
    const { component } = await render();
    component.fixedTermReason.set('STAFF');
    component.setState('PARTLY_RENOVATED');
    // Requirement 079: the current house rules are preselected.
    expect([...component.attachments()]).toEqual([4]);
    component.toggleAttachment(4, true);

    expect(component.request()).toEqual({
      clauses: ['SMALL_REPAIRS', 'PETS'],
      fixedTermReason: 'STAFF',
      condition: { state: 'PARTLY_RENOVATED', equipment: ['Einbauküche'], keys: [] },
      smallRepairLimit: 100,
      attachmentIds: [4],
      translation: false,
    });
  });

  it('creates the contract and closes with it', async () => {
    const { fixture, api, byTestId, component } = await render();
    component.fixedTermReason.set('OWN_USE');
    component.step.set(3);
    fixture.detectChanges();
    expect(isDisabled(byTestId('contract-attachment-5')?.querySelector('input'))).toBe(true);

    byTestId('contract-create')!.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(
      createLeaseContract,
      expect.objectContaining({ leaseId: 3 }),
    );
    expect(close).toHaveBeenCalledWith({ id: 9 });
  });
});

describe('LeaseContractSection', () => {
  async function render(canSeePersonalData: boolean, signed = false) {
    const api = {
      invoke: vi.fn((fn: unknown) =>
        Promise.resolve(
          fn === getLeaseContractDraft
            ? {
                ...draft,
                contracts: [
                  {
                    id: 7,
                    documentId: 30,
                    jurisdiction: 'DE',
                    language: 'de',
                    translation: false,
                    clauses: [],
                    createdAt: '2026-11-28T10:00:00Z',
                    version: 0,
                    ...(signed ? { signedOn: '2026-11-28' } : {}),
                  },
                ],
              }
            : {},
        ),
      ),
    };
    const dialog = { open: vi.fn(() => ({ afterClosed: () => of('2026-11-28') })) };
    const letters = { write: vi.fn().mockResolvedValue(true) };
    await TestBed.configureTestingModule({
      imports: [LeaseContractSection, translocoTesting()],
      providers: [
        provideRouter([]),
        { provide: Api, useValue: api },
        { provide: MatDialog, useValue: dialog },
        { provide: LetterActions, useValue: letters },
        { provide: SaveFeedback, useValue: { saved: vi.fn(), failed: vi.fn() } },
        {
          provide: CurrentUserService,
          useValue: { canWriteLetters: () => true, canSeePersonalData: () => canSeePersonalData },
        },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(LeaseContractSection);
    fixture.componentRef.setInput('leaseId', 3);
    await fixture.whenStable();
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    return { fixture, api, letters, byTestId };
  }

  it('lists the contracts and records the signing', async () => {
    const { fixture, api, byTestId } = await render(true);
    expect(byTestId('contract-7')?.textContent).toContain('Generated on');
    expect(byTestId('contract-create-open')).not.toBeNull();

    byTestId('contract-sign-7')!.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(signLeaseContract, {
      leaseId: 3,
      id: 7,
      body: { signedOn: '2026-11-28', version: 0 },
    });
  });

  it('offers an addendum after signing', async () => {
    const { letters, byTestId } = await render(true, true);
    expect(byTestId('contract-create-open')).toBeNull();
    byTestId('contract-addendum')!.click();
    expect(letters.write).toHaveBeenCalledWith({ leaseId: 3 });
  });

  it('offers nothing without access to personal data', async () => {
    const { api, byTestId } = await render(false);
    expect(byTestId('contract-create-open')).toBeNull();
    expect(api.invoke).not.toHaveBeenCalled();
  });
});
