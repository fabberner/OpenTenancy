import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';

import { Api, changeOwnPassword, resetLocalPassword } from '../../api';
import { SaveFeedback } from '../forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { PasswordDialog, PasswordDialogData } from './password-dialog';

describe('PasswordDialog', () => {
  const feedback = { saved: vi.fn(), failed: vi.fn() };
  const ref = { close: vi.fn() };
  let api: { invoke: ReturnType<typeof vi.fn> };

  async function render(data: PasswordDialogData) {
    api = { invoke: vi.fn().mockResolvedValue(undefined) };
    await TestBed.configureTestingModule({
      imports: [PasswordDialog, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: SaveFeedback, useValue: feedback },
        { provide: MatDialogRef, useValue: ref },
        { provide: MAT_DIALOG_DATA, useValue: data },
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(PasswordDialog);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    const type = async (id: string, value: string) => {
      const input = byTestId(id) as HTMLInputElement;
      input.value = value;
      input.dispatchEvent(new Event('input'));
      await fixture.whenStable();
    };
    return { fixture, byTestId, type };
  }

  it('changes the own password after checking length and repetition', async () => {
    const { fixture, byTestId, type } = await render({});
    const save = byTestId('password-save') as HTMLButtonElement;

    await type('password-current', 'old-password');
    await type('password-new', 'too-short');
    await type('password-repeat', 'too-short');
    expect(save.disabled).toBe(true);

    await type('password-new', 'a-long-new-password');
    await type('password-repeat', 'a-long-new-passwort');
    expect(byTestId('password-mismatch')).not.toBeNull();
    expect(save.disabled).toBe(true);

    await type('password-repeat', 'a-long-new-password');
    expect(byTestId('password-mismatch')).toBeNull();
    save.click();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(changeOwnPassword, {
      body: { currentPassword: 'old-password', newPassword: 'a-long-new-password' },
    });
    expect(feedback.saved).toHaveBeenCalled();
    expect(ref.close).toHaveBeenCalledWith(true);
  });

  it('sets a new password for a user without asking for the current one', async () => {
    const { fixture, byTestId, type } = await render({ user: { id: 4, name: 'Clara Clerk' } });

    expect(byTestId('password-current')).toBeNull();
    expect(fixture.nativeElement.textContent).toContain('New password for Clara Clerk');
    await type('password-new', 'clara-new-password');
    await type('password-repeat', 'clara-new-password');
    byTestId('password-save')!.click();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(resetLocalPassword, {
      id: 4,
      body: { password: 'clara-new-password' },
    });
  });
});
