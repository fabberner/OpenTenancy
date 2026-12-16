import { ChangeDetectionStrategy, Component, inject, input, resource, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import {
  Api,
  deactivatePortalAccount,
  downloadDocument,
  getContactPortalStatus,
  inviteContactToPortal,
  writePortalAccessLetter,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { confirm } from '../../core/dialog/confirm-dialog';
import { formatDateTime, formatInstantDate } from '../../core/format';
import { saveFile } from '../../core/files/save-file';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { HelpLink } from '../../help/help-link';
import { Avatar } from '../../core/avatar/avatar';
import { SectionHeader } from '../../core/layout/section-header';

/**
 * Portal access of a contact for staff (requirement 027): status of the account, invitation by email, the access code
 * letter (requirement 150: written from its template, downloaded and filed with the contact), deactivation.
 */
@Component({
  selector: 'ot-portal-access-section',
  imports: [SectionHeader, Avatar, HelpLink, MatButtonModule, MatIconModule, TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; read: 'portal.staff'">
      <section class="card" data-testid="portal-access-section">
        <ot-section-header>
          <div class="ot-title">
            <h2>{{ t('title') }}</h2>
            <ot-help-link chapter="portals-staff" anchor="invite" />
          </div>
          <div class="actions">
            @if (
              currentUser.canInvitePortal() &&
              status.hasValue() &&
              status.value().status !== 'ACTIVE'
            ) {
              @if (hasEmail()) {
                <button
                  matButton
                  type="button"
                  data-testid="portal-invite"
                  [disabled]="busy()"
                  (click)="invite()"
                >
                  <mat-icon>forward_to_inbox</mat-icon>{{ t('invite') }}
                </button>
              }
              <button
                matButton
                type="button"
                data-testid="portal-code"
                [disabled]="busy()"
                (click)="writeLetter()"
              >
                <mat-icon>key</mat-icon>{{ t('createCode') }}
              </button>
            }
            @if (
              currentUser.canAdministerPortal() &&
              status.hasValue() &&
              status.value().status === 'ACTIVE'
            ) {
              <button
                matButton
                type="button"
                data-testid="portal-deactivate"
                [disabled]="busy()"
                (click)="deactivate()"
              >
                <mat-icon>person_off</mat-icon>{{ t('deactivate') }}
              </button>
            }
          </div>
        </ot-section-header>
        @if (status.hasValue()) {
          @let s = status.value();
          <p data-testid="portal-status" class="person">
            @if (s.status === 'ACTIVE') {
              <ot-avatar [contactId]="contactId()" [name]="contactName()" [size]="32" />
            }
            @switch (s.status) {
              @case ('ACTIVE') {
                {{ t('active', { date: date(s.activatedAt) }) }}
                @if (s.lastLoginAt) {
                  · {{ t('lastLogin', { date: dateTime(s.lastLoginAt) }) }}
                }
              }
              @case ('DEACTIVATED') {
                {{
                  t('deactivated.' + (s.deactivation ?? 'STAFF'), { date: date(s.deactivatedAt) })
                }}
              }
              @default {
                {{ t('none') }}
              }
            }
          </p>
          @if (s.openAccessKind && s.openAccessExpiresAt) {
            <p data-testid="portal-open-access">
              {{ t('open.' + s.openAccessKind, { date: date(s.openAccessExpiresAt) }) }}
            </p>
          }
        }
        @if (letterWritten()) {
          <p class="code" role="status" data-testid="portal-letter-written">
            {{ t('letterWritten') }}
          </p>
        }
      </section>
    </ng-container>
  `,
  styles: `
    .card {
      margin-top: var(--ot-space-4);
      max-width: 60rem;
    }
    .actions {
      display: flex;
      flex-wrap: wrap;
      gap: var(--ot-space-1);
    }
    .code {
      padding: var(--ot-space-3) var(--ot-space-4);
      border-radius: 8px;
      background: var(--mat-sys-secondary-container);
    }
    .value {
      font: var(--mat-sys-headline-small);
      letter-spacing: 0.1em;
      user-select: all;
    }
    .hint {
      font: var(--mat-sys-body-small);
    }
  `,
})
export class PortalAccessSection {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly feedback = inject(SaveFeedback);
  private readonly transloco = inject(TranslocoService);
  protected readonly currentUser = inject(CurrentUserService);

  readonly contactId = input.required<number>();
  /** For the initials next to the status when the portal user has no picture (requirement 112). */
  readonly contactName = input<string | null>(null);
  /** Invitations go by email; without address only the access code is offered. */
  readonly hasEmail = input(false);

  protected readonly status = resource({
    params: () => ({ contactId: this.contactId() }),
    loader: ({ params }) => this.api.invoke(getContactPortalStatus, params),
  });
  protected readonly busy = signal(false);
  protected readonly letterWritten = signal(false);

  protected async invite(): Promise<void> {
    await this.run(async () => {
      this.status.set(
        await this.api.invoke(inviteContactToPortal, { contactId: this.contactId() }),
      );
      this.letterWritten.set(false);
      this.feedback.saved();
    });
  }

  /** Writes the access code letter, downloads its PDF for printing and shows that it is filed (requirement 150). */
  protected async writeLetter(): Promise<void> {
    await this.run(async () => {
      const written = await this.api.invoke(writePortalAccessLetter, {
        contactId: this.contactId(),
      });
      this.letterWritten.set(true);
      this.status.reload();
      if (written.letter.documentId) {
        saveFile(
          await this.api.invoke(downloadDocument, { id: written.letter.documentId }),
          `${written.letter.subject}.pdf`,
        );
      }
    });
  }

  protected async deactivate(): Promise<void> {
    const version = this.status.hasValue() ? this.status.value().version : undefined;
    if (
      version === undefined ||
      version === null ||
      !(await confirm(this.dialog, {
        titleKey: 'portal.staff.deactivateTitle',
        messageKey: 'portal.staff.deactivateMessage',
        confirmKey: 'portal.staff.deactivate',
      }))
    ) {
      return;
    }
    await this.run(async () => {
      this.status.set(
        await this.api.invoke(deactivatePortalAccount, {
          contactId: this.contactId(),
          body: { version },
        }),
      );
    });
  }

  protected date(value: string | null | undefined): string {
    return formatInstantDate(value, this.transloco.getActiveLang());
  }

  protected dateTime(value: string | null | undefined): string {
    return formatDateTime(value, this.transloco.getActiveLang());
  }

  private async run(action: () => Promise<void>): Promise<void> {
    this.busy.set(true);
    try {
      await action();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.status.reload());
    } finally {
      this.busy.set(false);
    }
  }
}
