import { ChangeDetectionStrategy, Component, inject, input, resource } from '@angular/core';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { Router } from '@angular/router';
import { TranslocoDirective } from '@jsverse/transloco';

import { Api, ChangeResponse, getChangeInfo } from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { formatDateTime } from '../../core/format';
import { openHistory } from './history-panel';

/** Records with a detail page that show who created and last changed them. */
export type ChangeInfoTable = 'property' | 'unit' | 'contact' | 'lease' | 'ticket';

/**
 * "Created by … on … · Last changed by … on …" below the title of a detail page (requirement 046, decision 136): for
 * every staff role, without the changed values. Jobs appear as "System", tenants and owners as "Portal".
 */
@Component({
  selector: 'ot-change-info',
  imports: [MatIconModule, TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (info.hasValue() && info.value(); as i) {
      <p class="change-info" data-testid="change-info" *transloco="let t; currentLang as lang">
        @let changed = i.lastChanged && i.lastChanged.at !== i.created?.at ? i.lastChanged : null;
        @if (i.created; as c) {
          <span>{{
            t('audit.changeInfo.created', { who: who(c, t), when: formatDateTime(c.at, lang) })
          }}</span>
        }
        <!-- A record that was never changed after its creation shows only "Created". -->
        @if (changed; as l) {
          @if (i.created) {
            <span class="separator" aria-hidden="true">·</span>
          }
          <span>{{
            t('audit.changeInfo.changed', { who: who(l, t), when: formatDateTime(l.at, lang) })
          }}</span>
        }
        <!-- The history of the record for readers of the audit log (requirement 123: no longer a tab). -->
        @if (currentUser.canReadAuditLog()) {
          <!-- A separator only between two parts (requirement 131). -->
          @if (i.created || changed) {
            <span class="separator" aria-hidden="true">·</span>
          }
          <button type="button" class="history" data-testid="history-open" (click)="history()">
            <mat-icon aria-hidden="true">history</mat-icon>{{ t('audit.historyOpen') }}
          </button>
        }
      </p>
    }
  `,
  styles: `
    /* One line with one baseline: text, separators and the history link (requirement 131). */
    .change-info {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      column-gap: 6px;
      margin: 0 0 var(--ot-space-3);
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
    }
    .history {
      display: inline-flex;
      align-items: center;
      gap: 2px;
      padding: 0;
      border: none;
      background: none;
      color: var(--mat-sys-primary);
      font: inherit;
      line-height: inherit;
      /* A target of at least 24 px (WCAG 2.5.8). */
      min-height: 24px;
      white-space: nowrap;
      cursor: pointer;
    }
    .history:hover,
    .history:focus-visible {
      text-decoration: underline;
    }
    .history mat-icon {
      font-size: 1rem;
      width: 1rem;
      height: 1rem;
      line-height: 1rem;
    }
  `,
})
export class ChangeInfo {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly router = inject(Router);
  protected readonly currentUser = inject(CurrentUserService);

  readonly table = input.required<ChangeInfoTable>();
  readonly recordId = input.required<number>();

  protected readonly info = resource({
    params: () => ({ table: this.table(), id: this.recordId() }),
    loader: ({ params }) => this.api.invoke(getChangeInfo, params),
  });
  protected readonly formatDateTime = formatDateTime;

  protected who(change: ChangeResponse, t: (key: string) => string): string {
    switch (change.actor) {
      case 'USER':
        return change.userName ?? t('audit.changeInfo.unknownUser');
      case 'PORTAL':
        return t('audit.changeInfo.portal');
      default:
        return t('audit.changeInfo.system');
    }
  }

  /** After an undo the page shows the record again from the server (requirement 124). */
  protected history(): void {
    const ref = openHistory(this.dialog, { table: this.table(), recordId: this.recordId() });
    ref.afterClosed().subscribe(() => {
      if (ref.componentInstance.changed()) {
        const url = this.router.url;
        void this.router
          .navigateByUrl('/', { skipLocationChange: true })
          .then(() => this.router.navigateByUrl(url));
      }
    });
  }
}
