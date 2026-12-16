import { ChangeDetectionStrategy, Component, inject, input, resource, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';

import { Api, deleteSubsidyExemption, getSubsidyCheck } from '../../api';
import { confirm } from '../../core/dialog/confirm-dialog';
import { formatDate } from '../../core/format';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { HelpLink } from '../../help/help-link';
import { SubsidyExemptionData, SubsidyExemptionDialog } from './subsidy-exemption-dialog';
import { Notice } from '../../core/layout/notice';

/**
 * The WBS check of a lease of subsidized apartments (requirement 048, decisions 140-142): warnings above the tabs,
 * never a block, and the exemption of the housing office that removes them. Nothing for other leases.
 */
@Component({
  selector: 'ot-subsidy-check',
  imports: [Notice, HelpLink, MatButtonModule, MatIconModule, TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (check.hasValue() && check.value(); as c) {
      @if (c.subsidized) {
        <ng-container *transloco="let t; currentLang as lang">
          @for (w of c.warnings; track w) {
            <ot-notice tone="warning" [attr.data-testid]="'warning-' + w"
              ><span class="text">{{ t('leases.subsidy.warnings.' + w) }}</span>
              <ot-help-link chapter="leases" anchor="wbs-check" />
              @if (canEdit() && $first) {
                <button
                  matButton
                  type="button"
                  data-testid="subsidy-exemption-add"
                  (click)="editExemption()"
                >
                  {{ t('leases.subsidy.recordExemption') }}
                </button>
              }
            </ot-notice>
          }
          @if (c.exemption; as e) {
            <p class="exemption" data-testid="subsidy-exemption">
              <mat-icon>verified</mat-icon>
              <span class="text">
                {{
                  t('leases.subsidy.exempted', {
                    date: formatDate(e.grantedOn, lang),
                    reason: e.reason,
                  })
                }}
              </span>
              @if (canEdit()) {
                <button
                  matButton
                  type="button"
                  data-testid="subsidy-exemption-edit"
                  (click)="editExemption()"
                >
                  {{ t('common.edit') }}
                </button>
                <button
                  matButton
                  type="button"
                  data-testid="subsidy-exemption-delete"
                  [disabled]="busy()"
                  (click)="deleteExemption()"
                >
                  {{ t('common.delete') }}
                </button>
              }
            </p>
          }
        </ng-container>
      }
    }
  `,
  styles: `
    .warning,
    .exemption {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: var(--ot-space-2);
      max-width: 60rem;
      margin: var(--ot-space-2) 0;
      padding: var(--ot-space-1) var(--ot-space-3);
      border-radius: var(--mat-sys-corner-small);
    }
    .exemption {
      color: var(--mat-sys-on-surface-variant);
      background: var(--mat-sys-surface-container);
    }
    .text {
      flex: 1 1 16rem;
    }
  `,
})
export class SubsidyCheckSection {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly feedback = inject(SaveFeedback);

  readonly leaseId = input.required<number>();
  /** Reloads the check when the lease changed. */
  readonly leaseVersion = input<number>(0);
  readonly canEdit = input(false);

  protected readonly busy = signal(false);
  protected readonly check = resource({
    params: () => ({ id: this.leaseId(), version: this.leaseVersion() }),
    loader: ({ params }) => this.api.invoke(getSubsidyCheck, { id: params.id }),
  });
  protected readonly formatDate = formatDate;

  protected async editExemption(): Promise<void> {
    const saved = await firstValueFrom(
      this.dialog
        .open<SubsidyExemptionDialog, SubsidyExemptionData, boolean>(SubsidyExemptionDialog, {
          data: { leaseId: this.leaseId(), exemption: this.check.value()?.exemption },
        })
        .afterClosed(),
    );
    if (saved) {
      this.check.reload();
    }
  }

  protected async deleteExemption(): Promise<void> {
    const exemption = this.check.value()?.exemption;
    if (
      !exemption ||
      !(await confirm(this.dialog, {
        titleKey: 'leases.subsidy.deleteTitle',
        messageKey: 'leases.subsidy.deleteMessage',
        confirmKey: 'common.delete',
      }))
    ) {
      return;
    }
    this.busy.set(true);
    try {
      await this.api.invoke(deleteSubsidyExemption, {
        id: this.leaseId(),
        version: exemption.version,
      });
      this.feedback.saved();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.check.reload());
    } finally {
      this.busy.set(false);
      this.check.reload();
    }
  }
}
