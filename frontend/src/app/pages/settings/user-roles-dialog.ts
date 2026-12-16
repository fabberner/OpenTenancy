import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatTooltipModule } from '@angular/material/tooltip';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { TranslocoDirective } from '@jsverse/transloco';

import {
  Api,
  changeUserRoles,
  createInvitation,
  createLocalUser,
  UserAccountResponse,
} from '../../api';
import { MAX_PASSWORD, MIN_PASSWORD } from '../../core/auth/password-dialog';
import { Role } from '../../core/auth/current-user.service';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { emailAddress, personName, validationMessage } from '../../core/forms/validation-messages';

/** All roles in the order of the permission matrix (requirement 022). */
export const ROLES: readonly Role[] = ['ADMIN', 'MANAGER', 'CLERK', 'ACCOUNTANT', 'READONLY'];

/**
 * The roles of "All roles" for small management companies (requirement 077, decision 246): READONLY adds nothing
 * to them.
 */
export const ALL_ROLES: readonly Role[] = ['ADMIN', 'MANAGER', 'CLERK', 'ACCOUNTANT'];

/** Whether the roles include all roles of "All roles". */
export function hasAllRoles(roles: readonly string[]): boolean {
  return ALL_ROLES.every((role) => roles.includes(role));
}

/** The roles to show as chips: "ALL" for all roles, else the roles in the order of the matrix. */
export function roleChips(roles: readonly string[]): string[] {
  return hasAllRoles(roles) ? ['ALL'] : ROLES.filter((role) => roles.includes(role));
}

/**
 * Invite a colleague (no user given), add a user with a first password in the desktop app (`local`, requirement
 * 100) or change the roles of a user.
 */
export interface UserRolesDialogData {
  readonly user?: UserAccountResponse;
  readonly local?: boolean;
}

