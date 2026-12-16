import {
  ChangeDetectionStrategy,
  Component,
  effect,
  inject,
  resource,
  signal,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import {
  FormControl,
  FormGroup,
  ReactiveFormsModule,
  ValidatorFn,
  Validators,
} from '@angular/forms';
import { MatAutocompleteModule } from '@angular/material/autocomplete';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective } from '@jsverse/transloco';

import {
  Api,
  OwnershipRequest,
  OwnershipResponse,
  createOwnership,
  listContacts,
  updateOwnership,
} from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { validPeriod, validationMessage, wholeNumber } from '../../core/forms/validation-messages';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';
import { Notice } from '../../core/layout/notice';

/** A unit the ownership can refer to, with the label shown in the selection. */
export interface OwnershipUnitOption {
  readonly id: number;
  readonly label: string;
}

export interface OwnershipFormData {
  readonly propertyId: number;
  readonly units: readonly OwnershipUnitOption[];
  readonly ownership?: OwnershipResponse;
}

export type OwnershipFormResult = OwnershipResponse | 'reload' | undefined;

/** A contact selected as owner. */
interface OwnerOption {
  readonly id: number;
  readonly displayName: string;
}

const SEARCH_DELAY_MS = 250;
const SEARCH_RESULTS = 10;
const MAX_SHARE_PART = 10_000;

/** The owner must be chosen from the suggestions, typed text alone is not enough. */
const selectedContact: ValidatorFn = (control) =>
  control.value && typeof control.value !== 'object' ? { selectContact: true } : null;

/**
 * Group validator: the share is at most 1/1 (like the backend's @ShareAtMostOne). The error is set
 * at `shareNumerator`.
 */
const shareAtMostOne: ValidatorFn = (group) => {
  const numerator = group.get('shareNumerator');
  const denominator = group.get('shareDenominator');
  if (!numerator || !denominator) {
    return null;
  }
  const invalid =
    typeof numerator.value === 'number' &&
    typeof denominator.value === 'number' &&
    numerator.value > denominator.value;
  const others = Object.fromEntries(
    Object.entries(numerator.errors ?? {}).filter(([key]) => key !== 'shareAtMostOne'),
  );
  if (invalid) {
    numerator.setErrors({ ...others, shareAtMostOne: true });
  } else {
    numerator.setErrors(Object.keys(others).length ? others : null);
  }
  return null;
};

function sharePart(value: number | undefined): FormControl<number | null> {
  return new FormControl<number | null>(value ?? 1, [
    Validators.required,
    Validators.min(1),
    Validators.max(MAX_SHARE_PART),
    wholeNumber,
  ]);
}

/** Waits before searching, so typing does not send a request per key; aborted by the next key. */
function delay(ms: number, abortSignal: AbortSignal): Promise<void> {
  return new Promise((resolve, reject) => {
    const timer = setTimeout(resolve, ms);
    abortSignal.addEventListener(
      'abort',
      () => {
        clearTimeout(timer);
        reject(abortSignal.reason);
      },
      { once: true },
    );
  });
}

