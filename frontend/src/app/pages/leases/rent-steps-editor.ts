import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { FormArray, FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective } from '@jsverse/transloco';

import { RentStepRequest, RentTermResponse } from '../../api';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';
import { berlinDay, formatDate, formatMoney } from '../../core/format';
import { maxDecimals, validationMessage } from '../../core/forms/validation-messages';

export type RentStepForm = FormGroup<{
  validFrom: FormControl<string>;
  baseRent: FormControl<number | null>;
  termId: FormControl<number | null>;
  version: FormControl<number | null>;
}>;

/** A step that already took effect: shown, not changed here (decision 642). */
export interface PastRentStep {
  readonly validFrom: string;
  readonly baseRent: number;
}

export function rentStepForm(step?: Partial<RentStepRequest>): RentStepForm {
  return new FormGroup({
    validFrom: new FormControl(step?.validFrom ?? '', {
      nonNullable: true,
      validators: Validators.required,
    }),
    baseRent: new FormControl<number | null>(step?.baseRent ?? null, [
      Validators.required,
      Validators.min(0.01),
      maxDecimals(2),
    ]),
    termId: new FormControl<number | null>(step?.termId ?? null),
    version: new FormControl<number | null>(step?.version ?? null),
  });
}

/** The base rent of a term: the sum of its base rent lines. */
export function baseRentOf(term: RentTermResponse): number {
  return term.components
    .filter((c) => c.type === 'BASE_RENT')
    .reduce((sum, c) => sum + Number(c.amount), 0);
}

/** Today in Europe/Berlin as ISO date; steps after it can still be changed in the lease window. */
export function todayIso(): string {
  return berlinDay(new Date().toISOString());
}

/** The steps of a lease that can be changed in the lease window: its future STEP terms. */
export function rentStepsForm(
  terms: readonly RentTermResponse[] = [],
  today = todayIso(),
): FormArray<RentStepForm> {
  return new FormArray(
    terms
      .filter((t) => t.reason === 'STEP' && t.validFrom > today)
      .map((t) =>
        rentStepForm({
          validFrom: t.validFrom,
          baseRent: baseRentOf(t),
          termId: t.id,
          version: t.version,
        }),
      ),
  );
}

/** The steps that already took effect (from today or earlier). */
export function pastRentSteps(
  terms: readonly RentTermResponse[] = [],
  today = todayIso(),
): PastRentStep[] {
  return terms
    .filter((t) => t.reason === 'STEP' && t.validFrom <= today)
    .map((t) => ({ validFrom: t.validFrom, baseRent: baseRentOf(t) }));
}

export function rentStepRequests(form: FormArray<RentStepForm>): RentStepRequest[] {
  return form.getRawValue().map((s) => ({
    validFrom: s.validFrom,
    baseRent: s.baseRent!,
    ...(s.termId === null ? {} : { termId: s.termId, version: s.version ?? 0 }),
  }));
}

/**
 * The steps of a stepped rent in the lease window (requirement 222, L52): rows of date and new base rent. Steps that
 * already took effect are listed read-only; they change with "Change rent" on the lease page (decision 642).
 */
@Component({
  selector: 'ot-rent-steps-editor',
  imports: [
    DATE_PICKER,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatTooltipModule,
    ReactiveFormsModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      <section data-testid="rent-steps">
        <h3>{{ t('leases.steps.title') }}</h3>
        <p class="hint">{{ t('leases.steps.hint') }}</p>
        @if (past().length > 0) {
          <ul class="past" data-testid="rent-steps-past">
            @for (step of past(); track step.validFrom) {
              <li>
                {{
                  t('leases.steps.line', {
                    date: formatDate(step.validFrom, lang),
                    amount: formatMoney(step.baseRent, lang),
                  })
                }}
              </li>
            }
          </ul>
          <p class="hint" data-testid="rent-steps-past-hint">{{ t('leases.steps.pastHint') }}</p>
        }
        @for (row of steps().controls; track row; let i = $index) {
          <div class="row" [formGroup]="row" [attr.data-testid]="'rent-step-' + i">
            <mat-form-field class="date">
              <mat-label>{{ t('leases.steps.validFrom') }}</mat-label>
              <input
                matInput
                [matDatepicker]="picker"
                formControlName="validFrom"
                [attr.data-testid]="'rent-step-date-' + i"
              />
              <mat-datepicker-toggle matIconSuffix [for]="picker" />
              <mat-datepicker #picker />
              @if (message(row.controls.validFrom.errors); as m) {
                <mat-error [attr.data-testid]="'rent-step-date-error-' + i">{{
                  t(m.key, m.params)
                }}</mat-error>
              }
            </mat-form-field>
            <mat-form-field class="amount">
              <mat-label>{{ t('leases.steps.baseRent') }}</mat-label>
              <input
                matInput
                type="number"
                step="0.01"
                formControlName="baseRent"
                [attr.data-testid]="'rent-step-amount-' + i"
              />
              <span matTextSuffix>€</span>
              @if (message(row.controls.baseRent.errors); as m) {
                <mat-error>{{ t(m.key, m.params) }}</mat-error>
              }
            </mat-form-field>
            <button
              matIconButton
              type="button"
              [attr.aria-label]="t('leases.steps.remove')"
              [matTooltip]="t('leases.steps.remove')"
              [attr.data-testid]="'rent-step-remove-' + i"
              (click)="steps().removeAt(i)"
            >
              <mat-icon>do_not_disturb_on</mat-icon>
            </button>
          </div>
        }
        <button matButton type="button" data-testid="rent-step-add" (click)="add()">
          <mat-icon>add</mat-icon>{{ t('leases.steps.add') }}
        </button>
      </section>
    </ng-container>
  `,
  styles: `
    .hint {
      margin-top: 0;
      color: var(--mat-sys-on-surface-variant);
    }
    .past {
      margin: 0 0 var(--ot-space-2);
    }
    .row {
      display: flex;
      gap: var(--ot-space-3);
      align-items: baseline;
      flex-wrap: wrap;
    }
    .date {
      flex: 1 1 12rem;
    }
    .amount {
      flex: 0 1 10rem;
    }
  `,
})
export class RentStepsEditor {
  readonly steps = input.required<FormArray<RentStepForm>>();
  readonly past = input<readonly PastRentStep[]>([]);
  protected readonly formatDate = formatDate;
  protected readonly formatMoney = formatMoney;

  protected add(): void {
    this.steps().push(rentStepForm());
  }

  protected message(errors: Parameters<typeof validationMessage>[0]) {
    return validationMessage(errors);
  }
}
