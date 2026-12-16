import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  resource,
  signal,
} from '@angular/core';
import { MatMenuModule } from '@angular/material/menu';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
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
  HeatingSetupResponse,
  createFuelStock,
  deleteFuelStock,
  deleteHeatingSetup,
  listFuelStocks,
  listHeatingSetups,
  listMeters,
} from '../../api';
import { confirm } from '../../core/dialog/confirm-dialog';
import { formatDate, formatDecimal } from '../../core/format';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { HeatingSetupDialog, HeatingSetupDialogData } from './heating-setup-dialog';
import { HelpLink } from '../../help/help-link';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';
import { Jurisdiction } from '../../core/jurisdiction/jurisdiction';
import { SectionHeader } from '../../core/layout/section-header';
import { EmptyState } from '../../core/layout/empty-state';

/**
 * Heating of a property per HeizkostenV (requirement 028): the setups from a date on and, for oil and pellets, the
 * stocks at the start and end of each billing period. Cost types with the key "Heating cost regulation" are then
 * calculated in the utility statement.
 */
@Component({
  selector: 'ot-heating-section',
  imports: [
    MatMenuModule,
    EmptyState,
    SectionHeader,
    DATE_PICKER,
    HelpLink,
    ReactiveFormsModule,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatTableModule,
    MatTooltipModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: '../properties/property-detail-page.scss',
  template: `
    <section class="card" data-testid="heating-section" *transloco="let t; currentLang as lang">
      <ot-section-header>
        <div class="ot-title">
          <h2>{{ t('heating.title') }}</h2>
          <ot-help-link chapter="heating-costs" anchor="setup" />
        </div>
        @if (canEdit()) {
          <button matButton type="button" data-testid="heating-add" (click)="edit()">
            <mat-icon>add</mat-icon>{{ t('heating.add') }}
          </button>
        }
      </ot-section-header>
      <p class="hint">{{ t('heating.hint') }}</p>
      @if (setups.hasValue() && setups.value().length > 0) {
        <table mat-table class="table" [dataSource]="setups.value()" data-testid="heating-table">
          <ng-container matColumnDef="validFrom">
            <th mat-header-cell *matHeaderCellDef>{{ t('heating.validFrom') }}</th>
            <td mat-cell *matCellDef="let s">{{ formatDate(s.validFrom, lang) }}</td>
          </ng-container>
          <ng-container matColumnDef="system">
            <th mat-header-cell *matHeaderCellDef>{{ t('heating.system') }}</th>
            <td mat-cell *matCellDef="let s">
              {{ t('heating.systems.' + s.system) }} · {{ t('heating.fuels.' + s.fuel) }}
            </td>
          </ng-container>
          <ng-container matColumnDef="shares">
            <th mat-header-cell *matHeaderCellDef>{{ t('heating.shares') }}</th>
            <td mat-cell *matCellDef="let s">{{ shares(s, t) }}</td>
          </ng-container>
          <ng-container matColumnDef="meter">
            <th mat-header-cell *matHeaderCellDef>{{ t('heating.heatMeter') }}</th>
            <td mat-cell *matCellDef="let s">
              {{
                s.system === 'COMBINED'
                  ? (meterLabel(s.hotWaterHeatMeterId) ?? t('heating.formula'))
                  : '–'
              }}
            </td>
          </ng-container>
          <ng-container matColumnDef="actions">
            <th mat-header-cell *matHeaderCellDef></th>
            <td mat-cell *matCellDef="let s" class="row-actions">
              @if (canEdit()) {
                <button
                  matIconButton
                  type="button"
                  [attr.aria-label]="t('common.edit')"
                  [matTooltip]="t('common.edit')"
                  (click)="edit(s)"
                >
                  <mat-icon>edit</mat-icon>
                </button>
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
                  <button mat-menu-item type="button" [disabled]="busy()" (click)="remove(s)">
                    <mat-icon>delete</mat-icon>{{ t('common.delete') }}
                  </button>
                </mat-menu>
              }
            </td>
          </ng-container>
          <tr mat-header-row *matHeaderRowDef="columns"></tr>
          <tr mat-row *matRowDef="let s; columns: columns"></tr>
        </table>
      } @else {
        <ot-empty-state [text]="t('heating.none')" data-testid="heating-none" />
      }

      @if (usesStock()) {
        <h3>{{ t('heating.stocks') }}</h3>
        <p class="hint">{{ t('heating.stocksHint') }}</p>
        @if (stocks.hasValue()) {
          <table mat-table class="table" [dataSource]="stocks.value()" data-testid="stock-table">
            <ng-container matColumnDef="date">
              <th mat-header-cell *matHeaderCellDef>{{ t('heating.stockDate') }}</th>
              <td mat-cell *matCellDef="let s">{{ formatDate(s.date, lang) }}</td>
            </ng-container>
            <ng-container matColumnDef="quantity">
              <th mat-header-cell *matHeaderCellDef class="number">{{ t('heating.quantity') }}</th>
              <td mat-cell *matCellDef="let s" class="number">
                {{ formatDecimal(s.quantity, lang, 3) }}
              </td>
            </ng-container>
            <ng-container matColumnDef="actions">
              <th mat-header-cell *matHeaderCellDef></th>
              <td mat-cell *matCellDef="let s" class="row-actions">
                @if (canEdit()) {
                  <button
                    matIconButton
                    type="button"
                    [attr.aria-label]="t('common.delete')"
                    [matTooltip]="t('common.delete')"
                    (click)="removeStock(s.id, s.version)"
                  >
                    <mat-icon>delete</mat-icon>
                  </button>
                }
              </td>
            </ng-container>
            <tr mat-header-row *matHeaderRowDef="stockColumns"></tr>
            <tr mat-row *matRowDef="let s; columns: stockColumns"></tr>
          </table>
        }
        @if (canEdit()) {
          <form class="stock-form" [formGroup]="stockForm" (ngSubmit)="addStock()">
            <mat-form-field>
              <mat-label>{{ t('heating.stockDate') }}</mat-label>
              <input
                [matDatepicker]="pickerDate"
                matInput
                formControlName="date"
                data-testid="stock-date"
              />
              <mat-datepicker-toggle matIconSuffix [for]="pickerDate" />
              <mat-datepicker #pickerDate />
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('heating.quantity') }}</mat-label>
              <input
                matInput
                type="number"
                min="0"
                step="0.001"
                formControlName="quantity"
                data-testid="stock-quantity"
              />
            </mat-form-field>
            <button matButton="tonal" type="submit" data-testid="stock-add" [disabled]="busy()">
              {{ t('heating.addStock') }}
            </button>
          </form>
        }
      }
    </section>
  `,
  styles: `
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
    .stock-form {
      display: flex;
      gap: var(--ot-space-2);
      align-items: baseline;
      flex-wrap: wrap;
    }
  `,
})
export class HeatingSection {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly feedback = inject(SaveFeedback);

  readonly propertyId = input.required<number>();
  /** STATEMENT_PREPARE on a property that is not archived. */
  readonly canEdit = input.required<boolean>();
  /** Of the property (requirement 064). */
  readonly jurisdiction = input<Jurisdiction>('DE');

  protected readonly columns = ['validFrom', 'system', 'shares', 'meter', 'actions'];
  protected readonly stockColumns = ['date', 'quantity', 'actions'];
  protected readonly formatDate = formatDate;
  protected readonly formatDecimal = formatDecimal;
  protected readonly busy = signal(false);
  protected readonly setups = resource({
    params: () => ({ propertyId: this.propertyId() }),
    loader: ({ params }) => this.api.invoke(listHeatingSetups, params),
  });
  protected readonly stocks = resource({
    params: () => ({ propertyId: this.propertyId() }),
    loader: ({ params }) => this.api.invoke(listFuelStocks, params),
  });
  private readonly meters = resource({
    params: () => ({ propertyId: this.propertyId() }),
    loader: ({ params }) => this.api.invoke(listMeters, params),
  });
  protected readonly heatMeters = computed(() =>
    this.meters.hasValue()
      ? this.meters
          .value()
          .filter(
            (m) => m.type === 'HEATING' && m.buildingId !== undefined && m.buildingId !== null,
          )
          .map((m) => ({ id: m.id, label: `${m.officialId} (${m.place})` }))
      : [],
  );
  protected readonly usesStock = computed(
    () =>
      this.setups.hasValue() &&
      this.setups.value().some((s) => s.fuel === 'OIL' || s.fuel === 'PELLETS'),
  );
  protected readonly stockForm = new FormGroup({
    date: new FormControl('', { nonNullable: true, validators: Validators.required }),
    quantity: new FormControl<number | null>(null, [Validators.required, Validators.min(0)]),
  });

  protected shares(s: HeatingSetupResponse, t: (key: string, params?: object) => string): string {
    const parts: string[] = [];
    if (s.heatingPercent !== undefined && s.heatingPercent !== null) {
      parts.push(t('heating.heatingShare', { percent: s.heatingPercent }));
    }
    if (s.hotWaterPercent !== undefined && s.hotWaterPercent !== null) {
      parts.push(t('heating.hotWaterShare', { percent: s.hotWaterPercent }));
    }
    return parts.join(' · ');
  }

  protected meterLabel(id: number | undefined | null): string | null {
    return this.heatMeters().find((m) => m.id === id)?.label ?? null;
  }

  protected async edit(setup?: HeatingSetupResponse): Promise<void> {
    const result = await firstValueFrom(
      this.dialog
        .open<HeatingSetupDialog, HeatingSetupDialogData, HeatingSetupResponse | 'reload'>(
          HeatingSetupDialog,
          {
            data: {
              propertyId: this.propertyId(),
              heatMeters: this.heatMeters(),
              setup,
              jurisdiction: this.jurisdiction(),
            },
          },
        )
        .afterClosed(),
    );
    if (result) {
      this.setups.reload();
    }
  }

  protected async remove(setup: HeatingSetupResponse): Promise<void> {
    if (
      !(await confirm(this.dialog, {
        titleKey: 'heating.deleteTitle',
        messageKey: 'heating.deleteMessage',
        confirmKey: 'common.delete',
      }))
    ) {
      return;
    }
    await this.run(
      () => this.api.invoke(deleteHeatingSetup, { id: setup.id, version: setup.version }),
      () => this.setups.reload(),
    );
  }

  protected async addStock(): Promise<void> {
    if (this.stockForm.invalid) {
      this.stockForm.markAllAsTouched();
      return;
    }
    const v = this.stockForm.getRawValue();
    await this.run(
      () =>
        this.api.invoke(createFuelStock, {
          propertyId: this.propertyId(),
          body: { date: v.date, quantity: v.quantity! },
        }),
      () => {
        this.stockForm.reset();
        this.stocks.reload();
      },
    );
  }

  protected async removeStock(id: number, version: number): Promise<void> {
    await this.run(
      () => this.api.invoke(deleteFuelStock, { propertyId: this.propertyId(), id, version }),
      () => this.stocks.reload(),
    );
  }

  private async run(action: () => Promise<unknown>, done: () => void): Promise<void> {
    this.busy.set(true);
    try {
      await action();
      done();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.setups.reload());
    } finally {
      this.busy.set(false);
    }
  }
}
