import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';

import { Api } from '../../api';
import { translocoTesting } from '../../../testing/transloco-testing';
import { FollowUpDialog } from './follow-up-dialog';

describe('FollowUpDialog', () => {
  async function render(type: string) {
    const close = vi.fn();
    await TestBed.configureTestingModule({
      imports: [FollowUpDialog, translocoTesting()],
      providers: [
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
        {
          provide: Api,
          useValue: { invoke: vi.fn().mockResolvedValue([{ id: 4, displayName: 'Clara' }]) },
        },
        { provide: MAT_DIALOG_DATA, useValue: { type } },
        { provide: MatDialogRef, useValue: { close } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(FollowUpDialog);
    await fixture.whenStable();
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    return { fixture, element, byTestId, close };
  }

  it('proposes tasks for the kind of request, unticked; approving without ticks creates none', async () => {
    const { byTestId, close } = await render('OTHER');

    expect((byTestId('follow-up-title-0') as HTMLInputElement).value).toBe('Order a craftsman');
    expect((byTestId('follow-up-title-1') as HTMLInputElement).value).toBe(
      'Tell the requester the date',
    );
    expect(byTestId('follow-up-approve')?.textContent).toContain('Approve without tasks');
    byTestId('follow-up-approve')?.click();
    expect(close).toHaveBeenCalledWith([]);
  });

  it('returns the ticked proposals and own tasks', async () => {
    const { fixture, byTestId, close } = await render('SUBLEASE');

    byTestId('follow-up-chosen-0')?.querySelector('input')?.click();
    byTestId('follow-up-add')?.click();
    fixture.detectChanges();
    const own = byTestId('follow-up-title-3') as HTMLInputElement;
    own.value = 'Hausverwalter anrufen';
    own.dispatchEvent(new Event('input'));
    fixture.detectChanges();

    expect(byTestId('follow-up-approve')?.textContent).toContain('Approve and create 2 tasks');
    byTestId('follow-up-approve')?.click();
    expect(close).toHaveBeenCalledWith([
      { title: 'Check the documents' },
      { title: 'Hausverwalter anrufen' },
    ]);
  });
});
