import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { FormArray, FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective } from '@jsverse/transloco';

import { RentComponentRequest, RentComponentResponse } from '../../api';
import { maxDecimals, validationMessage } from '../../core/forms/validation-messages';

export type RentComponentType = RentComponentRequest['type'];

export const RENT_COMPONENT_TYPES: readonly RentComponentType[] = [
  'BASE_RENT',
  'UTILITY_PREPAYMENT',
  'HEATING_PREPAYMENT',
  'UTILITY_FLAT_RATE',
  'PARKING',
  'FURNITURE_SURCHARGE',
  'SUBLETTING_SURCHARGE',
  'OTHER',
];

export type RentComponentForm = FormGroup<{
  type: FormControl<RentComponentType>;
  amount: FormControl<number | null>;
  description: FormControl<string>;
}>;

export function rentComponentForm(component?: Partial<RentComponentResponse>): RentComponentForm {
  return new FormGroup({
    type: new FormControl<RentComponentType>(component?.type ?? 'BASE_RENT', {
      nonNullable: true,
    }),
    amount: new FormControl<number | null>(component?.amount ?? null, [
      Validators.required,
      Validators.min(0.01),
      maxDecimals(2),
    ]),
    description: new FormControl(component?.description ?? '', {
      nonNullable: true,
      validators: Validators.maxLength(200),
    }),
  });
}

/** Rent components of a new lease or rent term: base rent, prepayments and the like. */
export function rentComponentsForm(
  components: readonly Partial<RentComponentResponse>[] = [
    { type: 'BASE_RENT' },
    { type: 'UTILITY_PREPAYMENT' },
  ],
): FormArray<RentComponentForm> {
  return new FormArray(
    components.map((c) => rentComponentForm(c)),
    Validators.required,
  );
}

export function rentComponentRequests(form: FormArray<RentComponentForm>): RentComponentRequest[] {
  return form.getRawValue().map((c) => ({
    type: c.type,
    amount: c.amount!,
    ...(c.description.trim() ? { description: c.description.trim() } : {}),
  }));
}

/** Rows of type, amount and description with add and remove buttons. */
@Component({
  selector: 'ot-rent-components-editor',
  imports: [
    MatTooltipModule,
    ReactiveFormsModule,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      @for (row of components().controls; track row; let i = $index) {
        <div class="row" [formGroup]="row" [attr.data-testid]="'rent-component-' + i">
          <mat-form-field class="type">
            <mat-label>{{ t('leases.fields.componentType') }}</mat-label>
            <mat-select formControlName="type" [attr.data-testid]="'rent-component-type-' + i">
              @for (type of types; track type) {
                <mat-option [value]="type">{{ t('leases.components.' + type) }}</mat-option>
              }
            </mat-select>
          </mat-form-field>
          <mat-form-field class="amount">
            <mat-label>{{ t('leases.fields.amount') }}</mat-label>
            <input
              matInput
              type="number"
              step="0.01"
              formControlName="amount"
              [attr.data-testid]="'rent-component-amount-' + i"
            />
            <span matTextSuffix>€</span>
            @if (message(row); as m) {
              <mat-error>{{ t(m.key, m.params) }}</mat-error>
            }
          </mat-form-field>
          @if (row.controls.type.value === 'OTHER') {
            <mat-form-field class="description">
              <mat-label>{{ t('leases.fields.componentDescription') }}</mat-label>
              <input matInput formControlName="description" />
            </mat-form-field>
          }
          <button
            matIconButton
            type="button"
            [attr.aria-label]="t('leases.removeComponent')"
            [matTooltip]="
              components().length === 1
                ? t('leases.oneComponentNeeded')
                : t('leases.removeComponent')
            "
            [disabled]="components().length === 1"
            disabledInteractive
            (click)="components().removeAt(i)"
          >
            <mat-icon>do_not_disturb_on</mat-icon>
          </button>
        </div>
      }
      <button
        matButton
        type="button"
        data-testid="rent-component-add"
        (click)="components().push(newRow())"
      >
        <mat-icon>add</mat-icon>
        {{ t('leases.addComponent') }}
      </button>
    </ng-container>
  `,
  styles: `
    .row {
      display: flex;
      gap: var(--ot-space-3);
      align-items: baseline;
      flex-wrap: wrap;
    }
    .type {
      flex: 1 1 14rem;
    }
    .amount {
      flex: 0 1 9rem;
    }
    .description {
      flex: 1 1 12rem;
    }
  `,
})
export class RentComponentsEditor {
  readonly components = input.required<FormArray<RentComponentForm>>();
  protected readonly types = RENT_COMPONENT_TYPES;

  protected newRow(): RentComponentForm {
    const used = new Set(
      this.components()
        .getRawValue()
        .map((c) => c.type),
    );
    return rentComponentForm({ type: this.types.find((t) => !used.has(t)) ?? 'OTHER' });
  }

  protected message(row: RentComponentForm) {
    return validationMessage(row.controls.amount.errors);
  }
}