@Component({
  selector: 'ot-user-roles-dialog',
  imports: [
    MatTooltipModule,
    ReactiveFormsModule,
    MatButtonModule,
    MatCheckboxModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>
        {{
          data.user
            ? t('users.roles.title', { name: data.user.displayName ?? '' })
            : data.local
              ? t('users.local.title')
              : t('users.invite.title')
        }}
      </h2>
      <mat-dialog-content class="content">
        @if (!data.user) {
          <p class="hint">{{ data.local ? t('users.local.hint') : t('users.invite.hint') }}</p>
          <mat-form-field>
            <mat-label>{{ t('users.fields.email') }}</mat-label>
            <input
              matInput
              type="email"
              [formControl]="email"
              data-testid="invite-email"
              required
            />
            @if (validationMessage(email.errors); as message) {
              <mat-error>{{ t(message.key, message.params) }}</mat-error>
            }
          </mat-form-field>
          @if (data.local) {
            <mat-form-field>
              <mat-label>{{ t('users.fields.name') }}</mat-label>
              <input matInput [formControl]="name" data-testid="local-user-name" required />
              @if (validationMessage(name.errors); as message) {
                <mat-error>{{ t(message.key, message.params) }}</mat-error>
              }
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('users.local.password') }}</mat-label>
              <input
                matInput
                type="password"
                autocomplete="new-password"
                [formControl]="password"
                data-testid="local-user-password"
                required
              />
              <mat-hint>{{ t('password.hint') }}</mat-hint>
              @if (validationMessage(password.errors); as message) {
                <mat-error>{{ t(message.key, message.params) }}</mat-error>
              }
            </mat-form-field>
          }
        }
        <fieldset class="roles">
          <legend>{{ t('users.fields.roles') }}</legend>
          <mat-checkbox
            class="all"
            [checked]="all()"
            [indeterminate]="some()"
            (change)="toggleAll($event.checked)"
            data-testid="role-ALL"
          >
            <span class="role">{{ t('users.roleNames.ALL') }}</span>
            <span class="role-hint">{{ t('users.roleHints.ALL') }}</span>
          </mat-checkbox>
          @for (role of roles; track role) {
            <mat-checkbox
              [checked]="selected().has(role)"
              (change)="toggle(role, $event.checked)"
              [attr.data-testid]="'role-' + role"
            >
              <span class="role">{{ t('users.roleNames.' + role) }}</span>
              <span class="role-hint">{{ t('users.roleHints.' + role) }}</span>
            </mat-checkbox>
          }
        </fieldset>
        <p class="hint" data-testid="roles-combine-hint">{{ t('users.roles.combine') }}</p>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
        <button
          matButton="filled"
          type="button"
          data-testid="user-roles-save"
          [disabled]="
            saving() ||
            selected().size === 0 ||
            (!data.user && email.invalid) ||
            (!data.user && data.local && (name.invalid || password.invalid))
          "
          disabledInteractive
          [matTooltip]="selected().size === 0 ? t('users.roles.chooseOne') : ''"
          (click)="save()"
        >
          {{
            data.user
              ? t('common.save')
              : data.local
                ? t('users.local.create')
                : t('users.invite.send')
          }}
        </button>
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .content {
      display: flex;
      flex-direction: column;
      min-width: min(28rem, 80vw);
    }
    .roles {
      display: flex;
      flex-direction: column;
      gap: var(--ot-space-1);
      border: none;
      padding: 0;
      margin: 0;
    }
    legend {
      font: var(--mat-sys-title-small);
      margin-bottom: var(--ot-space-1);
    }
    .role {
      font-weight: 500;
      margin-right: var(--ot-space-2);
    }
    .role-hint {
      color: var(--mat-sys-on-surface-variant);
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
    .all {
      border-bottom: 1px solid var(--mat-sys-outline-variant);
      padding-bottom: var(--ot-space-1);
    }
  `,
})
export class UserRolesDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly ref = inject<MatDialogRef<UserRolesDialog, boolean>>(MatDialogRef);
  protected readonly data = inject<UserRolesDialogData>(MAT_DIALOG_DATA);

  protected readonly roles = ROLES;
  protected readonly validationMessage = validationMessage;
  protected readonly email = new FormControl('', {
    nonNullable: true,
    validators: [Validators.required, emailAddress, Validators.maxLength(320)],
  });
  protected readonly name = new FormControl('', {
    nonNullable: true,
    validators: [Validators.required, personName, Validators.maxLength(200)],
  });
  protected readonly password = new FormControl('', {
    nonNullable: true,
    validators: [
      Validators.required,
      Validators.minLength(MIN_PASSWORD),
      Validators.maxLength(MAX_PASSWORD),
    ],
  });
  protected readonly selected = signal<ReadonlySet<Role>>(
    new Set(this.data.user?.roles ?? ['CLERK']),
  );
  protected readonly saving = signal(false);
  protected readonly all = computed(() => hasAllRoles([...this.selected()]));
  protected readonly some = computed(
    () => !this.all() && ALL_ROLES.some((role) => this.selected().has(role)),
  );

  /** Ticks or clears the four roles of "All roles"; READONLY stays as it is. */
  protected toggleAll(checked: boolean): void {
    const next = new Set(this.selected());
    ALL_ROLES.forEach((role) => (checked ? next.add(role) : next.delete(role)));
    this.selected.set(next);
  }

  protected toggle(role: Role, checked: boolean): void {
    const next = new Set(this.selected());
    if (checked) {
      next.add(role);
    } else {
      next.delete(role);
    }
    this.selected.set(next);
  }

  protected async save(): Promise<void> {
    const roles = ROLES.filter((role) => this.selected().has(role));
    this.saving.set(true);
    try {
      const user = this.data.user;
      if (user) {
        await this.api.invoke(changeUserRoles, {
          id: user.id,
          body: { roles, version: user.version },
        });
      } else if (this.data.local) {
        await this.api.invoke(createLocalUser, {
          body: {
            email: this.email.value.trim(),
            displayName: this.name.value.trim(),
            roles,
            password: this.password.value,
          },
        });
      } else {
        await this.api.invoke(createInvitation, {
          body: { email: this.email.value.trim(), roles },
        });
      }
      this.feedback.saved();
      this.ref.close(true);
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.ref.close(true));
    } finally {
      this.saving.set(false);
    }
  }
}