/** Add or change an owner of a property or of one of its units (requirement 004). */
@Component({
  selector: 'ot-ownership-form-dialog',
  imports: [
    DATE_PICKER,
    ReactiveFormsModule,
    MatAutocompleteModule,
    MatDialogModule,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    Notice,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>
        {{ t(data.ownership ? 'ownerships.form.editTitle' : 'ownerships.form.createTitle') }}
      </h2>
      <form [formGroup]="form" (ngSubmit)="save()">
        <mat-dialog-content class="content">
          <mat-form-field>
            <mat-label>{{ t('ownerships.fields.owner') }}</mat-label>
            <input
              matInput
              formControlName="ownerContactId"
              data-testid="ownership-owner"
              [matAutocomplete]="ownerSuggestions"
            />
            <mat-autocomplete #ownerSuggestions="matAutocomplete" [displayWith]="ownerName">
              @for (contact of suggestions(); track contact.id) {
                <mat-option
                  [value]="contact"
                  [attr.data-testid]="'ownership-owner-option-' + contact.id"
                >
                  {{ contact.displayName }}
                </mat-option>
              }
            </mat-autocomplete>
            <mat-hint>{{ t('ownerships.form.ownerHint') }}</mat-hint>
            @if (message('ownerContactId'); as m) {
              <mat-error data-testid="ownership-owner-error">{{ t(m.key, m.params) }}</mat-error>
            }
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('ownerships.fields.scope') }}</mat-label>
            <mat-select formControlName="unitId" data-testid="ownership-scope">
              <mat-option [value]="null" data-testid="ownership-scope-property">
                {{ t('ownerships.wholeProperty') }}
              </mat-option>
              @for (unit of data.units; track unit.id) {
                <mat-option [value]="unit.id" [attr.data-testid]="'ownership-scope-' + unit.id">
                  {{ unit.label }}
                </mat-option>
              }
            </mat-select>
            @if (message('unitId'); as m) {
              <mat-error>{{ t(m.key, m.params) }}</mat-error>
            }
          </mat-form-field>
          <!-- Requirement 215: one owner of a unit receives the letters about it. -->
          @if (scope() !== null) {
            <div class="recipient">
              <mat-checkbox
                formControlName="letterRecipient"
                data-testid="ownership-letter-recipient"
              >
                {{ t('ownerships.fields.letterRecipient') }}
              </mat-checkbox>
              <p class="hint">{{ t('ownerships.form.letterRecipientHint') }}</p>
              @if (message('letterRecipient'); as m) {
                <ot-notice tone="error" role="alert" data-testid="ownership-letter-recipient-error">
                  {{ t(m.key, m.params) }}
                </ot-notice>
              }
            </div>
          }
          <div class="row share">
            <mat-form-field>
              <mat-label>{{ t('ownerships.fields.shareNumerator') }}</mat-label>
              <input
                matInput
                type="number"
                min="1"
                [max]="maxSharePart"
                formControlName="shareNumerator"
                data-testid="ownership-share-numerator"
              />
              @if (message('shareNumerator'); as m) {
                <mat-error data-testid="ownership-share-numerator-error">
                  {{ t(m.key, m.params) }}
                </mat-error>
              }
            </mat-form-field>
            <span class="slash" aria-hidden="true">/</span>
            <mat-form-field>
              <mat-label>{{ t('ownerships.fields.shareDenominator') }}</mat-label>
              <input
                matInput
                type="number"
                min="1"
                [max]="maxSharePart"
                formControlName="shareDenominator"
                data-testid="ownership-share-denominator"
              />
              @if (message('shareDenominator'); as m) {
                <mat-error>{{ t(m.key, m.params) }}</mat-error>
              }
            </mat-form-field>
          </div>
          <div class="row">
            <mat-form-field>
              <mat-label>{{ t('ownerships.fields.validFrom') }}</mat-label>
              <input
                [matDatepicker]="pickerValidfrom"
                matInput
                formControlName="validFrom"
                data-testid="ownership-valid-from"
              />
              <mat-datepicker-toggle matIconSuffix [for]="pickerValidfrom" />
              <mat-datepicker #pickerValidfrom />
              @if (message('validFrom'); as m) {
                <mat-error data-testid="ownership-valid-from-error">{{
                  t(m.key, m.params)
                }}</mat-error>
              }
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('ownerships.fields.validTo') }}</mat-label>
              <input
                [matDatepicker]="pickerValidto"
                matInput
                formControlName="validTo"
                data-testid="ownership-valid-to"
              />
              <mat-datepicker-toggle matIconSuffix [for]="pickerValidto" />
              <mat-datepicker #pickerValidto />
              @if (message('validTo'); as m) {
                <mat-error data-testid="ownership-valid-to-error">{{
                  t(m.key, m.params)
                }}</mat-error>
              }
            </mat-form-field>
          </div>
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
          <button
            matButton="filled"
            type="submit"
            data-testid="ownership-save"
            [disabled]="saving()"
          >
            {{ t('common.save') }}
          </button>
        </mat-dialog-actions>
      </form>
    </ng-container>
  `,
  styles: `
    .content {
      display: flex;
      flex-direction: column;
      min-width: min(36rem, 80vw);
    }
    .row {
      display: flex;
      gap: var(--ot-space-4);
      flex-wrap: wrap;
    }
    .row > mat-form-field {
      flex: 1 1 10rem;
    }
    .share {
      align-items: baseline;
      flex-wrap: nowrap;
    }
    .slash {
      font-size: 1.5rem;
    }
    .recipient {
      margin-bottom: var(--ot-space-4);
    }
    .recipient .hint {
      margin: 0;
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
    }
  `,
})
export class OwnershipFormDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly dialogRef =
    inject<MatDialogRef<OwnershipFormDialog, OwnershipFormResult>>(MatDialogRef);
  protected readonly data = inject<OwnershipFormData>(MAT_DIALOG_DATA);

  protected readonly maxSharePart = MAX_SHARE_PART;
  protected readonly saving = signal(false);

  protected readonly form = new FormGroup(
    {
      ownerContactId: new FormControl<OwnerOption | string | null>(this.initialOwner(), [
        Validators.required,
        selectedContact,
      ]),
      unitId: new FormControl<number | null>(this.data.ownership?.unitId ?? null),
      shareNumerator: sharePart(this.data.ownership?.shareNumerator),
      shareDenominator: sharePart(this.data.ownership?.shareDenominator),
      validFrom: new FormControl(this.data.ownership?.validFrom ?? '', { nonNullable: true }),
      validTo: new FormControl(this.data.ownership?.validTo ?? '', { nonNullable: true }),
      letterRecipient: new FormControl(this.data.ownership?.letterRecipient ?? false, {
        nonNullable: true,
      }),
    },
    { validators: [validPeriod, shareAtMostOne] },
  );

  /** The chosen unit; null for the whole property, which has no recipient of letters. */
  protected readonly scope = toSignal(this.form.controls.unitId.valueChanges, {
    initialValue: this.form.controls.unitId.value,
  });

  constructor() {
    effect(() => {
      if (this.scope() === null) {
        this.form.controls.letterRecipient.setValue(false);
      }
    });
  }

  private readonly ownerInput = toSignal(this.form.controls.ownerContactId.valueChanges, {
    initialValue: this.form.controls.ownerContactId.value,
  });

  /** Contacts matching the typed text; nothing is loaded while a contact is selected. */
  private readonly contacts = resource({
    params: () => {
      const value = this.ownerInput();
      return typeof value === 'string' || value === null ? { q: (value ?? '').trim() } : undefined;
    },
    loader: async ({ params, abortSignal }) => {
      await delay(SEARCH_DELAY_MS, abortSignal);
      const page = await this.api.invoke(listContacts, {
        ...(params.q ? { q: params.q } : {}),
        size: SEARCH_RESULTS,
        sort: 'name',
      });
      return page.items.map(({ id, displayName }) => ({ id, displayName }));
    },
  });

  protected readonly suggestions = (): readonly OwnerOption[] =>
    this.contacts.hasValue() ? this.contacts.value() : [];

  protected readonly ownerName = (owner: OwnerOption | string | null): string =>
    typeof owner === 'object' && owner ? owner.displayName : (owner ?? '');

  protected message(
    field:
      | 'ownerContactId'
      | 'unitId'
      | 'shareNumerator'
      | 'shareDenominator'
      | 'validFrom'
      | 'validTo'
      | 'letterRecipient',
  ) {
    return validationMessage(this.form.controls[field].errors);
  }

  protected async save(): Promise<void> {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    const body: OwnershipRequest = {
      ownerContactId: (v.ownerContactId as OwnerOption).id,
      ...(v.unitId === null ? {} : { unitId: v.unitId }),
      shareNumerator: v.shareNumerator!,
      shareDenominator: v.shareDenominator!,
      ...(v.validFrom ? { validFrom: v.validFrom } : {}),
      ...(v.validTo ? { validTo: v.validTo } : {}),
      ...(v.unitId !== null && v.letterRecipient ? { letterRecipient: true } : {}),
    };
    this.saving.set(true);
    try {
      const { propertyId, ownership } = this.data;
      const saved = ownership
        ? await this.api.invoke(updateOwnership, {
            propertyId,
            ownershipId: ownership.id,
            body: { ...body, version: ownership.version },
          })
        : await this.api.invoke(createOwnership, { propertyId, body });
      this.feedback.saved();
      this.dialogRef.close(saved);
    } catch (error) {
      this.feedback.failed(error, this.form, () => this.dialogRef.close('reload'));
    } finally {
      this.saving.set(false);
    }
  }

  private initialOwner(): OwnerOption | null {
    const ownership = this.data.ownership;
    return ownership ? { id: ownership.ownerContactId, displayName: ownership.ownerName } : null;
  }
}
