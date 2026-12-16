import { ChangeDetectionStrategy, Component, computed, inject, resource } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';

import { Api, MailboxResponse, listMailboxes } from '../../api';
import { MailboxDialog, MailboxDialogData, MailboxDialogResult } from '../mail/mailbox-dialog';
import { dialogSize } from '../../core/dialog/dialog-size';

/**
 * The shared mailboxes of the organization (requirement 158), for administrators: connect, change, remove. Own
 * mailboxes are managed in the inbox.
 */
@Component({
  selector: 'ot-mailbox-settings-section',
  imports: [MatButtonModule, MatIconModule, TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section data-testid="mailbox-settings" *transloco="let t; read: 'mail.settings'">
      <h2 id="mailboxes">{{ t('title') }}</h2>
      <p class="hint">{{ t('hint') }}</p>
      <ul class="mailboxes">
        @for (m of shared(); track m.id) {
          <li [attr.data-testid]="'shared-mailbox-' + m.id">
            <mat-icon>{{ m.lastProblem ? 'error' : 'mail' }}</mat-icon>
            <span class="name">
              {{ m.displayName || m.address }}
              <span class="hint"
                >{{ m.address }} ·
                @if (m.lastProblem) {
                  {{ t('status.problem', { problem: m.lastProblem }) }}
                } @else if (m.lastCheckedAt) {
                  {{ t('status.ok') }}
                } @else {
                  {{ t('status.unchecked') }}
                }
              </span>
            </span>
            <button matButton type="button" (click)="edit(m)">{{ t('edit') }}</button>
          </li>
        } @empty {
          <li class="hint">{{ t('none') }}</li>
        }
      </ul>
      <button matButton="outlined" type="button" data-testid="shared-mailbox-add" (click)="add()">
        <mat-icon>add_link</mat-icon>{{ t('add') }}
      </button>
    </section>
  `,
  styles: `
    .mailboxes {
      list-style: none;
      padding: 0;
    }
    li {
      display: flex;
      align-items: center;
      gap: var(--ot-space-2);
      padding: var(--ot-space-1) 0;
    }
    .name {
      flex: 1;
      display: flex;
      flex-direction: column;
      min-width: 0;
      overflow-wrap: anywhere;
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class MailboxSettingsSection {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);

  private readonly mailboxes = resource({ loader: () => this.api.invoke(listMailboxes) });
  protected readonly shared = computed(() =>
    this.mailboxes.hasValue() ? this.mailboxes.value().filter((m) => m.shared) : [],
  );

  protected add(): Promise<void> {
    return this.open({ mayShare: true, shared: true });
  }

  protected edit(mailbox: MailboxResponse): Promise<void> {
    return this.open({ mailbox, mayShare: true });
  }

  private async open(data: MailboxDialogData): Promise<void> {
    const result = await firstValueFrom(
      this.dialog
        .open<MailboxDialog, MailboxDialogData, MailboxDialogResult>(MailboxDialog, {
          data,
          ...dialogSize('m'),
        })
        .afterClosed(),
    );
    if (result) {
      this.mailboxes.reload();
    }
  }
}
