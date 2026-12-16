import { ChangeDetectionStrategy, Component, inject, input, resource, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { TranslocoDirective } from '@jsverse/transloco';
import { PageHeader } from '../../core/layout/page-header';

import { Api, createUnitAccountCharge, getUnitAccount } from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { formatDate, formatMoney, formatPeriod } from '../../core/format';
import { Money } from '../../core/money';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { HelpLink } from '../../help/help-link';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';
import { SepaMandatesSection } from '../direct-debit/sepa-mandates-section';

/** The account of a WEG unit account (requirement 029): house money, levies, settlements and payments. */
@Component({
  selector: 'ot-unit-account-page',
  imports: [
    PageHeader,
    SepaMandatesSection,
    Money,
    DATE_PICKER,
    HelpLink,
    ReactiveFormsModule,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    MatProgressBarModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: '../properties/property-detail-page.scss',
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      @if (account.isLoading()) {
        <mat-progress-bar mode="indeterminate" />
      }
      @if (account.hasValue()) {
        @let a = account.value();
        <!-- Requirement 133: the common page header. -->
        <ot-page-header
          [crumbs]="[{ label: a.account.unitName, link: ['/units', a.account.unitId] }]"
        >
          <div class="ot-title">
            <h1 data-testid="unit-account-title">
              {{ a.account.reference }} · {{ a.account.unitName }}
            </h1>
            <ot-help-link chapter="weg-house-money" anchor="accounts" />
          </div>
        </ot-page-header>
        <p>
          {{ a.account.owners.join('; ') }} ·
          {{ formatPeriod(a.account.validFrom, a.account.validTo, lang) }}
        </p>
        <p data-testid="unit-account-balance">
          {{ t('condominium.charged') }} {{ formatMoney(a.charged, lang) }} ·
          {{ t('condominium.paid') }} {{ formatMoney(a.paid, lang) }} ·
          <strong
            >{{ t('condominium.balance') }} <ot-money [amount]="-a.balance" direction="signed"
          /></strong>
        </p>
        <div class="ot-scroll-x">
          <table class="table" data-testid="unit-account-entries">
            <thead>
              <tr>
                <th>{{ t('condominium.date') }}</th>
                <th>{{ t('condominium.entry') }}</th>
                <th class="number">{{ t('condominium.amount') }}</th>
                <th class="number">{{ t('condominium.openAmount') }}</th>
                <th class="number">{{ t('condominium.balance') }}</th>
              </tr>
            </thead>
            <tbody>
              @for (e of a.entries; track $index) {
                <tr>
                  <td>{{ formatDate(e.date, lang) }}</td>
                  <td>
                    @if (e.payment) {
                      {{ t('condominium.payment') }}
                    } @else {
                      {{ t('charges.types.' + e.type) }}
                      @if (e.periodFrom) {
                        ({{ formatPeriod(e.periodFrom, e.periodTo, lang) }})
                      }
                    }
                    @if (e.description) {
                      · {{ e.description }}
                    }
                  </td>
                  <td class="number">
                    <ot-money [amount]="e.amount" [direction]="e.payment ? 'in' : 'out'" />
                  </td>
                  <td class="number">
                    {{ e.open === undefined ? '' : formatMoney(e.open, lang) }}
                  </td>
                  <td class="number"><ot-money [amount]="-e.balance" direction="signed" /></td>
                </tr>
              } @empty {
                <tr>
                  <td colspan="5">{{ t('condominium.noEntries') }}</td>
                </tr>
              }
            </tbody>
          </table>
        </div>
        <ot-sepa-mandates-section
          [unitAccountId]="a.account.id"
          [debtorName]="a.account.owners[0] ?? ''"
          [canEdit]="currentUser.canEditAccounting()"
        />
        @if (currentUser.canEditAccounting()) {
          <h3>{{ t('condominium.manualCharge') }}</h3>
          <form
            class="inline"
            [formGroup]="chargeForm"
            (submit)="$event.preventDefault(); charge()"
          >
            <mat-form-field>
              <mat-label>{{ t('condominium.description') }}</mat-label>
              <input matInput formControlName="description" />
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('condominium.amount') }}</mat-label>
              <input matInput type="number" step="0.01" formControlName="amount" />
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('condominium.dueDate') }}</mat-label>
              <input [matDatepicker]="pickerDuedate" matInput formControlName="dueDate" />
              <mat-datepicker-toggle matIconSuffix [for]="pickerDuedate" />
              <mat-datepicker #pickerDuedate />
            </mat-form-field>
            <button matButton="tonal" type="submit" [disabled]="busy()">
              {{ t('condominium.addCharge') }}
            </button>
          </form>
        }
      }
    </ng-container>
  `,
  styles: `
    .inline {
      display: flex;
      flex-wrap: wrap;
      gap: var(--ot-space-2);
      align-items: baseline;
    }
  `,
})
export class UnitAccountPage {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  protected readonly currentUser = inject(CurrentUserService);

  readonly id = input.required<string>();

  protected readonly formatDate = formatDate;
  protected readonly formatMoney = formatMoney;
  protected readonly formatPeriod = formatPeriod;
  protected readonly busy = signal(false);
  protected readonly account = resource({
    params: () => ({ id: Number(this.id()) }),
    loader: ({ params }) => this.api.invoke(getUnitAccount, params),
  });
  protected readonly chargeForm = new FormGroup({
    description: new FormControl('', { nonNullable: true, validators: Validators.required }),
    amount: new FormControl<number | null>(null, [Validators.required, Validators.min(0.01)]),
    dueDate: new FormControl('', { nonNullable: true, validators: Validators.required }),
  });

  protected async charge(): Promise<void> {
    if (this.chargeForm.invalid) {
      this.chargeForm.markAllAsTouched();
      return;
    }
    const v = this.chargeForm.getRawValue();
    this.busy.set(true);
    try {
      this.account.set(
        await this.api.invoke(createUnitAccountCharge, {
          id: Number(this.id()),
          body: { description: v.description.trim(), amount: v.amount!, dueDate: v.dueDate },
        }),
      );
      this.chargeForm.reset();
      this.feedback.saved();
    } catch (error) {
      this.feedback.failed(error, this.chargeForm, () => this.account.reload());
    } finally {
      this.busy.set(false);
    }
  }
}
