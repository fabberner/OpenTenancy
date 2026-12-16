import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';

import { Api, RentTermResponse, addRentTerm, updateRentTerm } from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { RentTermData, RentTermDialog } from './rent-term-dialog';

describe('RentTermDialog', () => {
  const feedback = { saved: vi.fn(), failed: vi.fn() };
  const close = vi.fn();
  let api: { invoke: ReturnType<typeof vi.fn> };
  const last: RentTermResponse = {
    id: 42,
    validFrom: '2023-04-01',
    reason: 'AGREEMENT',
    components: [
      { type: 'BASE_RENT', amount: 820 },
      { type: 'UTILITY_PREPAYMENT', amount: 180 },
      { type: 'OTHER', amount: 25, description: 'Garten' },
    ],
    total: 1025,
    current: true,
    version: 2,
  };

  async function render(data: RentTermData) {
    close.mockReset();
    api = { invoke: vi.fn(() => Promise.resolve({ id: 1 })) };
    await TestBed.configureTestingModule({
      imports: [RentTermDialog, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: SaveFeedback, useValue: feedback },
        { provide: MatDialogRef, useValue: { close } },
        { provide: MAT_DIALOG_DATA, useValue: data },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(RentTermDialog);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    const type = (testId: string, value: string) => {
      const input = byTestId(testId) as HTMLInputElement;
      input.value = value;
      input.dispatchEvent(new Event('input'));
    };
    return { fixture, byTestId, type };
  }

  it('starts a new rent change with the components of the last term', async () => {
    const { fixture, byTestId, type } = await render({ leaseId: 1, template: last });

    type('term-valid-from', '2026-01-01');
    type('rent-component-amount-0', '850');
    byTestId('term-save')!.click();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(addRentTerm, {
      id: 1,
      body: {
        validFrom: '2026-01-01',
        reason: 'AGREEMENT',
        components: [
          { type: 'BASE_RENT', amount: 850 },
          { type: 'UTILITY_PREPAYMENT', amount: 180 },
          { type: 'OTHER', amount: 25, description: 'Garten' },
        ],
      },
    });
    expect(close).toHaveBeenCalled();
  });

  it('adds a subletting surcharge without amount from the start of the sublease (requirement 220)', async () => {
    const { fixture, byTestId, type } = await render({
      leaseId: 1,
      template: last,
      validFrom: '2027-09-01',
      addComponent: { type: 'SUBLETTING_SURCHARGE' },
    });

    expect((byTestId('term-valid-from') as HTMLInputElement).value).not.toBe('');
    type('rent-component-amount-3', '50');
    byTestId('term-save')!.click();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(addRentTerm, {
      id: 1,
      body: {
        validFrom: '2027-09-01',
        reason: 'AGREEMENT',
        components: [
          { type: 'BASE_RENT', amount: 820 },
          { type: 'UTILITY_PREPAYMENT', amount: 180 },
          { type: 'OTHER', amount: 25, description: 'Garten' },
          { type: 'SUBLETTING_SURCHARGE', amount: 50 },
        ],
      },
    });
  });

  it('adds no second subletting surcharge', async () => {
    const withSurcharge: RentTermResponse = {
      ...last,
      components: [...last.components, { type: 'SUBLETTING_SURCHARGE', amount: 40 }],
    };
    const { fixture, byTestId } = await render({
      leaseId: 1,
      template: withSurcharge,
      validFrom: '2027-09-01',
      addComponent: { type: 'SUBLETTING_SURCHARGE' },
    });

    expect(byTestId('rent-component-amount-4')).toBeNull();
    byTestId('term-save')!.click();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(addRentTerm, {
      id: 1,
      body: expect.objectContaining({
        components: expect.arrayContaining([{ type: 'SUBLETTING_SURCHARGE', amount: 40 }]),
      }),
    });
  });

  it('changes an existing term with its version', async () => {
    const { fixture, byTestId } = await render({ leaseId: 1, term: last });

    byTestId('term-save')!.click();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(
      updateRentTerm,
      expect.objectContaining({ id: 1, termId: 42, body: expect.objectContaining({ version: 2 }) }),
    );
  });
});
