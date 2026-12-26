import { ChangeDetectionStrategy, Component, inject, resource, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormArray, FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatAutocompleteModule } from '@angular/material/autocomplete';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective, TranslocoPipe } from '@jsverse/transloco';

import {
  Api,
  LoanDetailsResponse,
  LoanRequest,
  LoanResponse,
  createLoan,
  listProperties,
  updateLoan,
} from '../../api';
import {
  ContactOption,
  contactName,
  contactSuggestions,
  selectedContact,
} from '../../core/contacts/contact-search';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { maxDecimals, validationMessage } from '../../core/forms/validation-messages';

export type LoanType = LoanResponse['type'];
export type LoanPurpose = LoanResponse['purpose'];

/** A contact field: a chosen contact, the typed text, or empty. */
type ContactInput = ContactOption | string | null;

export const LOAN_TYPES: readonly LoanType[] = ['ANNUITY', 'REPAYMENT', 'BULLET'];
export const LOAN_PURPOSES: readonly LoanPurpose[] = ['PURCHASE', 'MODERNIZATION', 'OTHER'];

export interface LoanDialogData {
  readonly loan?: LoanResponse;
  /** Preselected property (from the property page) with 100 %. */
  readonly propertyId?: number;
}

type ShareForm = FormGroup<{
  propertyId: FormControl<number | null>;
  sharePercent: FormControl<number | null>;
}>;

function share(propertyId: number | null, percent: number | null): ShareForm {
  return new FormGroup({
    propertyId: new FormControl<number | null>(propertyId, Validators.required),
    sharePercent: new FormControl<number | null>(percent, [
      Validators.required,
      Validators.min(0.01),
      Validators.max(100),
      maxDecimals(2),
    ]),
  });
}

