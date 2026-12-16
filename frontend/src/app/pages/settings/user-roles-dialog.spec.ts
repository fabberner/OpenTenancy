import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';

import {
  Api,
  UserAccountResponse,
  changeUserRoles,
  createInvitation,
  createLocalUser,
} from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { UserRolesDialog, UserRolesDialogData, roleChips } from './user-roles-dialog';
import { isDisabled } from '../../../testing/disabled';

describe('UserRolesDialog', () => {
  const ref = { close: vi.fn() };
  const feedback = { saved: vi.fn(), failed: vi.fn() };
  let api: { invoke: ReturnType<typeof vi.fn> };

  async function render(data: UserRolesDialogData) {
    ref.close.mockReset();
    api = { invoke: vi.fn().mockResolvedValue({}) };
    await TestBed.configureTestingModule({
      imports: [UserRolesDialog, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: SaveFeedback, useValue: feedback },
        { provide: MatDialogRef, useValue: ref },
        { provide: MAT_DIALOG_DATA, useValue: data },
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(UserRolesDialog);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    const check = async (role: string) => {
      byTestId(`role-${role}`)!.querySelector('input')!.click();
      await fixture.whenStable();
    };
    return { fixture, byTestId, check };
  }

  it('invites with email and roles; clerk is preselected', async () => {
    const { fixture, byTestId, check } = await render({});
    const email = byTestId('invite-email') as HTMLInputElement;
    email.value = ' clara@example.com ';
    email.dispatchEvent(new Event('input'));
    await check('ACCOUNTANT');

    byTestId('user-roles-save')!.click();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(createInvitation, {
      body: { email: 'clara@example.com', roles: ['CLERK', 'ACCOUNTANT'] },
    });
    expect(ref.close).toHaveBeenCalledWith(true);
  });

  it('adds a user with name and first password in the desktop app (requirement 100)', async () => {
    const { fixture, byTestId } = await render({ local: true });
    const type = async (id: string, value: string) => {
      const input = byTestId(id) as HTMLInputElement;
      input.value = value;
      input.dispatchEvent(new Event('input'));
      await fixture.whenStable();
    };
    expect(fixture.nativeElement.textContent).toContain('New user');
    const save = byTestId('user-roles-save') as HTMLButtonElement;
    await type('invite-email', 'clara@example.com');
    await type('local-user-name', 'Clara Clerk');
    await type('local-user-password', 'short');
    expect(isDisabled(save)).toBe(true);
    await type('local-user-password', 'clara-password-1');
    expect(isDisabled(save)).toBe(false);

    save.click();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(createLocalUser, {
      body: {
        email: 'clara@example.com',
        displayName: 'Clara Clerk',
        roles: ['CLERK'],
        password: 'clara-password-1',
      },
    });
    expect(ref.close).toHaveBeenCalledWith(true);
  });

  it('"All roles" ticks the four roles and is cleared when one is unticked (requirement 077)', async () => {
    const { fixture, byTestId, check } = await render({});
    const all = () => byTestId('role-ALL')!.querySelector('input') as HTMLInputElement;
    expect(all().checked).toBe(false);
    expect(byTestId('roles-combine-hint')).not.toBeNull();

    await check('ALL');
    for (const role of ['ADMIN', 'MANAGER', 'CLERK', 'ACCOUNTANT']) {
      expect((byTestId(`role-${role}`)!.querySelector('input') as HTMLInputElement).checked).toBe(
        true,
      );
    }
    expect(all().checked).toBe(true);
    expect((byTestId('role-READONLY')!.querySelector('input') as HTMLInputElement).checked).toBe(
      false,
    );

    await check('CLERK');
    expect(all().checked).toBe(false);
    expect(all().indeterminate).toBe(true);

    await check('CLERK');
    const email = byTestId('invite-email') as HTMLInputElement;
    email.value = 'owner@example.com';
    email.dispatchEvent(new Event('input'));
    await fixture.whenStable();
    byTestId('user-roles-save')!.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(createInvitation, {
      body: { email: 'owner@example.com', roles: ['ADMIN', 'MANAGER', 'CLERK', 'ACCOUNTANT'] },
    });
  });

  it('shows one chip for all roles, also with read only', () => {
    expect(roleChips(['CLERK', 'ADMIN'])).toEqual(['ADMIN', 'CLERK']);
    expect(roleChips(['ACCOUNTANT', 'ADMIN', 'MANAGER', 'CLERK', 'READONLY'])).toEqual(['ALL']);
  });

  it('changes the roles of a user with its version and needs at least one role', async () => {
    const user = { id: 2, status: 'ACTIVE', roles: ['MANAGER'], version: 4 } as UserAccountResponse;
    const { fixture, byTestId, check } = await render({ user });
    expect(byTestId('invite-email')).toBeNull();

    await check('MANAGER');
    expect(isDisabled(byTestId('user-roles-save'))).toBe(true);
    await check('ADMIN');
    byTestId('user-roles-save')!.click();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(changeUserRoles, {
      id: 2,
      body: { roles: ['ADMIN'], version: 4 },
    });
  });
});
