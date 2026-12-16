import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  resource,
  signal,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatAutocompleteModule } from '@angular/material/autocomplete';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import {
  MAT_DIALOG_DATA,
  MatDialog,
  MatDialogModule,
  MatDialogRef,
} from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';

import {
  Api,
  OwnershipResponse,
  SaleCheckResponse,
  SaleRequest,
  SaleResponse,
  checkSale,
  listPropertyOwnerships,
  recordSale,
} from '../../api';
import { ContactOption, contactSuggestions } from '../../core/contacts/contact-search';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';
import { problemOf } from '../../core/forms/problem';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { formatDate, formatMoney } from '../../core/format';
import {
  ContactFormData,
  ContactFormDialog,
  ContactFormResult,
} from '../contacts/contact-form-dialog';
import { Share, buyerShares, equal, format, sum, within } from './sales';
import { Jurisdiction, germanLaw } from '../../core/jurisdiction/jurisdiction';
import { Notice } from '../../core/layout/notice';
import { EmptyState } from '../../core/layout/empty-state';

export interface SaleWizardData {
  readonly propertyId: number;
  /** Preselects the current ownerships of the unit (from the unit page). */
  readonly unitId?: number;
  /** Of the property: the pre-emption right (§ 577 BGB) is German law (requirement 064). */
  readonly jurisdiction?: Jurisdiction;
}

interface ItemDraft {
  readonly ownership: OwnershipResponse;
  readonly selected: boolean;
  readonly soldNumerator: number;
  readonly soldDenominator: number;
}

interface BuyerDraft {
  readonly contact: ContactOption;
  readonly numerator: number;
  readonly denominator: number;
}

/**
 * The sale wizard (requirement 063): what is sold, the buyers with their parts, the dates, and the check of what
 * changes. Recording changes the ownerships and starts the process "Change of owner".
 */
