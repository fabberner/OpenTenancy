import { ChangeDetectionStrategy, Component, inject, resource, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import {
  MAT_DIALOG_DATA,
  MatDialog,
  MatDialogModule,
  MatDialogRef,
} from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective } from '@jsverse/transloco';

import { Api, getRecordHistory } from '../../api';
import { AuditEntry } from './audit-entry';
import { SectionHeader } from '../../core/layout/section-header';
import { EmptyState } from '../../core/layout/empty-state';

export interface HistoryPanelData {
  /** Table name of the record, e.g. `lease`. */
  readonly table: string;
  readonly recordId: number;
}

/**
 * The history of a record and its child records from the audit log (requirement 025), as a side panel opened from
 * the line "Created by … · last changed by …" (requirement 123); administrators only. Replaces the former history tab.
 */
@Component({
  selector: 'ot-history-panel',
  imports: [
    EmptyState,
    SectionHeader,
    AuditEntry,
    MatButtonModule,
    MatDialogModule,
    MatIconModule,
    MatProgressBarModule,
    MatTooltipModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <ot-section-header>
        <h2 mat-dialog-title>{{ t('audit.history') }}</h2>
        <button
          matIconButton
          type="button"
          mat-dialog-close
          [aria-label]="t('audit.close')"
          [matTooltip]="t('audit.close')"
          data-testid="history-close"
        >
          <mat-icon>close</mat-icon>
        </button>
      </ot-section-header>
      <mat-dialog-content data-testid="history">
        @if (entries.isLoading()) {
          <mat-progress-bar mode="indeterminate" />
        }
        @if (entries.hasValue()) {
          @for (e of entries.value(); track e.id) {
            <ot-audit-entry
              class="entry"
              [attr.id]="'audit-entry-' + e.id"
              [class.highlighted]="highlighted() === e.id"
              [entry]="e"
              (undone)="changed.set(true); entries.reload()"
              (later)="show($event)"
            />
          } @empty {
            <ot-empty-state [text]="t('audit.empty')" />
          }
        }
      </mat-dialog-content>
    </ng-container>
  `,
  styles: `
    :host {
      display: flex;
      flex-direction: column;
      height: 100%;
    }
    .entry {
      display: block;
      padding: var(--ot-space-2) 0;
      border-bottom: 1px solid var(--mat-sys-outline-variant);
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
    /* The later change that has to be undone first (requirement 132). */
    .entry.highlighted {
      background: var(--mat-sys-secondary-container);
      color: var(--mat-sys-on-secondary-container);
      border-radius: 8px;
      padding-inline: var(--ot-space-2);
    }
  `,
})
export class HistoryPanel {
  private readonly api = inject(Api);
  private readonly data = inject<HistoryPanelData>(MAT_DIALOG_DATA);

  /** Whether a change was undone: the page behind reloads its data when the panel closes. */
  readonly changed = signal(false);
  /** The entry the user has to look at, e.g. the later change of a field (requirement 132). */
  protected readonly highlighted = signal<number | null>(null);

  protected show(entryId: number): void {
    this.highlighted.set(entryId);
    document
      .getElementById('audit-entry-' + entryId)
      ?.scrollIntoView({ behavior: 'smooth', block: 'center' });
  }

  protected readonly entries = resource({
    loader: () =>
      this.api.invoke(getRecordHistory, { table: this.data.table, id: this.data.recordId }),
  });
}

/** Opens the history of a record as a panel at the right edge (full screen on phones). */
export function openHistory(dialog: MatDialog, data: HistoryPanelData): MatDialogRef<HistoryPanel> {
  return dialog.open(HistoryPanel, {
    data,
    panelClass: 'ot-side-panel',
    position: { right: '0', top: '0' },
    height: '100%',
    width: 'min(560px, 100vw)',
    maxWidth: '100vw',
    autoFocus: 'dialog',
  });
}
