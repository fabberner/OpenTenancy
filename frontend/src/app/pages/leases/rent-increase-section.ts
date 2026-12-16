import {
  ChangeDetectionStrategy,
  Component,
  inject,
  input,
  output,
  resource,
  signal,
} from '@angular/core';
import { MatMenuModule } from '@angular/material/menu';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatTableModule } from '@angular/material/table';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';

import {
  Api,
  LeaseResponse,
  RentIncreaseResponse,
  cancelRentIncrease,
  consentRentIncrease,
  declareRentIncrease,
  listRentIncreases,
  rejectRentIncrease,
} from '../../api';
import { ConfirmationLauncher } from '../confirmations/send-for-confirmation';
import { confirm } from '../../core/dialog/confirm-dialog';
import { formatDate, formatMoney } from '../../core/format';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { RentIncreaseDialog } from './rent-increase-dialog';
import { LetterActions } from '../letters/letter-actions.service';
import { HelpLink } from '../../help/help-link';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';
import { SectionHeader } from '../../core/layout/section-header';

/**
 * Rent increases of a lease with their legal dates (requirement 010): record the receipt of the declaration and,
 * for comparative rents, the tenant's consent or refusal. Stepped rents change by their steps (rent section).
 */
@Component({
  selector: 'ot-rent-increase-section',
  imports: [
    MatMenuModule,
    SectionHeader,
    DATE_PICKER,
    HelpLink,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatTableModule,
    MatTooltipModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrls: ['../properties/property-detail-page.scss'],
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      <section class="card" data-testid="increase-section">
        <ot-section-header>
          <div class="ot-title">
            <h2>{{ t('rentIncreases.title') }}</h2>
            <ot-help-link chapter="rent-adjustments" anchor="kinds" />
          </div>
          @if (canEdit() && lease().rentType !== 'STEPPED' && lease().status !== 'ENDED') {
            <button matButton type="button" data-testid="increase-add" (click)="create()">
              <mat-icon>trending_up</mat-icon>
              {{ t('rentIncreases.add') }}
            </button>
          }
        </ot-section-header>
        @if (lease().rentType === 'STEPPED') {
          <p class="hint">{{ t('rentIncreases.steppedHint') }}</p>
        }
        <div class="date-row">
          <mat-form-field subscriptSizing="dynamic">
            <mat-label>{{ t('rentIncreases.fields.date') }}</mat-label>
            <input
              [matDatepicker]="pickerIncreaseDate"
              matInput
              data-testid="increase-date"
              [value]="date()"
              (dateInput)="date.set($event.value ?? '')"
            />
            <mat-datepicker-toggle matIconSuffix [for]="pickerIncreaseDate" />
            <mat-datepicker #pickerIncreaseDate />
          </mat-form-field>
          <span class="hint">{{ t('rentIncreases.dateHint') }}</span>
        </div>
        <table
          mat-table
          class="table"
          [dataSource]="increases.hasValue() ? increases.value() : []"
          data-testid="increase-table"
        >
          <ng-container matColumnDef="kind">
            <th mat-header-cell *matHeaderCellDef>{{ t('rentIncreases.fields.kind') }}</th>
            <td mat-cell *matCellDef="let i">
              {{ t('rentIncreases.kinds.' + i.kind) }}
              <div class="hint">{{ t('rentIncreases.statuses.' + i.status) }}</div>
            </td>
          </ng-container>
          <ng-container matColumnDef="rent">
            <th mat-header-cell *matHeaderCellDef class="number">
              {{ t('rentIncreases.fields.newBaseRent') }}
            </th>
            <td mat-cell *matCellDef="let i" class="number">
              {{ formatMoney(i.currentBaseRent, lang) }} → {{ formatMoney(i.newBaseRent, lang) }}
              <div class="hint">
                {{ t('rentIncreases.max', { amount: formatMoney(i.maxBaseRent, lang) }) }}
              </div>
            </td>
          </ng-container>
          <ng-container matColumnDef="dates">
            <th mat-header-cell *matHeaderCellDef>{{ t('rentIncreases.fields.dates') }}</th>
            <td mat-cell *matCellDef="let i">
              @if (i.receivedDate) {
                <div>
                  {{ t('rentIncreases.received', { date: formatDate(i.receivedDate, lang) }) }}
                </div>
              }
              @if (i.consentDeadline) {
                <div>
                  {{
                    t('rentIncreases.consentDeadline', {
                      date: formatDate(i.consentDeadline, lang),
                    })
                  }}
                </div>
              }
              @if (i.effectiveDate) {
                <div [attr.data-testid]="'increase-effective-' + i.id">
                  {{ t('rentIncreases.effective', { date: formatDate(i.effectiveDate, lang) }) }}
                </div>
              }
            </td>
          </ng-container>
          <ng-container matColumnDef="actions">
            <th mat-header-cell *matHeaderCellDef></th>
            <td mat-cell *matCellDef="let i" class="row-actions">
              @if (canApprove()) {
                @if (i.status === 'DRAFT') {
                  <button
                    matButton
                    type="button"
                    [attr.data-testid]="'increase-declare-' + i.id"
                    [disabled]="busy()"
                    (click)="declare(i)"
                  >
                    {{ t('rentIncreases.declare') }}
                  </button>
                }
                @if (i.status === 'DECLARED') {
                  <button
                    matButton
                    type="button"
                    [attr.data-testid]="'increase-consent-' + i.id"
                    [disabled]="busy()"
                    (click)="consent(i)"
                  >
                    {{ t('rentIncreases.consent') }}
                  </button>
                  <button matButton type="button" [disabled]="busy()" (click)="reject(i)">
                    {{ t('rentIncreases.reject') }}
                  </button>
                }
              }
              @if (canEdit()) {
                @if (i.status === 'DECLARED' && i.kind === 'COMPARATIVE_RENT' && mayConfirm) {
                  <button
                    matIconButton
                    type="button"
                    [attr.data-testid]="'increase-confirm-' + i.id"
                    [attr.aria-label]="t('confirmations.consentByLink')"
                    [matTooltip]="t('confirmations.consentByLink')"
                    (click)="sendForConfirmation(i)"
                  >
                    <mat-icon>how_to_reg</mat-icon>
                  </button>
                }
                @if (i.status === 'DRAFT' || i.status === 'DECLARED') {
                  <button
                    matButton
                    type="button"
                    [attr.data-testid]="'increase-cancel-' + i.id"
                    [disabled]="busy()"
                    (click)="cancel(i)"
                  >
                    {{ t('rentIncreases.cancel') }}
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
                  @if (i.status !== 'CANCELLED' && i.status !== 'REJECTED') {
                    <button
                      mat-menu-item
                      type="button"
                      [attr.data-testid]="'increase-letter-' + i.id"
                      (click)="writeLetter(i)"
                    >
                      <mat-icon>mail</mat-icon>{{ t('letters.write.action') }}
                    </button>
                  }
                </mat-menu>
              }
            </td>
          </ng-container>
          <tr mat-header-row *matHeaderRowDef="columns"></tr>
          <tr
            mat-row
            *matRowDef="let i; columns: columns"
            [attr.data-testid]="'increase-' + i.id"
          ></tr>
          <tr class="mat-row" *matNoDataRow>
            <td class="mat-cell empty" [attr.colspan]="columns.length">
              {{ t('rentIncreases.empty') }}
            </td>
          </tr>
        </table>
      </section>
    </ng-container>
  `,
  styles: `
    .date-row {
      display: flex;
      gap: var(--ot-space-4);
      align-items: center;
      flex-wrap: wrap;
      margin-bottom: var(--ot-space-2);
    }
  `,
})
export class RentIncreaseSection {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly feedback = inject(SaveFeedback);
  private readonly letters = inject(LetterActions);
  private readonly confirmations = inject(ConfirmationLauncher);

  readonly lease = input.required<LeaseResponse>();
  readonly canEdit = input.required<boolean>();
  /** Declare increases and record consent or refusal (requirement 022: not for clerks). */
  readonly canApprove = input(false);
  /** A new rent term was created; the lease page reloads. */
  readonly changed = output<void>();

  protected readonly busy = signal(false);
  /** Date of receipt or consent for the next step; defaults to today. */
  protected readonly date = signal(new Date().toISOString().slice(0, 10));
  protected readonly increases = resource({
    params: () => ({ leaseId: this.lease().id, lease: this.lease() }),
    loader: ({ params }) => this.api.invoke(listRentIncreases, { leaseId: params.leaseId }),
  });
  protected readonly columns = ['kind', 'rent', 'dates', 'actions'];
  protected readonly formatDate = formatDate;
  protected readonly formatMoney = formatMoney;
  protected readonly mayConfirm = this.confirmations.may('RENT_INCREASE');

  /** Asks the tenants for consent by link (requirement 185, § 558b BGB); the letter is chosen in the dialog. */
  protected async sendForConfirmation(increase: RentIncreaseResponse): Promise<void> {
    await this.confirmations.forLease(this.lease(), {
      kind: 'RENT_INCREASE',
      subjectId: increase.id,
    });
  }

  protected async create(): Promise<void> {
    const result = await firstValueFrom(
      this.dialog
        .open<RentIncreaseDialog, LeaseResponse, RentIncreaseResponse | 'reload'>(
          RentIncreaseDialog,
          {
            data: this.lease(),
          },
        )
        .afterClosed(),
    );
    if (result) {
      this.increases.reload();
    }
  }

  protected declare(increase: RentIncreaseResponse): Promise<void> {
    return this.run(
      () =>
        this.api.invoke(declareRentIncrease, {
          leaseId: increase.leaseId,
          id: increase.id,
          body: { receivedDate: this.date(), version: increase.version },
        }),
      increase.kind === 'INDEX',
    );
  }

  protected consent(increase: RentIncreaseResponse): Promise<void> {
    return this.run(
      () =>
        this.api.invoke(consentRentIncrease, {
          leaseId: increase.leaseId,
          id: increase.id,
          body: { consentDate: this.date(), version: increase.version },
        }),
      true,
    );
  }

  protected reject(increase: RentIncreaseResponse): Promise<void> {
    return this.run(() =>
      this.api.invoke(rejectRentIncrease, {
        leaseId: increase.leaseId,
        id: increase.id,
        body: { version: increase.version },
      }),
    );
  }

  protected async cancel(increase: RentIncreaseResponse): Promise<void> {
    const confirmed = await confirm(this.dialog, {
      titleKey: 'rentIncreases.cancelTitle',
      messageKey: 'rentIncreases.cancelMessage',
      confirmKey: 'rentIncreases.cancel',
    });
    if (confirmed) {
      await this.run(() =>
        this.api.invoke(cancelRentIncrease, {
          leaseId: increase.leaseId,
          id: increase.id,
          body: { version: increase.version },
        }),
      );
    }
  }

  private async run(action: () => Promise<unknown>, rentChanged = false): Promise<void> {
    this.busy.set(true);
    try {
      await action();
      this.feedback.saved();
      if (rentChanged) {
        this.changed.emit();
      } else {
        this.increases.reload();
      }
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.increases.reload());
    } finally {
      this.busy.set(false);
    }
  }

  /** The increase letter from the template of its kind (decision 33). */
  protected async writeLetter(increase: RentIncreaseResponse): Promise<void> {
    await this.letters.write(
      { rentIncreaseId: increase.id },
      increase.kind === 'INDEX' ? 'RENT_INCREASE_INDEX' : 'RENT_INCREASE_COMPARATIVE',
    );
  }
}
