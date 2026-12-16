import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MatDialog } from '@angular/material/dialog';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';

import {
  Api,
  InvitationResponse,
  UserAccountResponse,
  deactivateUser,
  listInvitations,
  listUserAccounts,
  resendInvitation,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { PasswordDialog } from '../../core/auth/password-dialog';
import { DESKTOP } from '../../core/runtime-config';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { UserRolesDialog } from './user-roles-dialog';
import { UsersPage } from './users-page';
import { findWithMenus } from '../../testing/menu-items';

const users: UserAccountResponse[] = [
  {
    id: 1,
    displayName: 'Alice Admin',
    email: 'alice@example.com',
    status: 'ACTIVE',
    roles: ['ADMIN'],
    lastLoginAt: '2026-11-19T09:05:00Z',
    language: 'en',
    version: 0,
  },
  {
    id: 2,
    displayName: 'Clara Clerk',
    email: 'clara@example.com',
    status: 'ACTIVE',
    roles: ['READONLY', 'CLERK'],
    version: 3,
  },
  { id: 3, email: 'old@example.com', status: 'DEACTIVATED', roles: ['MANAGER'], version: 1 },
];
const invitations: InvitationResponse[] = [
  {
    id: 7,
    email: 'trainee@example.com',
    roles: ['READONLY'],
    expiresAt: '2099-01-01T00:00:00Z',
    createdAt: '2026-11-19T09:00:00Z',
    undelivered: true,
  },
  {
    id: 8,
    email: 'late@example.com',
    roles: ['CLERK'],
    expiresAt: '2020-01-01T00:00:00Z',
    createdAt: '2019-12-25T09:00:00Z',
    undelivered: false,
  },
];

describe('UsersPage', () => {
  const feedback = { saved: vi.fn(), failed: vi.fn() };
  const dialog = { open: vi.fn() };
  let api: { invoke: ReturnType<typeof vi.fn> };

  async function render(desktop = false) {
    api = {
      invoke: vi.fn((fn: unknown) =>
        Promise.resolve(
          fn === listUserAccounts ? users : fn === listInvitations ? invitations : undefined,
        ),
      ),
    };
    await TestBed.configureTestingModule({
      imports: [UsersPage, translocoTesting()],
      providers: [
        provideRouter([]),
        { provide: Api, useValue: api },
        { provide: SaveFeedback, useValue: feedback },
        { provide: MatDialog, useValue: dialog },
        { provide: CurrentUserService, useValue: { userId: signal(1) } },
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
        { provide: DESKTOP, useValue: desktop },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(UsersPage);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => findWithMenus(element, id, () => fixture.detectChanges());
    return { fixture, element, byTestId };
  }

  it('lists users with roles in matrix order, status and open invitations', async () => {
    const { byTestId } = await render();

    const table = byTestId('user-table')!.textContent!;
    expect(table).toContain('Alice Admin');
    expect(table).toContain('clara@example.com');
    expect(table).toMatch(/Clerk\s*Read only/);
    expect(table).toContain('(not logged in yet)');
    expect(byTestId('user-status-3')?.textContent).toContain('Deactivated');
    // Requirement 087: the UI language each user chose, otherwise the organization's.
    expect(byTestId('user-language-1')?.textContent).toContain('English');
    expect(byTestId('user-language-2')?.textContent).toContain('as organization');
    // Administrators cannot deactivate themselves; deactivated users can be reactivated.
    expect(byTestId('user-deactivate-1')).toBeNull();
    expect(byTestId('user-deactivate-2')).not.toBeNull();
    expect(byTestId('user-reactivate-3')).not.toBeNull();

    const open = byTestId('invitation-table')!.textContent!;
    expect(open).toContain('trainee@example.com');
    expect(open).toContain('Expired – send again');
    // Requirement 209: the email with the link did not arrive.
    expect(byTestId('invitation-undelivered-7')?.textContent).toContain('Invitation not delivered');
    expect(byTestId('invitation-undelivered-8')).toBeNull();
  });

  it('deactivates after confirmation and sends invitations again', async () => {
    dialog.open.mockReturnValue({ afterClosed: () => of(true) });
    const { fixture, byTestId } = await render();

    byTestId('user-deactivate-2')!.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(deactivateUser, { id: 2, body: { version: 3 } });

    byTestId('invitation-resend-8')!.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(resendInvitation, { id: 8 });
    expect(feedback.saved).toHaveBeenCalled();
  });

  it('opens the role dialog for invitations and role changes', async () => {
    dialog.open.mockReturnValue({ afterClosed: () => of(false) });
    const { fixture, byTestId } = await render();

    byTestId('user-invite')!.click();
    byTestId('user-roles-2')!.click();
    await fixture.whenStable();

    expect(dialog.open).toHaveBeenCalledWith(UserRolesDialog, { data: { local: false } });
    expect(dialog.open).toHaveBeenCalledWith(UserRolesDialog, { data: { user: users[1] } });
  });

  it('adds users with a password instead of invitations in the desktop app (requirement 100)', async () => {
    dialog.open.mockReturnValue({ afterClosed: () => of(false) });
    const { fixture, byTestId } = await render(true);

    expect(byTestId('invitation-table')).toBeNull();
    expect(byTestId('no-invitations')).toBeNull();
    expect(api.invoke).not.toHaveBeenCalledWith(listInvitations);
    expect(byTestId('user-invite')!.textContent).toContain('New user');

    byTestId('user-invite')!.click();
    byTestId('user-password-2')!.click();
    await fixture.whenStable();

    expect(dialog.open).toHaveBeenCalledWith(UserRolesDialog, { data: { local: true } });
    expect(dialog.open).toHaveBeenCalledWith(PasswordDialog, {
      data: { user: { id: 2, name: 'Clara Clerk' } },
    });
  });

  it('has no password buttons on a server', async () => {
    const { byTestId } = await render();
    expect(byTestId('user-password-2')).toBeNull();
  });
});
