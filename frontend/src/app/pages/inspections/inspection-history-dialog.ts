import { ChangeDetectionStrategy, Component, inject, resource } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { RouterLink } from '@angular/router';
import { TranslocoDirective } from '@jsverse/transloco';

import { Api } from '../../api/api';
import { downloadDocument } from '../../api/fn/documents/download-document';
import { listInspectionEvents } from '../../api/fn/inspections/list-inspection-events';
import type { InspectionResponse } from '../../api/models/inspection-response';
import { openFile } from '../../core/files/save-file';
import { formatDate } from '../../core/format';

/** Completions and orders of an inspection with proof and tickets (requirement 175). */
@Component({
  selector: 'ot-inspection-history-dialog',
  imports: [MatButtonModule, MatDialogModule, MatIconModule, RouterLink, TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      <h2 mat-dialog-title>{{ t('inspections.history') }}: {{ inspection.name }}</h2>
      <mat-dialog-content>
        <ul class="events" data-testid="inspection-events">
          @for (e of events.value() ?? []; track e.id) {
            <li>
              <strong>{{ formatDate(e.date, lang) }}</strong> ·
              @if (e.kind === 'DONE') {
                {{ t('inspections.results.' + e.result) }}
              } @else {
                {{ t('inspections.ordered') }}
              }
              @if (e.createdBy) {
                <span class="hint">· {{ e.createdBy }}</span>
              }
              @if (e.note) {
                <div>{{ e.note }}</div>
              }
              @if (e.documentId) {
                <button matButton type="button" (click)="open(e.documentId, e.documentName ?? '')">
                  <mat-icon>description</mat-icon>{{ e.documentName }}
                </button>
              }
              @if (e.ticketId) {
                <a matButton [routerLink]="['/tickets', e.ticketId]" mat-dialog-close>
                  <mat-icon>build</mat-icon>T-{{ e.ticketNumber }}
                </a>
              }
            </li>
          } @empty {
            <li class="hint">{{ t('inspections.noHistory') }}</li>
          }
        </ul>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button matButton type="button" mat-dialog-close>{{ t('common.close') }}</button>
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .events {
      list-style: none;
      padding: 0;
      margin: 0;
      display: flex;
      flex-direction: column;
      gap: var(--ot-space-3);
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class InspectionHistoryDialog {
  private readonly api = inject(Api);
  protected readonly inspection = inject<InspectionResponse>(MAT_DIALOG_DATA);
  protected readonly formatDate = formatDate;
  protected readonly events = resource({
    loader: () => this.api.invoke(listInspectionEvents, { id: this.inspection.id }),
  });

  protected async open(id: number, fileName: string): Promise<void> {
    openFile(await this.api.invoke(downloadDocument, { id }), fileName);
  }
}
