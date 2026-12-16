import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';

import { SubsidyEndRequest } from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { SubsidyEndData, SubsidyEndDialog } from './subsidy-end-dialog';

describe('SubsidyEndDialog', () => {
  const feedback = { saved: vi.fn(), failed: vi.fn() };
  const close = vi.fn();
  let confirmFn: ReturnType<typeof vi.fn<(body: SubsidyEndRequest) => Promise<unknown>>>;

  async function render() {
    close.mockReset();
    confirmFn = vi.fn<(body: SubsidyEndRequest) => Promise<unknown>>(() => Promise.resolve());
    const data: SubsidyEndData = {
      unitName: 'W1',
      bindingUntil: '2026-10-31',
      version: 3,
      confirm: confirmFn,
    };
    await TestBed.configureTestingModule({
      imports: [SubsidyEndDialog, translocoTesting()],
      providers: [
        { provide: SaveFeedback, useValue: feedback },
        { provide: MatDialogRef, useValue: { close } },
        { provide: MAT_DIALOG_DATA, useValue: data },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(SubsidyEndDialog);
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

  it('confirms the end with a trimmed note', async () => {
    const { fixture, byTestId, type } = await render();

    type('subsidy-end-note', '  Bescheid vom 01.11.2026 ');
    byTestId('subsidy-end-save')!.click();
    await fixture.whenStable();

    expect(confirmFn).toHaveBeenCalledWith({
      outcome: 'ENDED',
      extendedUntil: undefined,
      note: 'Bescheid vom 01.11.2026',
      version: 3,
    });
    expect(close).toHaveBeenCalledWith(true);
  });

  it('asks for a new end after the old one when the binding was extended', async () => {
    const { fixture, byTestId, type } = await render();
    expect(byTestId('subsidy-end-until')).toBeNull();

    byTestId('subsidy-end-extended')!.querySelector('input')!.click();
    await fixture.whenStable();
    expect(byTestId('subsidy-end-until')).not.toBeNull();

    byTestId('subsidy-end-save')!.click();
    await fixture.whenStable();
    expect(confirmFn).not.toHaveBeenCalled();

    type('subsidy-end-until', '2026-10-31');
    byTestId('subsidy-end-save')!.click();
    await fixture.whenStable();
    expect(confirmFn).not.toHaveBeenCalled();
    expect(fixture.nativeElement.textContent).toContain(
      'Must be after the previous end of the binding.',
    );

    type('subsidy-end-until', '2036-12-31');
    byTestId('subsidy-end-save')!.click();
    await fixture.whenStable();
    expect(confirmFn).toHaveBeenCalledWith({
      outcome: 'EXTENDED',
      extendedUntil: '2036-12-31',
      note: undefined,
      version: 3,
    });
  });
});
