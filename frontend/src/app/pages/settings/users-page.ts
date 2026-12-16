import { ChangeDetectionStrategy, Component, inject, resource, signal } from '@angular/core';
import { MatMenuModule } from '@angular/material/menu';
import { MatButtonModule } from '@angular/material/button';
import { MatChipsModule } from '@angular/material/chips';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSortModule } from '@angular/material/sort';
import { MatTableModule } from '@angular/material/table';
import { MatTooltipModule } from '@angular/material/tooltip';

import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';

import {
  Api,
  InvitationResponse,
  UserAccountResponse,
  deactivateUser,
  deleteUserPicture,
  listInvitations,
  listUserAccounts,
  reactivateUser,
  resendInvitation,
  withdrawInvitation,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { PasswordDialog, PasswordDialogData } from '../../core/auth/password-dialog';
import { DESKTOP } from '../../core/runtime-config';
import { confirm } from '../../core/dialog/confirm-dialog';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { formatDateTime } from '../../core/format';
import { translatedOptions } from '../../core/list/filter-options';
import { LIST_TOOLBAR } from '../../core/list/list-toolbar';
import { LocalListSpec, localPage } from '../../core/list/local-page';
import { PagedList } from '../../core/list/paged-list';
import { ROLES, UserRolesDialog, UserRolesDialogData, roleChips } from './user-roles-dialog';
import { HelpLink } from '../../help/help-link';
import { Flag } from '../../core/i18n/flag';
import { Avatar } from '../../core/avatar/avatar';
import { Avatars } from '../../core/avatar/avatars';
import { Status } from '../../core/status/status';
import { EmptyState } from '../../core/layout/empty-state';
import { PageHeader } from '../../core/layout/page-header';

const STATUSES = ['ACTIVE', 'DEACTIVATED'];
const USER_LIST: LocalListSpec<UserAccountResponse> = {
  search: (u) => `${u.displayName ?? ''} ${u.email}`,
  filters: {
    role: (u, values) => u.roles.some((role) => values.includes(role)),
    status: (u, values) => values.includes(u.status),
  },
  sort: {
    name: (u) => u.displayName,
    email: (u) => u.email,
    status: (u) => u.status,
    lastLogin: (u) => u.lastLoginAt,
    language: (u) => u.language ?? '',
  },
};

/**
 * User administration for administrators (requirement 022): users with roles and status, open invitations; invite,
 * change roles, deactivate and reactivate. In the desktop app users are added with a first password instead
 * (requirement 100).
 */
@Component({
  selector: 'ot-users-page',
  imports: [
    MatMenuModule,
    PageHeader,
    EmptyState,
    Status,
    Avatar,
    Flag,
    LIST_TOOLBAR,
    MatSortModule,
    HelpLink,
    MatButtonModule,
    MatChipsModule,
    MatIconModule,
    MatProgressBarModule,
    MatTableModule,
    MatTooltipModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './users-page.html',
  styleUrl: './users-page.scss',
})
export class UsersPage {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly feedback = inject(SaveFeedback);
  protected readonly currentUser = inject(CurrentUserService);
  protected readonly avatars = inject(Avatars);

  protected readonly users = resource({ loader: () => this.api.invoke(listUserAccounts) });
  /** The desktop app has local users with passwords instead of invitations (requirement 100). */
  protected readonly desktop = inject(DESKTOP);
  protected readonly invitations = resource({
    loader: () =>
      this.desktop ? Promise.resolve([] as InvitationResponse[]) : this.api.invoke(listInvitations),
  });
  protected readonly busy = signal(false);
  private readonly transloco = inject(TranslocoService);
  /** The users, searched, filtered and sorted in the browser (an organization has few users). */
  protected readonly list = new PagedList<
    UserAccountResponse,
    { rows: readonly UserAccountResponse[] }
  >(
    ({ rows, ...query }) => Promise.resolve(localPage(rows, query, USER_LIST, false)),
    () => ({ rows: this.users.hasValue() ? this.users.value() : [] }),
    {
      filters: ['role', 'status'],
      url: true,
      allowed: { role: ROLES, status: STATUSES },
      sortable: Object.keys(USER_LIST.sort ?? {}),
      defaultSort: 'name',
    },
  );
  protected readonly roleOptions = translatedOptions(this.transloco, ROLES, 'users.roleNames.');
  protected readonly statusOptions = translatedOptions(this.transloco, STATUSES, 'users.statuses.');
  protected readonly userColumns = [
    'name',
    'email',
    'roles',
    'status',
    'language',
    'lastLogin',
    'actions',
  ];
  protected readonly invitationColumns = ['email', 'roles', 'expires', 'actions'];
  protected readonly formatDateTime = formatDateTime;

  /** Roles in the order of the matrix; "All roles" instead of four chips (requirement 077). */
  protected readonly chips = roleChips;

  protected expired(invitation: InvitationResponse): boolean {
    return new Date(invitation.expiresAt).getTime() < Date.now();
  }

  protected async invite(): Promise<void> {
    if (await this.openDialog({ local: this.desktop })) {
      this.invitations.reload();
      this.users.reload();
    }
  }

  /** A new password for a user of the desktop app; it also unlocks the login. */
  protected setPassword(user: UserAccountResponse): void {
    this.dialog.open<PasswordDialog, PasswordDialogData, boolean>(PasswordDialog, {
      data: { user: { id: user.id, name: user.displayName ?? user.email ?? '' } },
    });
  }

  protected async editRoles(user: UserAccountResponse): Promise<void> {
    if (await this.openDialog({ user })) {
      this.users.reload();
    }
  }

  protected async deactivate(user: UserAccountResponse): Promise<void> {
    const confirmed = await confirm(this.dialog, {
      titleKey: 'users.deactivate.title',
      messageKey: 'users.deactivate.message',
      messageParams: { name: user.displayName ?? user.email ?? '' },
      confirmKey: 'users.deactivate.action',
    });
    if (confirmed) {
      await this.run(() =>
        this.api.invoke(deactivateUser, { id: user.id, body: { version: user.version } }),
      );
    }
  }

  protected async removePicture(user: UserAccountResponse): Promise<void> {
    const confirmed = await confirm(this.dialog, {
      titleKey: 'profilePicture.removeOther.title',
      messageKey: 'profilePicture.removeOther.message',
      messageParams: { name: user.displayName ?? user.email ?? '' },
      confirmKey: 'profilePicture.remove',
    });
    if (confirmed) {
      await this.run(() => this.api.invoke(deleteUserPicture, { id: user.id }));
      this.avatars.reload();
    }
  }

  protected async reactivate(user: UserAccountResponse): Promise<void> {
    await this.run(() =>
      this.api.invoke(reactivateUser, { id: user.id, body: { version: user.version } }),
    );
  }

  protected async resend(invitation: InvitationResponse): Promise<void> {
    await this.run(() => this.api.invoke(resendInvitation, { id: invitation.id }));
  }

  protected async withdraw(invitation: InvitationResponse): Promise<void> {
    const confirmed = await confirm(this.dialog, {
      titleKey: 'users.withdraw.title',
      messageKey: 'users.withdraw.message',
      messageParams: { email: invitation.email },
      confirmKey: 'users.withdraw.action',
    });
    if (confirmed) {
      await this.run(() => this.api.invoke(withdrawInvitation, { id: invitation.id }));
    }
  }

  private async openDialog(data: UserRolesDialogData): Promise<boolean> {
    const ref = this.dialog.open<UserRolesDialog, UserRolesDialogData, boolean>(UserRolesDialog, {
      data,
    });
    return (await firstValueFrom(ref.afterClosed())) === true;
  }

  private async run(action: () => Promise<unknown>): Promise<void> {
    this.busy.set(true);
    try {
      await action();
      this.feedback.saved();
    } catch (error) {
      this.feedback.failed(error, undefined, () => undefined);
    } finally {
      this.busy.set(false);
      this.users.reload();
      this.invitations.reload();
    }
  }
}
