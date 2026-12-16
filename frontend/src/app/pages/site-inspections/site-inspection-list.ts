import { ChangeDetectionStrategy, Component, inject, input, resource } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatTableModule } from '@angular/material/table';
import { Router, RouterLink } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';

import { Api, SiteInspectionResponse, downloadDocument, listSiteInspections } from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { saveFile } from '../../core/files/save-file';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { formatDateTime } from '../../core/format';
import { HelpLink } from '../../help/help-link';
import { SiteInspectionStartData, SiteInspectionStartDialog } from './site-inspection-start-dialog';
import { dialogSize } from '../../core/dialog/dialog-size';
import { SectionHeader } from '../../core/layout/section-header';
import { EmptyState } from '../../core/layout/empty-state';

/** Starts a walk-through and opens it; used by the property and the inspection plan (decision 498). */
export async function startSiteInspection(
  dialog: MatDialog,
  router: Router,
  data: SiteInspectionStartData,
): Promise<void> {
  const id = await firstValueFrom(
    dialog
      .open<SiteInspectionStartDialog, SiteInspectionStartData, number>(SiteInspectionStartDialog, {
        data,
        ...dialogSize('s'),
      })
      .afterClosed(),
  );
  if (id) {
    await router.navigate(['/site-inspections', id]);
  }
}

/** The site inspections of a property (requirement 179) on its tab "Inspection plan". */
@Component({
  selector: 'ot-site-inspection-list',
  imports: [
    EmptyState,
    SectionHeader,
    HelpLink,
    MatButtonModule,
    MatIconModule,
    MatTableModule,
    RouterLink,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <ot-section-header>
        <h2 class="ot-title">
          {{ t('siteInspections.title') }}
          <ot-help-link chapter="site-inspection" />
        </h2>
        <span class="spacer"></span>
        @if (currentUser.canDoSiteInspections()) {
          <button
            matButton="tonal"
            type="button"
            (click)="start()"
            data-testid="site-inspection-new"
          >
            <mat-icon>checklist</mat-icon>{{ t('siteInspections.start.action') }}
          </button>
        }
      </ot-section-header>
      @if ((list.value()?.items ?? []).length === 0) {
        <ot-empty-state [text]="t('siteInspections.empty')" data-testid="site-inspections-empty" />
      } @else {
        <table mat-table [dataSource]="list.value()?.items ?? []" data-testid="site-inspections">
          <ng-container matColumnDef="date">
            <th mat-header-cell *matHeaderCellDef>{{ t('siteInspections.date') }}</th>
            <td mat-cell *matCellDef="let s">
              {{ format(s.completedAt ?? s.createdAt) }}
              <div class="hint">{{ s.templateName }}</div>
            </td>
          </ng-container>
          <ng-container matColumnDef="status">
            <th mat-header-cell *matHeaderCellDef>{{ t('siteInspections.status') }}</th>
            <td mat-cell *matCellDef="let s" [attr.data-testid]="'site-inspection-status-' + s.id">
              {{ t('siteInspections.statuses.' + s.status) }}
              @if (s.status === 'IN_PROGRESS') {
                <div class="hint">
                  {{ t('siteInspections.progress', { answered: s.answered, total: s.itemCount }) }}
                  · {{ s.deviceName }}
                </div>
              }
            </td>
          </ng-container>
          <ng-container matColumnDef="defects">
            <th mat-header-cell *matHeaderCellDef>{{ t('siteInspections.defects') }}</th>
            <td mat-cell *matCellDef="let s">{{ s.defects }}</td>
          </ng-container>
          <ng-container matColumnDef="actions">
            <th mat-header-cell *matHeaderCellDef></th>
            <td mat-cell *matCellDef="let s" class="row-actions">
              @if (s.status === 'IN_PROGRESS') {
                <a
                  matButton
                  [routerLink]="['/site-inspections', s.id]"
                  [attr.data-testid]="'site-inspection-open-' + s.id"
                  >{{ t('siteInspections.continue') }}</a
                >
              }
              @if (s.documentId) {
                <button
                  matButton
                  type="button"
                  (click)="protocol(s)"
                  [attr.data-testid]="'site-inspection-protocol-' + s.id"
                >
                  <mat-icon>picture_as_pdf</mat-icon>{{ t('siteInspections.protocol') }}
                </button>
              }
            </td>
          </ng-container>
          <tr mat-header-row *matHeaderRowDef="columns"></tr>
          <tr mat-row *matRowDef="let s; columns: columns"></tr>
        </table>
      }
    </ng-container>
  `,
  styles: `
    :host {
      display: block;
      margin-top: var(--ot-space-5);
    }
    .spacer {
      flex: 1;
    }
    .hint,
    .empty {
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
    }
    .row-actions {
      text-align: right;
      white-space: nowrap;
    }
  `,
})
export class SiteInspectionList {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly router = inject(Router);
  private readonly feedback = inject(SaveFeedback);
  private readonly transloco = inject(TranslocoService);
  protected readonly currentUser = inject(CurrentUserService);
  private readonly language = toSignal(this.transloco.langChanges$, {
    initialValue: this.transloco.getActiveLang(),
  });

  readonly propertyId = input.required<number>();

  protected readonly list = resource({
    params: () => ({ propertyId: this.propertyId() }),
    loader: ({ params }) =>
      this.api.invoke(listSiteInspections, { propertyId: params.propertyId, size: 20 }),
  });
  protected readonly columns = ['date', 'status', 'defects', 'actions'];

  protected format(value: string): string {
    return formatDateTime(value, this.language());
  }

  protected start(): Promise<void> {
    return startSiteInspection(this.dialog, this.router, { propertyId: this.propertyId() });
  }

  protected async protocol(s: SiteInspectionResponse): Promise<void> {
    try {
      const content = await this.api.invoke(downloadDocument, { id: s.documentId! });
      saveFile(
        content,
        `${this.transloco.translate('siteInspections.protocolFile', { name: s.propertyName })}.pdf`,
      );
    } catch (error) {
      this.feedback.failed(error, undefined, () => undefined);
    }
  }
}
