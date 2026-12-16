import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';

import { Api, createCharge } from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { ManualChargeDialog } from './manual-charge-dialog';

describe('ManualChargeDialog', () => {
  const feedback = { saved: vi.fn(), failed: vi.fn() };
  const close = vi.fn();
  let api: { invoke: ReturnType<typeof vi.fn> };

  beforeEach(async () => {
    close.mockReset();
    api = { invoke: vi.fn(() => Promise.resolve({ id: 7 })) };
    await TestBed.configureTestingModule({
      imports: [ManualChargeDialog, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: SaveFeedback, useValue: feedback },
        { provide: MatDialogRef, useValue: { close } },
        { provide: MAT_DIALOG_DATA, useValue: { leaseId: 1 } },
      ],
    }).compileComponents();
  });

  it('records a manual charge without a period', async () => {
    const fixture = TestBed.createComponent(ManualChargeDialog);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const type = (testId: string, value: string) => {
      const input = element.querySelector<HTMLInputElement>(`[data-testid="${testId}"]`)!;
      input.value = value;
      input.dispatchEvent(new Event('input'));
    };

    type('charge-description', ' Schlüsselersatz ');
    type('charge-amount', '85.5');
    type('charge-due', '2026-11-30');
    element.querySelector<HTMLElement>('[data-testid="charge-save"]')!.click();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(createCharge, {
      leaseId: 1,
      body: { description: 'Schlüsselersatz', amount: 85.5, dueDate: '2026-11-30' },
    });
    expect(close).toHaveBeenCalledWith({ id: 7 });
  });
});
