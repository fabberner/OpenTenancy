import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  resource,
  signal,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormArray, FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatAutocompleteModule } from '@angular/material/autocomplete';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatRadioModule } from '@angular/material/radio';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective } from '@jsverse/transloco';

import {
  Api,
  LeaseSummaryResponse,
  PaymentResponse,
  allocatePayment,
  listLeases,
  listManagedBankAccounts,
  listPaymentSuggestions,
  splitPayment,
} from '../../api';
import { formatDate, formatMoney } from '../../core/format';
import { formatIban } from '../../core/forms/iban';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { EmptyState } from '../../core/layout/empty-state';

/** A lease or WEG unit account (ADR-020) the payment can be assigned to. */
interface LeaseChoice {
  readonly leaseId?: number;
  readonly unitAccountId?: number;
  readonly label: string;
}

/** Key of a suggestion in the radio group. */
function key(s: { leaseId?: number | null; unitAccountId?: number | null }): string {
  return s.leaseId ? `L${s.leaseId}` : `U${s.unitAccountId}`;
}

const SEARCH_RESULTS = 10;
/** Requirement 214 (decision 605): a payment is split into 2 to 10 parts. */
const MIN_PARTS = 2;
const MAX_PARTS = 10;

type PartForm = FormGroup<{
  debtor: FormControl<LeaseChoice | string | null>;
  amount: FormControl<number | null>;
}>;

/** An amount in cents, so the rest is computed without floating point errors. */
function cents(value: number | null | undefined): number {
  return Math.round((value ?? 0) * 100);
}

/**
 * Assign an open payment to a lease (requirement 008): suggestions from the matching rules or any lease found by
 * search. The backend allocates the amount to the open charges by the legal order.
 */
