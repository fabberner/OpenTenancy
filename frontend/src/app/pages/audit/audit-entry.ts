import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  output,
  signal,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import { Api, AuditEntryResponse, FieldChangeResponse, undoAuditEntry } from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { Avatar } from '../../core/avatar/avatar';
import { confirm } from '../../core/dialog/confirm-dialog';
import { formatDateTime } from '../../core/format';
import { problemOf } from '../../core/forms/problem';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { fieldLabel, formatAuditValue, visibleChanges } from './audit-format';
import { Notify } from '../../core/notify';

/**
 * One entry of the audit log (requirements 025, 124): who, when, what in words, and the changed fields with their form
 * labels and formatted old and new values. Administrators undo a change of master data from here.
 */
@Component({
  selector: 'ot-audit-entry',
  imports: [Avatar, MatButtonModule, MatIconModule, TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      @let e = entry();
      <div class="head">
        <span class="time">{{ formatDateTime(e.occurredAt, lang) }}</span>
        <span class="user">
          <!-- Requirement 221 (L59): the picture or initials of who changed it; system entries have none. -->
          @if (e.portalContactId) {
            <ot-avatar
              [contactId]="e.portalContactId"
              [name]="t('audit.portalUser', { id: e.portalContactId })"
              [size]="24"
              data-testid="audit-avatar"
            />
            {{ t('audit.portalUser', { id: e.portalContactId }) }}
          } @else if (e.userId) {
            <ot-avatar
              [userId]="e.userId"
              [name]="e.userName"
              [size]="24"
              data-testid="audit-avatar"
            />
            {{ e.userName ?? t('audit.system') }}
          } @else {
            {{ e.userName ?? t('audit.system') }}
          }
        </span>
        <span class="action" [attr.data-action]="e.action">{{
          t('audit.actions.' + e.action)
        }}</span>
        <span class="object">
          {{ t('audit.tables.' + e.table) }}
          {{
            e.recordLabel ??
              (e.recordId !== undefined && e.recordId !== null ? '#' + e.recordId : '')
          }}
        </span>
        <!-- Requirement 132: an undone entry says so and offers no undo. -->
        @if (e.undoneAt) {
          <span class="undone" [attr.data-testid]="'audit-undone-' + e.id">
            <mat-icon aria-hidden="true">undo</mat-icon>
            {{
              e.undoneByName
                ? t('audit.undo.undoneBy', {
                    name: e.undoneByName,
                    when: formatDateTime(e.undoneAt, lang),
                  })
                : t('audit.undo.undoneAt', { when: formatDateTime(e.undoneAt, lang) })
            }}
          </span>
        }
        @if (canUndo()) {
          <button
            matButton
            type="button"
            class="undo"
            [disabled]="busy()"
            [attr.data-testid]="'audit-undo-' + e.id"
            (click)="undo()"
          >
            <mat-icon>undo</mat-icon>
            {{ t('audit.undo.action') }}
          </button>
        }
      </div>
      @if (changes().length) {
        <table class="changes">
          @for (c of changes(); track c.field) {
            <tr>
              <th scope="row" class="field">{{ fieldLabel(c.field, t) }}</th>
              @if (e.action === 'UPDATE' || e.action === 'UNDO') {
                <td class="old">{{ value(c, 'old', t, lang) }}</td>
                <td class="arrow" aria-hidden="true">→</td>
              }
              <td class="new">
                {{ value(c, e.action === 'DELETE' ? 'old' : 'new', t, lang) }}
              </td>
            </tr>
          }
        </table>
      }
    </ng-container>
  `,
  styles: `
    .head {
      display: flex;
      flex-wrap: wrap;
      gap: var(--ot-space-3);
      align-items: baseline;
    }
    .time,
    .field {
      color: var(--mat-sys-on-surface-variant);
    }
    .user {
      display: inline-flex;
      align-items: center;
      gap: var(--ot-space-1);
      align-self: center;
    }
    .action {
      font-weight: 500;
    }
    .action[data-action='DELETE'] {
      color: var(--mat-sys-error);
    }
    .undo,
    .undone {
      margin-inline-start: auto;
    }
    .undone {
      display: inline-flex;
      align-items: center;
      gap: var(--ot-space-1);
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
    }
    .undone mat-icon {
      font-size: 1rem;
      width: 1rem;
      height: 1rem;
    }
    .changes {
      margin: var(--ot-space-1) 0 0 var(--ot-space-4);
      border-collapse: collapse;
      font: var(--mat-sys-body-small);
    }
    .changes th,
    .changes td {
      padding: 0.125rem var(--ot-space-2) 0.125rem 0;
      vertical-align: top;
      overflow-wrap: anywhere;
      text-align: start;
      font-weight: normal;
    }
    .old {
      text-decoration: line-through;
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class AuditEntry {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly feedback = inject(SaveFeedback);
  private readonly transloco = inject(TranslocoService);
  private readonly currentUser = inject(CurrentUserService);
  private readonly notify = inject(Notify);

  readonly entry = input.required<AuditEntryResponse>();
  /** After an undo: the history reloads. */
  readonly undone = output<void>();
  /** A field was changed again later: the history shows that later entry (requirement 132). */
  readonly later = output<number>();

  protected readonly busy = signal(false);
  protected readonly changes = computed(() => visibleChanges(this.entry().changes));
  protected readonly canUndo = computed(
    () => this.currentUser.canUndoAudit() && (this.entry().undoableFields ?? []).length > 0,
  );
  protected readonly formatDateTime = formatDateTime;
  protected readonly fieldLabel = fieldLabel;

  protected value(
    change: FieldChangeResponse,
    side: 'old' | 'new',
    t: (key: string, params?: Record<string, unknown>) => string,
    language: string,
  ): string {
    return formatAuditValue(side === 'old' ? change.oldValue : change.newValue, t, {
      table: this.entry().table,
      field: change.field,
      label: side === 'old' ? change.oldLabel : change.newLabel,
      language,
    });
  }

  /** Requirement 124: sets the undoable fields back after a confirmation that lists them. */
  protected async undo(): Promise<void> {
    const e = this.entry();
    const t = (key: string, params?: Record<string, unknown>) =>
      this.transloco.translate(key, params);
    const language = this.transloco.getActiveLang();
    const undoable = new Set(e.undoableFields);
    const back = visibleChanges(e.changes)
      .filter((c) => undoable.has(c.field))
      .map((c) => `${fieldLabel(c.field, t)} = ${this.value(c, 'old', t, language)}`)
      .join(', ');
    const kept = visibleChanges(e.changes)
      .filter((c) => !undoable.has(c.field))
      .map((c) => fieldLabel(c.field, t));
    const confirmed = await confirm(this.dialog, {
      titleKey: 'audit.undo.title',
      messageKey: 'audit.undo.message',
      messageParams: {
        fields: back,
        kept: kept.length ? t('audit.undo.kept', { fields: kept.join(', ') }) : '',
      },
      confirmKey: 'audit.undo.confirm',
    });
    if (!confirmed) {
      return;
    }
    this.busy.set(true);
    try {
      await this.api.invoke(undoAuditEntry, { id: e.id });
      this.feedback.saved();
      this.undone.emit();
    } catch (error) {
      const problem = problemOf(error) as
        { code?: string; field?: string; laterEntryId?: number } | undefined;
      if (problem?.code === 'AUDIT_CHANGED_AGAIN' && problem.field) {
        // Requirement 132: name the field and show the later change, which has to be undone first.
        this.notify.error(t('audit.undo.changedAgain', { field: fieldLabel(problem.field, t) }));
        if (problem.laterEntryId) {
          this.later.emit(problem.laterEntryId);
        }
      } else {
        this.feedback.failed(error, undefined, () => this.undone.emit());
      }
    } finally {
      this.busy.set(false);
    }
  }
}