/** Record or change a loan (requirement 070). */
@Component({
  selector: 'ot-loan-dialog',
  imports: [
    MatTooltipModule,
    ReactiveFormsModule,
    MatAutocompleteModule,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    TranslocoDirective,
    TranslocoPipe,
    DATE_PICKER,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: '../leases/lease-dialogs.scss',
  template: `
    <ng-container *transloco="let t; read: 'loans'">
      <h2 mat-dialog-title>{{ t(data.loan ? 'editTitle' : 'createTitle') }}</h2>
      <form [formGroup]="form" (ngSubmit)="save()">
        <mat-dialog-content class="content">
          <div class="row">
            <mat-form-field>
              <mat-label>{{ t('fields.lender') }}</mat-label>
              <input
                matInput
                formControlName="lender"
                [matAutocomplete]="lenders"
                data-testid="loan-lender"
              />
              <mat-autocomplete #lenders="matAutocomplete" [displayWith]="contactName">
                @for (c of lenderSuggestions(); track c.id) {
                  <mat-option [value]="c">{{ c.displayName }}</mat-option>
                }
              </mat-autocomplete>
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('fields.loanNumber') }}</mat-label>
              <input matInput formControlName="loanNumber" data-testid="loan-number" />
            </mat-form-field>
          </div>
          <div class="row">
            <mat-form-field>
              <mat-label>{{ t('fields.owner') }}</mat-label>
              <input
                matInput
                formControlName="owner"
                [matAutocomplete]="owners"
                data-testid="loan-owner"
              />
              <mat-autocomplete #owners="matAutocomplete" [displayWith]="contactName">
                @for (c of ownerSuggestions(); track c.id) {
                  <mat-option [value]="c">{{ c.displayName }}</mat-option>
                }
              </mat-autocomplete>
              <mat-hint>{{ t('fields.ownerHint') }}</mat-hint>
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('fields.purpose') }}</mat-label>
              <mat-select formControlName="purpose">
                @for (p of purposes; track p) {
                  <mat-option [value]="p">{{ t('purposes.' + p) }}</mat-option>
                }
              </mat-select>
            </mat-form-field>
          </div>
          @for (s of form.controls.properties.controls; track $index; let i = $index) {
            <div class="row" [formGroup]="s">
              <mat-form-field>
                <mat-label>{{ t('fields.property') }}</mat-label>
                <mat-select formControlName="propertyId" [attr.data-testid]="'loan-property-' + i">
                  @if (properties.hasValue()) {
                    @for (p of properties.value().items; track p.id) {
                      <mat-option [value]="p.id">{{ p.name }}</mat-option>
                    }
                  }
                </mat-select>
              </mat-form-field>
              <mat-form-field>
                <mat-label>{{ t('fields.share') }}</mat-label>
                <input
                  matInput
                  type="number"
                  formControlName="sharePercent"
                  [attr.data-testid]="'loan-share-' + i"
                />
                <span matTextSuffix>%</span>
              </mat-form-field>
              @if (form.controls.properties.length > 1) {
                <button
                  matIconButton
                  type="button"
                  [attr.aria-label]="t('removeProperty')"
                  [matTooltip]="t('removeProperty')"
                  (click)="removeProperty(i)"
                >
                  <mat-icon>delete</mat-icon>
                </button>
              }
            </div>
          }
          <button matButton type="button" (click)="addProperty()" data-testid="loan-add-property">
            <mat-icon>add</mat-icon>
            {{ t('addProperty') }}
          </button>
          <div class="row">
            <mat-form-field>
              <mat-label>{{ t('fields.type') }}</mat-label>
              <mat-select formControlName="type" data-testid="loan-type">
                @for (lt of types; track lt) {
                  <mat-option [value]="lt" [attr.data-testid]="'loan-type-' + lt">{{
                    t('types.' + lt)
                  }}</mat-option>
                }
              </mat-select>
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('fields.principal') }}</mat-label>
              <input
                matInput
                type="number"
                formControlName="principal"
                data-testid="loan-principal"
              />
              <span matTextSuffix>€</span>
            </mat-form-field>
          </div>
          <div class="row">
            <mat-form-field>
              <mat-label>{{ t('fields.payoutDate') }}</mat-label>
              <input
                matInput
                [matDatepicker]="payout"
                formControlName="payoutDate"
                data-testid="loan-payout"
              />
              <mat-datepicker-toggle matIconSuffix [for]="payout" />
              <mat-datepicker #payout />
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('fields.firstInstalmentDate') }}</mat-label>
              <input
                matInput
                [matDatepicker]="first"
                formControlName="firstInstalmentDate"
                data-testid="loan-first"
              />
              <mat-datepicker-toggle matIconSuffix [for]="first" />
              <mat-datepicker #first />
            </mat-form-field>
          </div>
          <div class="row">
            <mat-form-field>
              <mat-label>{{ t('fields.interestRate') }}</mat-label>
              <input
                matInput
                type="number"
                step="0.001"
                formControlName="interestRate"
                data-testid="loan-rate"
              />
              <span matTextSuffix>%</span>
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('fields.fixedUntil') }}</mat-label>
              <input
                matInput
                [matDatepicker]="fixed"
                formControlName="fixedUntil"
                data-testid="loan-fixed-until"
              />
              <mat-datepicker-toggle matIconSuffix [for]="fixed" />
              <mat-datepicker #fixed />
            </mat-form-field>
          </div>
          <div class="row">
            @switch (form.controls.type.value) {
              @case ('ANNUITY') {
                <mat-form-field>
                  <mat-label>{{ t('fields.instalment') }}</mat-label>
                  <input
                    matInput
                    type="number"
                    formControlName="instalment"
                    data-testid="loan-instalment"
                  />
                  <span matTextSuffix>€</span>
                  @if (message('instalment'); as m) {
                    <mat-error>{{ m.key | transloco: m.params }}</mat-error>
                  }
                </mat-form-field>
              }
              @case ('REPAYMENT') {
                <mat-form-field>
                  <mat-label>{{ t('fields.repayment') }}</mat-label>
                  <input
                    matInput
                    type="number"
                    formControlName="repayment"
                    data-testid="loan-repayment"
                  />
                  <span matTextSuffix>€</span>
                </mat-form-field>
              }
              @case ('BULLET') {
                <mat-form-field>
                  <mat-label>{{ t('fields.endDate') }}</mat-label>
                  <input
                    matInput
                    [matDatepicker]="end"
                    formControlName="endDate"
                    data-testid="loan-end"
                  />
                  <mat-datepicker-toggle matIconSuffix [for]="end" />
                  <mat-datepicker #end />
                </mat-form-field>
              }
            }
          </div>
          <mat-form-field>
            <mat-label>{{ t('fields.notes') }}</mat-label>
            <textarea matInput rows="2" formControlName="notes"></textarea>
          </mat-form-field>
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          <button matButton type="button" mat-dialog-close>{{ t('cancel') }}</button>
          <button matButton="filled" type="submit" data-testid="loan-save" [disabled]="saving()">
            {{ t('save') }}
          </button>
        </mat-dialog-actions>
      </form>
    </ng-container>
  `,
})
export class LoanDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly dialogRef =
    inject<MatDialogRef<LoanDialog, LoanDetailsResponse | 'reload'>>(MatDialogRef);
  protected readonly data = inject<LoanDialogData>(MAT_DIALOG_DATA);

  protected readonly types = LOAN_TYPES;
  protected readonly purposes = LOAN_PURPOSES;
  protected readonly saving = signal(false);
  protected readonly contactName = contactName;
  protected readonly properties = resource({
    loader: () => this.api.invoke(listProperties, { size: 100, sort: 'name' }),
  });

  private readonly loan = this.data.loan;
  protected readonly form = new FormGroup({
    lender: new FormControl<ContactInput>(
      this.loan?.lenderContactId
        ? { id: this.loan.lenderContactId, displayName: this.loan.lenderName ?? '' }
        : null,
      selectedContact,
    ),
    owner: new FormControl<ContactInput>(
      this.loan?.ownerContactId
        ? { id: this.loan.ownerContactId, displayName: this.loan.ownerName ?? '' }
        : null,
      selectedContact,
    ),
    loanNumber: new FormControl(this.loan?.loanNumber ?? '', { nonNullable: true }),
    purpose: new FormControl<LoanPurpose>(this.loan?.purpose ?? 'PURCHASE', { nonNullable: true }),
    type: new FormControl<LoanType>(this.loan?.type ?? 'ANNUITY', { nonNullable: true }),
    principal: new FormControl<number | null>(this.loan?.principal ?? null, [
      Validators.required,
      Validators.min(0.01),
      maxDecimals(2),
    ]),
    payoutDate: new FormControl(this.loan?.payoutDate ?? '', {
      nonNullable: true,
      validators: Validators.required,
    }),
    firstInstalmentDate: new FormControl(this.loan?.firstInstalmentDate ?? '', {
      nonNullable: true,
      validators: Validators.required,
    }),
    interestRate: new FormControl<number | null>(this.loan?.interestRate ?? null, [
      Validators.required,
      Validators.min(0),
      Validators.max(99.999),
      maxDecimals(3),
    ]),
    fixedUntil: new FormControl(this.loan?.fixedUntil ?? '', { nonNullable: true }),
    instalment: new FormControl<number | null>(this.loan?.instalment ?? null, [
      Validators.min(0.01),
      maxDecimals(2),
    ]),
    repayment: new FormControl<number | null>(this.loan?.repayment ?? null, [
      Validators.min(0.01),
      maxDecimals(2),
    ]),
    endDate: new FormControl(this.loan?.endDate ?? '', { nonNullable: true }),
    notes: new FormControl(this.loan?.notes ?? '', { nonNullable: true }),
    properties: new FormArray<ShareForm>(
      this.loan
        ? this.loan.properties.map((p) => share(p.propertyId, p.sharePercent))
        : [share(this.data.propertyId ?? null, 100)],
    ),
  });

  private readonly lenderInput = toSignal(this.form.controls.lender.valueChanges, {
    initialValue: this.form.controls.lender.value,
  });
  private readonly ownerInput = toSignal(this.form.controls.owner.valueChanges, {
    initialValue: this.form.controls.owner.value,
  });
  protected readonly lenderSuggestions = contactSuggestions(this.lenderInput);
  protected readonly ownerSuggestions = contactSuggestions(this.ownerInput);

  protected message(field: 'instalment') {
    return validationMessage(this.form.controls[field].errors);
  }

  protected addProperty(): void {
    this.form.controls.properties.push(share(null, null));
  }

  protected removeProperty(index: number): void {
    this.form.controls.properties.removeAt(index);
  }

  protected async save(): Promise<void> {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    const contactId = (c: ContactInput) => (c && typeof c === 'object' ? c.id : undefined);
    const body: LoanRequest = {
      ...(contactId(v.lender) ? { lenderContactId: contactId(v.lender) } : {}),
      ...(contactId(v.owner) ? { ownerContactId: contactId(v.owner) } : {}),
      ...(v.loanNumber.trim() ? { loanNumber: v.loanNumber.trim() } : {}),
      purpose: v.purpose,
      type: v.type,
      principal: v.principal!,
      payoutDate: v.payoutDate,
      firstInstalmentDate: v.firstInstalmentDate,
      interestRate: v.interestRate!,
      ...(v.fixedUntil ? { fixedUntil: v.fixedUntil } : {}),
      ...(v.type === 'ANNUITY' && v.instalment !== null ? { instalment: v.instalment } : {}),
      ...(v.type === 'REPAYMENT' && v.repayment !== null ? { repayment: v.repayment } : {}),
      ...(v.type === 'BULLET' && v.endDate ? { endDate: v.endDate } : {}),
      ...(v.notes.trim() ? { notes: v.notes.trim() } : {}),
      properties: v.properties.map((p) => ({
        propertyId: p.propertyId!,
        sharePercent: p.sharePercent!,
      })),
    };
    this.saving.set(true);
    try {
      const saved = this.loan
        ? await this.api.invoke(updateLoan, {
            id: this.loan.id,
            body: { ...body, version: this.loan.version },
          })
        : await this.api.invoke(createLoan, { body });
      this.feedback.saved();
      this.dialogRef.close(saved);
    } catch (error) {
      this.feedback.failed(error, this.form, () => this.dialogRef.close('reload'));
    } finally {
      this.saving.set(false);
    }
  }
}