@Component({
  selector: 'ot-payment-allocation-dialog',
  imports: [
    EmptyState,
    ReactiveFormsModule,
    MatAutocompleteModule,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatRadioModule,
    MatTooltipModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: '../leases/lease-dialogs.scss',
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      <h2 mat-dialog-title>{{ t('payments.allocate.title') }}</h2>
      <mat-dialog-content class="content">
        <dl class="payment">
          <dt>{{ t('payments.fields.bookingDate') }}</dt>
          <dd>{{ formatDate(data.bookingDate, lang) }}</dd>
          <dt>{{ t('payments.fields.amount') }}</dt>
          <dd>{{ formatMoney(data.amount, lang) }}</dd>
          <dt>{{ t('payments.fields.sender') }}</dt>
          <dd>{{ data.counterpartyName || '–' }} {{ formatIban(data.counterpartyIban) }}</dd>
          <dt>{{ t('payments.fields.purpose') }}</dt>
          <dd>{{ data.purpose || '–' }}</dd>
        </dl>
        @if (splitting()) {
          <!-- Requirement 214 (L20): one payment for several leases or unit accounts. -->
          <h3>{{ t('payments.split.title') }}</h3>
          <p class="hint">{{ t('payments.split.intro') }}</p>
          @if (account(); as a) {
            @if (a.propertyIds.length) {
              <p class="hint">{{ t('payments.allocate.onlyProperties', { account: a.name }) }}</p>
            }
          }
          @for (part of parts.controls; track part; let i = $index) {
            <div class="part" [formGroup]="part">
              <mat-form-field class="part-debtor">
                <mat-label>{{ t('payments.split.debtor') }}</mat-label>
                <input
                  matInput
                  formControlName="debtor"
                  [attr.data-testid]="'split-debtor-' + i"
                  [matAutocomplete]="partSuggestions"
                  (input)="searchPart(i, $any($event.target).value)"
                />
                <mat-autocomplete #partSuggestions="matAutocomplete" [displayWith]="leaseLabel">
                  @for (l of partOptions(i); track key(l)) {
                    <mat-option [value]="l" [attr.data-testid]="'split-option-' + i + '-' + key(l)">
                      {{ l.label }}
                    </mat-option>
                  }
                </mat-autocomplete>
              </mat-form-field>
              <mat-form-field class="part-amount">
                <mat-label>{{ t('payments.fields.amount') }}</mat-label>
                <input
                  matInput
                  type="number"
                  min="0.01"
                  step="0.01"
                  formControlName="amount"
                  [attr.data-testid]="'split-amount-' + i"
                />
                <span matTextSuffix>€</span>
              </mat-form-field>
              <button
                matIconButton
                type="button"
                [attr.data-testid]="'split-remove-' + i"
                [attr.aria-label]="t('payments.split.remove')"
                [matTooltip]="
                  parts.length <= minParts
                    ? t('payments.split.minParts', { count: minParts })
                    : t('payments.split.remove')
                "
                [disabled]="parts.length <= minParts"
                disabledInteractive
                (click)="removePart(i)"
              >
                <mat-icon>close</mat-icon>
              </button>
            </div>
          }
          <div class="split-footer">
            <button
              matButton
              type="button"
              data-testid="split-add"
              [disabled]="parts.length >= maxParts"
              disabledInteractive
              [matTooltip]="
                parts.length >= maxParts ? t('payments.split.maxParts', { count: maxParts }) : ''
              "
              (click)="addPart()"
            >
              <mat-icon>add</mat-icon>{{ t('payments.split.add') }}
            </button>
            <span class="rest" [class.done]="rest() === 0" data-testid="split-rest">
              {{ t('payments.split.rest', { amount: formatMoney(rest() / 100, lang) }) }}
            </span>
          </div>
        } @else {
          @if (suggestions.hasValue() && suggestions.value().length) {
            <h3>{{ t('payments.allocate.suggestions') }}</h3>
            <mat-radio-group
              class="choices"
              [value]="selectedKey()"
              (change)="selectSuggestion($event.value)"
            >
              @for (s of suggestions.value(); track key(s)) {
                <mat-radio-button
                  [value]="key(s)"
                  [attr.data-testid]="
                    s.leaseId ? 'suggestion-' + s.leaseId : 'suggestion-unit-' + s.unitAccountId
                  "
                >
                  {{ s.tenantNames.join('; ') }} · {{ s.propertyName }} {{ s.unitNames.join(', ') }}
                  @if (s.unitAccountId) {
                    ({{ s.reference }})
                  }
                  <span class="hint">
                    {{ t('payments.reasons.' + s.reason) }} · {{ t('payments.allocate.open') }}
                    {{ formatMoney(s.openAmount, lang) }}
                  </span>
                </mat-radio-button>
              }
            </mat-radio-group>
          } @else if (suggestions.hasValue()) {
            <ot-empty-state
              [text]="t('payments.allocate.noSuggestions')"
              data-testid="no-suggestions"
            />
          }
          @if (account(); as a) {
            @if (a.propertyIds.length) {
              <p class="hint" data-testid="allocation-account-properties">
                {{ t('payments.allocate.onlyProperties', { account: a.name }) }}
              </p>
            }
          }
          <mat-form-field>
            <mat-label>{{ t('payments.allocate.search') }}</mat-label>
            <input
              matInput
              [formControl]="search"
              data-testid="allocation-search"
              [matAutocomplete]="leaseSuggestions"
            />
            <mat-autocomplete
              #leaseSuggestions="matAutocomplete"
              [displayWith]="leaseLabel"
              (optionSelected)="selected.set($event.option.value)"
            >
              @for (l of found(); track key(l)) {
                <mat-option [value]="l" [attr.data-testid]="'allocation-lease-' + l.leaseId">
                  {{ l.label }}
                </mat-option>
              }
            </mat-autocomplete>
          </mat-form-field>
          @if (selected(); as s) {
            <p data-testid="allocation-selected">
              {{ t('payments.allocate.selected', { lease: s.label }) }}
            </p>
          }
          @if (data.direction === 'IN') {
            <button
              matButton
              type="button"
              class="split-toggle"
              data-testid="allocation-split"
              (click)="startSplit()"
            >
              <mat-icon>call_split</mat-icon>{{ t('payments.split.start') }}
            </button>
          }
        }
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
        @if (splitting()) {
          <button matButton type="button" data-testid="split-back" (click)="splitting.set(false)">
            {{ t('payments.split.back') }}
          </button>
          <button
            matButton="filled"
            type="button"
            data-testid="split-save"
            [disabled]="!splitReady() || saving()"
            (click)="saveSplit()"
          >
            {{ t('payments.split.submit') }}
          </button>
        } @else {
          <button
            matButton="filled"
            type="button"
            data-testid="allocation-save"
            [disabled]="!selected() || saving()"
            (click)="save()"
          >
            {{ t('payments.allocate.submit') }}
          </button>
        }
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .payment {
      display: grid;
      grid-template-columns: max-content 1fr;
      gap: var(--ot-space-1) var(--ot-space-4);
      margin: 0 0 var(--ot-space-4);
    }
    .payment dt {
      color: var(--mat-sys-on-surface-variant);
    }
    .payment dd {
      margin: 0;
      overflow-wrap: anywhere;
    }
    .choices {
      display: flex;
      flex-direction: column;
      margin-bottom: var(--ot-space-4);
    }
    .part {
      display: flex;
      gap: var(--ot-space-2);
      align-items: baseline;
      flex-wrap: wrap;
    }
    .part-debtor {
      flex: 1 1 16rem;
    }
    .part-amount {
      flex: 0 1 9rem;
    }
    .split-footer {
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: var(--ot-space-2);
      flex-wrap: wrap;
    }
    .rest {
      font: var(--mat-sys-title-small);
      color: var(--mat-sys-error);
    }
    .rest.done {
      color: var(--mat-sys-on-surface-variant);
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class PaymentAllocationDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly dialogRef =
    inject<MatDialogRef<PaymentAllocationDialog, PaymentResponse | 'reload'>>(MatDialogRef);
  protected readonly data = inject<PaymentResponse>(MAT_DIALOG_DATA);

  protected readonly saving = signal(false);
  protected readonly selected = signal<LeaseChoice | null>(null);
  protected readonly search = new FormControl<LeaseChoice | string | null>(null);
  private readonly searchText = toSignal(this.search.valueChanges, { initialValue: null });

  protected readonly suggestions = resource({
    loader: () => this.api.invoke(listPaymentSuggestions, { id: this.data.id }),
  });
  /** Requirement 115: the account's properties; only their leases are offered (empty: the account is for all). */
  private readonly accounts = resource({
    params: () => (this.data.bankAccountId ? { id: this.data.bankAccountId } : undefined),
    loader: () => this.api.invoke(listManagedBankAccounts),
  });
  protected readonly account = computed(() =>
    this.accounts.hasValue()
      ? this.accounts.value().find((a) => a.id === this.data.bankAccountId)
      : undefined,
  );
  private readonly leases = resource({
    params: () => {
      const value = this.searchText();
      if (typeof value !== 'string' || value.trim().length < 2) {
        return undefined;
      }
      if (this.data.bankAccountId && !this.accounts.hasValue()) {
        return undefined;
      }
      return { q: value.trim(), propertyId: this.account()?.propertyIds ?? [] };
    },
    loader: ({ params }) =>
      this.api.invoke(listLeases, {
        q: params.q,
        size: SEARCH_RESULTS,
        ...(params.propertyId.length ? { propertyId: params.propertyId } : {}),
      }),
  });
  protected readonly found = (): readonly LeaseChoice[] =>
    this.leases.hasValue() ? this.leases.value().items.map((l) => choice(l)) : [];

  protected readonly formatDate = formatDate;
  protected readonly formatMoney = formatMoney;
  protected readonly formatIban = formatIban;
  protected readonly leaseLabel = (value: LeaseChoice | string | null): string =>
    typeof value === 'object' && value ? value.label : (value ?? '');

  protected readonly key = key;

  /** Requirement 214 (L20): the split mode with one row per part. */
  protected readonly splitting = signal(false);
  protected readonly minParts = MIN_PARTS;
  protected readonly maxParts = MAX_PARTS;
  protected readonly parts = new FormArray<PartForm>([]);
  private readonly partValues = toSignal(this.parts.valueChanges, { initialValue: [] });
  private readonly partResults = signal<Readonly<Record<number, readonly LeaseChoice[]>>>({});
  /** What is still to be split, in cents. */
  protected readonly rest = computed(
    () =>
      cents(this.data.amount) -
      this.partValues().reduce((sum, part) => sum + cents(part?.amount), 0),
  );
  protected readonly splitReady = computed(
    () =>
      this.rest() === 0 &&
      this.partValues().length >= MIN_PARTS &&
      this.partValues().every(
        (part) => typeof part?.debtor === 'object' && part.debtor && cents(part.amount) > 0,
      ),
  );

  protected startSplit(): void {
    if (this.parts.length === 0) {
      for (let i = 0; i < MIN_PARTS; i++) {
        this.addPart();
      }
    }
    this.splitting.set(true);
  }

  protected addPart(): void {
    if (this.parts.length < MAX_PARTS) {
      this.parts.push(
        new FormGroup({
          debtor: new FormControl<LeaseChoice | string | null>(null),
          amount: new FormControl<number | null>(null, [Validators.min(0.01)]),
        }),
      );
    }
  }

  protected removePart(index: number): void {
    if (this.parts.length > MIN_PARTS) {
      this.parts.removeAt(index);
      this.partResults.set({});
    }
  }

  /** The options of a part: the suggestions while nothing is typed, otherwise the leases found. */
  protected partOptions(index: number): readonly LeaseChoice[] {
    const found = this.partResults()[index];
    if (found) {
      return found;
    }
    return this.suggestions.hasValue()
      ? this.suggestions.value().map((s) => ({
          ...(s.leaseId ? { leaseId: s.leaseId } : {}),
          ...(s.unitAccountId ? { unitAccountId: s.unitAccountId } : {}),
          label: `${s.tenantNames.join('; ')} · ${s.propertyName} ${s.unitNames.join(', ')}${s.reference ? ` (${s.reference})` : ''}`,
        }))
      : [];
  }

  /** Searches the leases of the account's properties, like the single allocation. */
  protected async searchPart(index: number, text: string): Promise<void> {
    const q = text.trim();
    if (q.length < 2) {
      this.partResults.update((results) => {
        const others = { ...results };
        delete others[index];
        return others;
      });
      return;
    }
    const propertyId = this.account()?.propertyIds ?? [];
    const page = await this.api.invoke(listLeases, {
      q,
      size: SEARCH_RESULTS,
      ...(propertyId.length ? { propertyId } : {}),
    });
    this.partResults.update((results) => ({ ...results, [index]: page.items.map(choice) }));
  }

  protected async saveSplit(): Promise<void> {
    if (!this.splitReady()) {
      return;
    }
    this.saving.set(true);
    try {
      const saved = await this.api.invoke(splitPayment, {
        id: this.data.id,
        body: {
          version: this.data.version,
          parts: this.parts.getRawValue().map((part) => {
            const debtor = part.debtor as LeaseChoice;
            return {
              ...(debtor.leaseId
                ? { leaseId: debtor.leaseId }
                : { unitAccountId: debtor.unitAccountId }),
              amount: cents(part.amount) / 100,
            };
          }),
        },
      });
      this.feedback.saved();
      this.dialogRef.close(saved);
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.dialogRef.close('reload'));
    } finally {
      this.saving.set(false);
    }
  }

  protected selectedKey(): string | null {
    const s = this.selected();
    return s ? key(s) : null;
  }

  protected selectSuggestion(value: string): void {
    const suggestion = this.suggestions.value()?.find((s) => key(s) === value);
    if (suggestion) {
      this.selected.set({
        ...(suggestion.leaseId ? { leaseId: suggestion.leaseId } : {}),
        ...(suggestion.unitAccountId ? { unitAccountId: suggestion.unitAccountId } : {}),
        label: `${suggestion.tenantNames.join('; ')} · ${suggestion.propertyName}`,
      });
    }
  }

  protected async save(): Promise<void> {
    const lease = this.selected();
    if (!lease) {
      return;
    }
    this.saving.set(true);
    try {
      const saved = await this.api.invoke(allocatePayment, {
        id: this.data.id,
        body: {
          ...(lease.leaseId ? { leaseId: lease.leaseId } : { unitAccountId: lease.unitAccountId }),
          version: this.data.version,
        },
      });
      this.feedback.saved();
      this.dialogRef.close(saved);
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.dialogRef.close('reload'));
    } finally {
      this.saving.set(false);
    }
  }
}

function choice(lease: LeaseSummaryResponse): LeaseChoice {
  const tenants = lease.tenantNames.join('; ');
  return {
    leaseId: lease.id,
    label: `${tenants} · ${lease.propertyName} ${lease.unitNames.join(', ')}${lease.reference ? ` (${lease.reference})` : ''}`,
  };
}