@Component({
  selector: 'ot-sale-wizard',
  imports: [
    EmptyState,
    Notice,
    MatTooltipModule,
    DATE_PICKER,
    FormsModule,
    MatAutocompleteModule,
    MatButtonModule,
    MatCheckboxModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: '../leases/lease-dialogs.scss',
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      <h2 mat-dialog-title>{{ t('sales.wizard.title') }}</h2>
      <mat-dialog-content>
        <ol class="steps" data-testid="sale-steps">
          @for (label of stepLabels; track label; let i = $index) {
            <li [class.current]="step() === i" [class.done]="step() > i">
              <span class="number">{{ i + 1 }}</span>{{ t(label) }}
            </li>
          }
        </ol>
        @if (step() === 0) {
          <p class="hint">{{ t('sales.wizard.whatHint') }}</p>
          @for (item of items(); track item.ownership.id; let i = $index) {
            <div class="row" [attr.data-testid]="'sale-item-' + item.ownership.id">
              <mat-checkbox
                [checked]="item.selected"
                (change)="patchItem(i, { selected: $event.checked })"
                [attr.data-testid]="'sale-item-select-' + item.ownership.id"
              >
                {{ item.ownership.unitName ?? t('sales.wholeProperty') }} ·
                {{ item.ownership.ownerName }} ({{ item.ownership.shareNumerator }}/{{
                  item.ownership.shareDenominator
                }})
              </mat-checkbox>
              @if (item.selected) {
                <mat-form-field class="share">
                  <mat-label>{{ t('sales.wizard.soldShare') }}</mat-label>
                  <input
                    matInput
                    type="number"
                    min="1"
                    [ngModel]="item.soldNumerator"
                    (ngModelChange)="patchItem(i, { soldNumerator: +$event })"
                  />
                </mat-form-field>
                <span>/</span>
                <mat-form-field class="share">
                  <mat-label>{{ t('sales.wizard.of') }}</mat-label>
                  <input
                    matInput
                    type="number"
                    min="1"
                    [ngModel]="item.soldDenominator"
                    (ngModelChange)="patchItem(i, { soldDenominator: +$event })"
                  />
                </mat-form-field>
              }
            </div>
          } @empty {
            <ot-empty-state [text]="t('sales.wizard.noOwnerships')" />
          }
          @if (items().some(itemTooLarge)) {
            <ot-notice tone="error" role="alert">{{ t('sales.wizard.soldTooLarge') }}</ot-notice>
          }
          <div class="actions">
            <button
              matButton="filled"
              type="button"
              [disabled]="!itemsValid()"
              data-testid="sale-next-1"
              (click)="go(1)"
            >
              {{ t('sales.wizard.next') }}
            </button>
          </div>
        }

        @if (step() === 1) {
          <p class="hint">{{ t('sales.wizard.buyersHint') }}</p>
          @for (buyer of buyers(); track buyer.contact.id; let i = $index) {
            <div class="row" [attr.data-testid]="'sale-buyer-' + buyer.contact.id">
              <span class="name">{{ buyer.contact.displayName }}</span>
              <mat-form-field class="share">
                <mat-label>{{ t('sales.wizard.part') }}</mat-label>
                <input
                  matInput
                  type="number"
                  min="1"
                  [ngModel]="buyer.numerator"
                  (ngModelChange)="patchBuyer(i, { numerator: +$event })"
                />
              </mat-form-field>
              <span>/</span>
              <mat-form-field class="share">
                <mat-label>{{ t('sales.wizard.of') }}</mat-label>
                <input
                  matInput
                  type="number"
                  min="1"
                  [ngModel]="buyer.denominator"
                  (ngModelChange)="patchBuyer(i, { denominator: +$event })"
                />
              </mat-form-field>
              <button
                matIconButton
                type="button"
                [attr.aria-label]="t('common.delete')"
                [matTooltip]="t('common.delete')"
                (click)="removeBuyer(i)"
              >
                <mat-icon>delete</mat-icon>
              </button>
            </div>
          }
          <div class="row">
            <mat-form-field class="grow">
              <mat-label>{{ t('sales.wizard.addBuyer') }}</mat-label>
              <input
                matInput
                [ngModel]="buyerSearch()"
                (ngModelChange)="buyerSearch.set($event)"
                [matAutocomplete]="buyerOptions"
                data-testid="sale-buyer-search"
              />
              <mat-autocomplete
                #buyerOptions="matAutocomplete"
                (optionSelected)="addBuyer($event.option.value)"
              >
                @for (c of suggestions(); track c.id) {
                  <mat-option [value]="c" [attr.data-testid]="'sale-buyer-option-' + c.id">
                    {{ c.displayName }}
                  </mat-option>
                }
              </mat-autocomplete>
            </mat-form-field>
            <button matButton type="button" data-testid="sale-buyer-new" (click)="newBuyer()">
              <mat-icon>person_add</mat-icon>{{ t('sales.wizard.newContact') }}
            </button>
          </div>
          @if (buyers().length && !partsComplete()) {
            <ot-notice tone="error" role="alert" data-testid="sale-buyers-error">
              {{ t('sales.wizard.partsIncomplete', { total: partsTotal() }) }}
            </ot-notice>
          }
          <div class="actions">
            <button matButton (click)="go(0)" type="button">
              {{ t('sales.wizard.back') }}
            </button>
            <button
              matButton="filled"
              type="button"
              [disabled]="!buyersValid()"
              data-testid="sale-next-2"
              (click)="go(2)"
            >
              {{ t('sales.wizard.next') }}
            </button>
          </div>
        }

        @if (step() === 2) {
          <div class="row">
            <mat-form-field>
              <mat-label>{{ t('sales.fields.contractDate') }}</mat-label>
              <input
                matInput
                [matDatepicker]="pickerContract"
                [ngModel]="contractDate()"
                (ngModelChange)="contractDate.set($event || null)"
                data-testid="sale-contract-date"
              />
              <mat-datepicker-toggle matIconSuffix [for]="pickerContract" />
              <mat-datepicker #pickerContract />
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('sales.fields.transferDate') }}</mat-label>
              <input
                matInput
                required
                [matDatepicker]="pickerTransfer"
                [ngModel]="transferDate()"
                (ngModelChange)="transferDate.set($event || null)"
                data-testid="sale-transfer-date"
              />
              <mat-datepicker-toggle matIconSuffix [for]="pickerTransfer" />
              <mat-datepicker #pickerTransfer />
              <mat-hint>{{ t('sales.wizard.transferHint') }}</mat-hint>
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('sales.fields.landRegisterDate') }}</mat-label>
              <input
                matInput
                [matDatepicker]="pickerLand"
                [ngModel]="landRegisterDate()"
                (ngModelChange)="landRegisterDate.set($event || null)"
                data-testid="sale-land-register-date"
              />
              <mat-datepicker-toggle matIconSuffix [for]="pickerLand" />
              <mat-datepicker #pickerLand />
            </mat-form-field>
          </div>
          @if (germanLaw(data.jurisdiction)) {
            <mat-checkbox
              [checked]="firstSale()"
              (change)="firstSale.set($event.checked)"
              data-testid="sale-first-sale"
            >
              {{ t('sales.fields.firstSaleAfterDivision') }}
            </mat-checkbox>
            <p class="hint">{{ t('sales.wizard.firstSaleHint') }}</p>
          }
          <mat-form-field class="full">
            <mat-label>{{ t('sales.fields.description') }}</mat-label>
            <textarea
              matInput
              rows="2"
              [ngModel]="description()"
              (ngModelChange)="description.set($event)"
            ></textarea>
          </mat-form-field>
          <div class="actions">
            <button matButton (click)="go(1)" type="button">
              {{ t('sales.wizard.back') }}
            </button>
            <button
              matButton="filled"
              type="button"
              [disabled]="!transferDate()"
              disabledInteractive
              [matTooltip]="!transferDate() ? t('sales.wizard.transferDateFirst') : ''"
              data-testid="sale-next-3"
              (click)="go(3)"
            >
              {{ t('sales.wizard.check') }}
            </button>
          </div>
        }

        @if (step() === 3) {
          @if (checking()) {
            <p class="hint">{{ t('sales.wizard.checking') }}</p>
          } @else if (check(); as c) {
            <div data-testid="sale-check">
              <h3>{{ t('sales.wizard.changes') }}</h3>
              <ul class="list">
                @for (ch of c.changes; track $index) {
                  <li [attr.data-testid]="'sale-change-' + ch.kind">
                    {{ t('sales.changes.' + ch.kind, changeParams(ch, lang)) }}
                  </li>
                }
              </ul>
              @if (c.accounts.length) {
                <h3>{{ t('sales.wizard.accounts') }}</h3>
                <ul class="list">
                  @for (a of c.accounts; track a.unitId) {
                    <li>
                      {{
                        t('sales.wizard.accountSplit', {
                          unit: a.unitName,
                          reference: a.reference,
                          amount: formatMoney(a.openAtTransfer, lang),
                        })
                      }}
                    </li>
                  }
                </ul>
              }
              @if (c.leases.length) {
                <h3>{{ t('sales.wizard.leases') }}</h3>
                <ul class="list">
                  @for (l of c.leases; track l.leaseId) {
                    <li>
                      {{ l.reference }} · {{ l.tenants.join(', ') }} · {{ l.units.join(', ') }}
                      @if (l.depositAmount) {
                        · {{ t('sales.deposit', { amount: formatMoney(l.depositAmount, lang) }) }}
                      }
                    </li>
                  }
                </ul>
              }
              @for (w of c.warnings; track $index) {
                <ot-notice tone="warning" [attr.data-testid]="'sale-warning-' + w.code">
                  <mat-icon>warning</mat-icon
                  >{{ t('sales.warnings.' + w.code, warningParams(w.params, lang)) }}
                </ot-notice>
              }
              @if (c.skippedSteps.length) {
                <h3>{{ t('sales.wizard.skipped') }}</h3>
                <ul class="list">
                  @for (s of c.skippedSteps; track s) {
                    <li>{{ s }}</li>
                  }
                </ul>
              }
            </div>
          } @else if (checkError()) {
            <ot-notice tone="error" role="alert" data-testid="sale-check-error">
              {{ t('sales.errors.' + checkError()) }}
            </ot-notice>
          }
          <div class="actions">
            <button matButton (click)="go(2)" type="button">
              {{ t('sales.wizard.back') }}
            </button>
            <button
              matButton="filled"
              type="button"
              [disabled]="busy() || !check()"
              data-testid="sale-record"
              (click)="record()"
            >
              {{ t('sales.wizard.record') }}
            </button>
          </div>
        }
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .steps {
      display: flex;
      flex-wrap: wrap;
      gap: var(--ot-space-2) var(--ot-space-5);
      list-style: none;
      margin: 0 0 var(--ot-space-4);
      padding: 0;
      color: var(--mat-sys-on-surface-variant);
    }
    .steps .current {
      color: var(--mat-sys-on-surface);
      font-weight: 500;
    }
    .number {
      display: inline-flex;
      align-items: center;
      justify-content: center;
      width: 1.5rem;
      height: 1.5rem;
      margin-right: var(--ot-space-2);
      border-radius: 50%;
      background: var(--mat-sys-surface-container-highest);
    }
    .current .number,
    .done .number {
      background: var(--mat-sys-primary);
      color: var(--mat-sys-on-primary);
    }
    .row {
      display: flex;
      align-items: baseline;
      gap: var(--ot-space-2);
      flex-wrap: wrap;
    }
    .share {
      width: 6rem;
    }
    .grow {
      flex: 1;
      min-width: 14rem;
    }
    .name {
      min-width: 12rem;
    }
    .full {
      width: 100%;
    }
    .actions {
      display: flex;
      gap: var(--ot-space-2);
      justify-content: flex-end;
      margin-top: var(--ot-space-4);
    }
    .list {
      margin: 0 0 var(--ot-space-3);
      padding-left: 1.25rem;
    }
  `,
})
export class SaleWizard {
  protected readonly germanLaw = germanLaw;
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly feedback = inject(SaveFeedback);
  private readonly dialogRef = inject<MatDialogRef<SaleWizard, SaleResponse>>(MatDialogRef);
  protected readonly data = inject<SaleWizardData>(MAT_DIALOG_DATA);

  protected readonly step = signal(0);
  protected readonly stepLabels = [
    'sales.wizard.what',
    'sales.wizard.buyers',
    'sales.wizard.dates',
    'sales.wizard.checkStep',
  ];
  protected readonly items = signal<readonly ItemDraft[]>([]);
  protected readonly buyers = signal<readonly BuyerDraft[]>([]);
  protected readonly buyerSearch = signal<ContactOption | string | null>('');
  protected readonly suggestions = contactSuggestions(this.buyerSearch);
  protected readonly contractDate = signal<string | null>(null);
  protected readonly transferDate = signal<string | null>(null);
  protected readonly landRegisterDate = signal<string | null>(null);
  protected readonly firstSale = signal(false);
  protected readonly description = signal('');
  protected readonly check = signal<SaleCheckResponse | null>(null);
  protected readonly checkError = signal<string | null>(null);
  protected readonly checking = signal(false);
  protected readonly busy = signal(false);
  protected readonly formatMoney = formatMoney;

  private readonly ownerships = resource({
    params: () => ({ propertyId: this.data.propertyId }),
    loader: async ({ params }) => {
      const result = await this.api.invoke(listPropertyOwnerships, params);
      this.items.set(
        result.ownerships
          .filter((o) => o.status !== 'FORMER')
          .map((o) => ({
            ownership: o,
            selected: this.data.unitId !== undefined && o.unitId === this.data.unitId,
            soldNumerator: o.shareNumerator,
            soldDenominator: o.shareDenominator,
          })),
      );
      return result;
    },
  });

  protected readonly itemTooLarge = (item: ItemDraft): boolean =>
    item.selected && !within(sold(item), share(item.ownership));
  protected readonly itemsValid = computed(
    () => this.items().some((i) => i.selected) && !this.items().some(this.itemTooLarge),
  );
  protected readonly partsTotal = computed(() =>
    format(sum(this.buyers().map((b) => ({ numerator: b.numerator, denominator: b.denominator })))),
  );
  protected readonly partsComplete = computed(() =>
    equal(sum(this.buyers().map((b) => ({ numerator: b.numerator, denominator: b.denominator }))), {
      numerator: 1,
      denominator: 1,
    }),
  );
  protected readonly buyersValid = computed(
    () =>
      this.buyers().length > 0 &&
      this.buyers().every((b) => b.numerator > 0 && b.denominator > 0) &&
      this.partsComplete(),
  );

  protected patchItem(index: number, patch: Partial<ItemDraft>): void {
    this.items.update((items) =>
      items.map((item, i) => (i === index ? { ...item, ...patch } : item)),
    );
  }

  protected patchBuyer(index: number, patch: Partial<BuyerDraft>): void {
    this.buyers.update((buyers) => buyers.map((b, i) => (i === index ? { ...b, ...patch } : b)));
  }

  protected addBuyer(contact: ContactOption): void {
    if (!this.buyers().some((b) => b.contact.id === contact.id)) {
      // A first buyer takes everything; further ones split equally until the user changes the parts.
      const count = this.buyers().length + 1;
      this.buyers.update((buyers) => [
        ...buyers.map((b) => ({ ...b, numerator: 1, denominator: count })),
        { contact, numerator: 1, denominator: count },
      ]);
    }
    this.buyerSearch.set('');
  }

  protected removeBuyer(index: number): void {
    this.buyers.update((buyers) => buyers.filter((_, i) => i !== index));
  }

  protected async newBuyer(): Promise<void> {
    const result = await firstValueFrom(
      this.dialog
        .open<ContactFormDialog, ContactFormData, ContactFormResult>(ContactFormDialog, {
          data: {},
        })
        .afterClosed(),
    );
    if (result && result !== 'reload') {
      this.addBuyer({ id: result.id, displayName: result.displayName });
    }
  }

  /** Opens a step; the last one checks the sale. */
  protected go(index: number): void {
    this.step.set(index);
    if (index === 3) {
      void this.runCheck();
    }
  }

  private request(): SaleRequest {
    const parts: Share[] = this.buyers().map((b) => ({
      numerator: b.numerator,
      denominator: b.denominator,
    }));
    return {
      transferDate: this.transferDate()!,
      ...(this.contractDate() ? { contractDate: this.contractDate()! } : {}),
      ...(this.landRegisterDate() ? { landRegisterDate: this.landRegisterDate()! } : {}),
      firstSaleAfterDivision: this.firstSale(),
      ...(this.description().trim() ? { description: this.description().trim() } : {}),
      items: this.items()
        .filter((i) => i.selected)
        .map((i) => {
          const shares = buyerShares(sold(i), parts);
          return {
            sellerOwnershipId: i.ownership.id,
            soldShareNumerator: i.soldNumerator,
            soldShareDenominator: i.soldDenominator,
            buyers: this.buyers().map((b, index) => ({
              contactId: b.contact.id,
              shareNumerator: shares[index].numerator,
              shareDenominator: shares[index].denominator,
            })),
          };
        }),
    };
  }

  private async runCheck(): Promise<void> {
    this.checking.set(true);
    this.check.set(null);
    this.checkError.set(null);
    try {
      this.check.set(
        await this.api.invoke(checkSale, {
          propertyId: this.data.propertyId,
          body: this.request(),
        }),
      );
    } catch (error) {
      this.checkError.set(problemKey(error));
    } finally {
      this.checking.set(false);
    }
  }

  protected async record(): Promise<void> {
    this.busy.set(true);
    try {
      const sale = await this.api.invoke(recordSale, {
        propertyId: this.data.propertyId,
        body: this.request(),
      });
      this.feedback.saved();
      this.dialogRef.close(sale);
    } catch (error) {
      this.feedback.failed(error, undefined, () => void this.runCheck());
    } finally {
      this.busy.set(false);
    }
  }

  protected changeParams(
    change: SaleCheckResponse['changes'][number],
    language: string,
  ): Record<string, string> {
    return {
      name: change.contactName,
      unit: change.unitName ? ` (${change.unitName})` : '',
      share: change.share,
      from: formatDate(change.validFrom ?? null, language),
      to: formatDate(change.validTo ?? null, language),
    };
  }

  protected warningParams(
    params: Record<string, string>,
    language: string,
  ): Record<string, string> {
    return {
      ...params,
      ...(params['from'] ? { from: formatDate(params['from'], language) } : {}),
      ...(params['to'] ? { to: formatDate(params['to'], language) } : {}),
      ...(params['amount'] ? { amount: formatMoney(Number(params['amount']), language) } : {}),
    };
  }
}

function share(o: OwnershipResponse): Share {
  return { numerator: o.shareNumerator, denominator: o.shareDenominator };
}

function sold(item: ItemDraft): Share {
  return { numerator: item.soldNumerator, denominator: item.soldDenominator };
}

/** The translation key of a failed check: the field rule (e.g. SharesEqualSold) or the problem code. */
const KNOWN_ERRORS = new Set([
  'OwnedAtTransfer',
  'AtMostSellerShare',
  'SharesEqualSold',
  'NoOverlap',
  'NotAfterTransfer',
  'LATER_SALE_EXISTS',
]);

function problemKey(error: unknown): string {
  const problem = problemOf(error);
  const code = problem?.errors?.[0]?.code ?? problem?.code ?? 'OTHER';
  return KNOWN_ERRORS.has(code) ? code : 'OTHER';
}
