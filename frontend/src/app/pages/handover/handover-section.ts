import { ChangeDetectionStrategy, Component, inject, input, resource, signal } from '@angular/core';
import { MatMenuModule } from '@angular/material/menu';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatTableModule } from '@angular/material/table';
import { MatTooltipModule } from '@angular/material/tooltip';
import { Router, RouterLink } from '@angular/router';
import { TranslocoDirective } from '@jsverse/transloco';

import {
  Api,
  HandoverSummaryResponse,
  LeaseResponse,
  createHandoverProtocol,
  deleteHandoverProtocol,
  listHandoverProtocols,
} from '../../api';
import { ConfirmationLauncher } from '../confirmations/send-for-confirmation';
import { appointmentsCancelledNote } from '../calendar/object-appointments';
import { confirm } from '../../core/dialog/confirm-dialog';
import { formatDate } from '../../core/format';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { HelpLink } from '../../help/help-link';
import { SectionHeader } from '../../core/layout/section-header';

type Kind = HandoverSummaryResponse['kind'];

/** Handover protocols of a lease (requirement 020): start move-in or move-out, open, delete drafts. */
@Component({
  selector: 'ot-handover-section',
  imports: [
    MatMenuModule,
    SectionHeader,
    HelpLink,
    MatButtonModule,
    MatIconModule,
    MatTableModule,
    MatTooltipModule,
    RouterLink,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: '../properties/property-detail-page.scss',
  template: `
    <section class="card" data-testid="handover-section" *transloco="let t; currentLang as lang">
      <ot-section-header>
        <div class="ot-title">
          <h2>{{ t('handover.title') }}</h2>
          <ot-help-link chapter="handover-protocols" anchor="start" />
        </div>
        @if (canEdit()) {
          <div class="actions">
            <button
              matButton
              type="button"
              data-testid="handover-move-in"
              [disabled]="busy()"
              (click)="create('MOVE_IN')"
            >
              <mat-icon>login</mat-icon>
              {{ t('handover.kinds.MOVE_IN') }}
            </button>
            @if (lease().endDate) {
              <button
                matButton
                type="button"
                data-testid="handover-move-out"
                [disabled]="busy()"
                (click)="create('MOVE_OUT')"
              >
                <mat-icon>logout</mat-icon>
                {{ t('handover.kinds.MOVE_OUT') }}
              </button>
            }
          </div>
        }
      </ot-section-header>
      <table
        mat-table
        class="table"
        [dataSource]="protocols.hasValue() ? protocols.value() : []"
        data-testid="handover-protocols"
      >
        <ng-container matColumnDef="kind">
          <th mat-header-cell *matHeaderCellDef>{{ t('handover.fields.kind') }}</th>
          <td mat-cell *matCellDef="let p">
            <a
              [routerLink]="['/handover-protocols', p.id]"
              [attr.data-testid]="'handover-open-' + p.id"
            >
              {{ t('handover.kinds.' + p.kind) }}
            </a>
          </td>
        </ng-container>
        <ng-container matColumnDef="date">
          <th mat-header-cell *matHeaderCellDef>{{ t('handover.fields.date') }}</th>
          <td mat-cell *matCellDef="let p">{{ formatDate(p.date, lang) }}</td>
        </ng-container>
        <ng-container matColumnDef="status">
          <th mat-header-cell *matHeaderCellDef>{{ t('handover.fields.status') }}</th>
          <td mat-cell *matCellDef="let p">
            {{ t('handover.statuses.' + p.status) }}
            @if (p.defects) {
              <div class="hint">{{ t('handover.defects', { count: p.defects }) }}</div>
            }
          </td>
        </ng-container>
        <ng-container matColumnDef="actions">
          <th mat-header-cell *matHeaderCellDef></th>
          <td mat-cell *matCellDef="let p" class="row-actions">
            @if (canEdit() && p.status === 'COMPLETED' && p.documentId && mayConfirm) {
              <button
                matIconButton
                type="button"
                [attr.data-testid]="'handover-confirm-' + p.id"
                [attr.aria-label]="t('confirmations.byLink')"
                [matTooltip]="t('confirmations.byLink')"
                (click)="sendForConfirmation(p)"
              >
                <mat-icon>how_to_reg</mat-icon>
              </button>
            }
            <button
              matIconButton
              type="button"
              [matMenuTriggerFor]="rowMenu0"
              [attr.aria-label]="t('common.more')"
              [matTooltip]="t('common.more')"
            >
              <mat-icon>more_vert</mat-icon>
            </button>
            <mat-menu #rowMenu0="matMenu">
              @if (canEdit() && p.status === 'DRAFT') {
                <button
                  mat-menu-item
                  type="button"
                  [attr.data-testid]="'handover-delete-' + p.id"
                  [disabled]="busy()"
                  (click)="delete(p)"
                >
                  <mat-icon>delete</mat-icon>{{ t('common.delete') }}
                </button>
              }
            </mat-menu>
          </td>
        </ng-container>
        <tr mat-header-row *matHeaderRowDef="columns"></tr>
        <tr
          mat-row
          otRowLink
          *matRowDef="let p; columns: columns"
          [attr.data-testid]="'handover-' + p.id"
        ></tr>
        <tr class="mat-row" *matNoDataRow>
          <td class="mat-cell empty" [attr.colspan]="columns.length">{{ t('handover.empty') }}</td>
        </tr>
      </table>
    </section>
  `,
})
export class HandoverSection {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly feedback = inject(SaveFeedback);
  private readonly router = inject(Router);
  private readonly confirmations = inject(ConfirmationLauncher);

  readonly lease = input.required<LeaseResponse>();
  /** Editors of a lease of a property that is not archived. */
  readonly canEdit = input.required<boolean>();

  protected readonly protocols = resource({
    params: () => ({ leaseId: this.lease().id }),
    loader: ({ params }) => this.api.invoke(listHandoverProtocols, params),
  });
  protected readonly busy = signal(false);
  protected readonly columns = ['kind', 'date', 'status', 'actions'];
  protected readonly formatDate = formatDate;
  protected readonly mayConfirm = this.confirmations.may('HANDOVER');

  /** Sends the protocol PDF to the tenants for confirmation by link (requirement 185). */
  protected async sendForConfirmation(protocol: HandoverSummaryResponse): Promise<void> {
    await this.confirmations.forLease(this.lease(), {
      kind: 'HANDOVER',
      documentId: protocol.documentId,
    });
  }

  /** Starts a protocol, or opens the existing draft of the kind. */
  protected async create(kind: Kind): Promise<void> {
    const draft = this.protocols.value()?.find((p) => p.kind === kind && p.status === 'DRAFT');
    if (draft) {
      void this.router.navigate(['/handover-protocols', draft.id]);
      return;
    }
    this.busy.set(true);
    try {
      const created = await this.api.invoke(createHandoverProtocol, {
        leaseId: this.lease().id,
        body: { kind },
      });
      void this.router.navigate(['/handover-protocols', created.id]);
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.protocols.reload());
    } finally {
      this.busy.set(false);
    }
  }

  protected async delete(protocol: HandoverSummaryResponse): Promise<void> {
    // Requirement 216: the confirmation names the upcoming appointments that are cancelled with the draft.
    const note = await appointmentsCancelledNote(this.api, { handoverProtocolId: protocol.id });
    const confirmed = await confirm(this.dialog, {
      titleKey: 'handover.delete.title',
      messageKey: 'handover.delete.message',
      confirmKey: 'common.delete',
      ...note,
    });
    if (!confirmed) {
      return;
    }
    this.busy.set(true);
    try {
      await this.api.invoke(deleteHandoverProtocol, { id: protocol.id, version: protocol.version });
      this.protocols.reload();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.protocols.reload());
    } finally {
      this.busy.set(false);
    }
  }
}
