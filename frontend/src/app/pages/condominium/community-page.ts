import { ChangeDetectionStrategy, Component, inject, input, resource, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { MatTableModule } from '@angular/material/table';
import { MatTabsModule } from '@angular/material/tabs';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective } from '@jsverse/transloco';
import { PageHeader } from '../../core/layout/page-header';

import {
  Api,
  CommunityBankAccountResponse,
  SpecialLevyRequest,
  addCommunityBankAccount,
  changeUnitOwner,
  createCommunityStatement,
  chargeSpecialLevy,
  createBudget,
  createReserve,
  getCommunity,
  listBudgets,
  listCommunityBankAccounts,
  listCommunityStatements,
  listCommunityUnits,
  listManagedBankAccounts,
  listReserves,
  listSpecialLevies,
  listUnitAccounts,
  removeCommunityBankAccount,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { formatDate, formatMoney, formatPeriod } from '../../core/format';
import { BoardTab } from './board-tab';
import { MeetingsTab } from './meetings-tab';
import { ResolutionsTab } from './resolutions-tab';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { HelpLink } from '../../help/help-link';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';

export const BUDGET_KEYS = ['CO_OWNERSHIP_SHARE', 'UNITS', 'AREA'] as const;

/**
 * A WEG community (requirement 029): budgets, unit accounts with owner changes, reserves and special levies.
 */
@Component({
  selector: 'ot-community-page',
  imports: [
    PageHeader,
    MatTooltipModule,
    DATE_PICKER,
    HelpLink,
    ReactiveFormsModule,
    RouterLink,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatProgressBarModule,
    MatSelectModule,
    MatTableModule,
    MatTabsModule,
    TranslocoDirective,
    BoardTab,
    MeetingsTab,
    ResolutionsTab,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: '../properties/property-detail-page.scss',
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      @if (community.isLoading()) {
        <mat-progress-bar mode="indeterminate" />
      }
      @if (community.hasValue()) {
        @let c = community.value();
        <!-- Requirement 133: the common page header. -->
        <ot-page-header [crumbs]="[{ label: c.propertyName, link: ['/properties', c.propertyId] }]">
          <div class="ot-title">
            <h1 data-testid="community-title">{{ c.name }}</h1>
            <ot-help-link chapter="weg-community" anchor="setup" />
          </div>
        </ot-page-header>
        <mat-tab-group>
          <mat-tab>
            <ng-template mat-tab-label
              ><mat-icon class="ot-tab-icon">request_quote</mat-icon
              >{{ t('condominium.budgets') }}</ng-template
            >
            @if (canEdit()) {
              <form
                class="inline"
                [formGroup]="budgetForm"
                (submit)="$event.preventDefault(); addBudget()"
              >
                <mat-form-field>
                  <mat-label>{{ t('condominium.year') }}</mat-label>
                  <input matInput type="number" formControlName="year" data-testid="budget-year" />
                </mat-form-field>
                <button matButton="tonal" type="submit" data-testid="budget-add">
                  {{ t('condominium.addBudget') }}
                </button>
              </form>
            }
            <table
              mat-table
              class="table"
              [dataSource]="budgets.value() ?? []"
              data-testid="budgets"
            >
              <ng-container matColumnDef="year">
                <th mat-header-cell *matHeaderCellDef>{{ t('condominium.year') }}</th>
                <td mat-cell *matCellDef="let b">
                  <a [routerLink]="['/budgets', b.id]" [attr.data-testid]="'budget-' + b.year">{{
                    b.year
                  }}</a>
                </td>
              </ng-container>
              <ng-container matColumnDef="status">
                <th mat-header-cell *matHeaderCellDef>{{ t('condominium.status') }}</th>
                <td mat-cell *matCellDef="let b">
                  {{ t('condominium.budgetStatuses.' + b.status) }}
                  @if (b.activeFrom) {
                    · {{ t('condominium.activeFrom', { date: formatDate(b.activeFrom, lang) }) }}
                  }
                </td>
              </ng-container>
              <tr mat-header-row *matHeaderRowDef="['year', 'status']"></tr>
              <tr mat-row *matRowDef="let b; columns: ['year', 'status']"></tr>
            </table>
          </mat-tab>

          <mat-tab>
            <ng-template mat-tab-label
              ><mat-icon class="ot-tab-icon">summarize</mat-icon
              >{{ t('condominium.statements.title') }}</ng-template
            >
            @if (canEdit()) {
              <form
                class="inline"
                [formGroup]="statementForm"
                (submit)="$event.preventDefault(); addStatement()"
              >
                <mat-form-field>
                  <mat-label>{{ t('condominium.year') }}</mat-label>
                  <input
                    matInput
                    type="number"
                    formControlName="year"
                    data-testid="statement-year"
                  />
                </mat-form-field>
                <button
                  matButton="tonal"
                  type="submit"
                  data-testid="statement-add"
                  [disabled]="busy()"
                >
                  {{ t('condominium.statements.prepare') }}
                </button>
              </form>
            }
            <table
              mat-table
              class="table"
              [dataSource]="statements.value() ?? []"
              data-testid="statements"
            >
              <ng-container matColumnDef="year">
                <th mat-header-cell *matHeaderCellDef>{{ t('condominium.year') }}</th>
                <td mat-cell *matCellDef="let s">
                  <a
                    [routerLink]="['/community-statements', s.id]"
                    [attr.data-testid]="'statement-' + s.year"
                  >
                    {{ s.year }}
                  </a>
                  @if (s.correction) {
                    ({{ t('condominium.statements.correction') }})
                  }
                </td>
              </ng-container>
              <ng-container matColumnDef="status">
                <th mat-header-cell *matHeaderCellDef>{{ t('condominium.status') }}</th>
                <td mat-cell *matCellDef="let s">
                  {{ t('condominium.statements.statuses.' + s.status) }}
                </td>
              </ng-container>
              <ng-container matColumnDef="total">
                <th mat-header-cell *matHeaderCellDef class="number">
                  {{ t('condominium.statements.allocated') }}
                </th>
                <td mat-cell *matCellDef="let s" class="number">
                  {{ formatMoney(s.allocatedTotal, lang) }}
                </td>
              </ng-container>
              <ng-container matColumnDef="settlement">
                <th mat-header-cell *matHeaderCellDef class="number">
                  {{ t('condominium.statements.settlement') }}
                </th>
                <td mat-cell *matCellDef="let s" class="number">
                  {{ formatMoney(s.settlement, lang) }}
                </td>
              </ng-container>
              <tr mat-header-row *matHeaderRowDef="statementColumns"></tr>
              <tr mat-row otRowLink *matRowDef="let s; columns: statementColumns"></tr>
            </table>
          </mat-tab>

          <mat-tab>
            <ng-template mat-tab-label
              ><mat-icon class="ot-tab-icon">event</mat-icon>{{ t('meetings.title') }}</ng-template
            >
            <ng-template matTabContent>
              <ot-meetings-tab [communityId]="c.id" [canEdit]="canEdit()" />
            </ng-template>
          </mat-tab>

          <mat-tab>
            <ng-template mat-tab-label
              ><mat-icon class="ot-tab-icon">gavel</mat-icon
              >{{ t('resolutions.title') }}</ng-template
            >
            <ng-template matTabContent>
              <ot-resolutions-tab [communityId]="c.id" [canEdit]="canEdit()" />
            </ng-template>
          </mat-tab>

          <mat-tab>
            <ng-template mat-tab-label
              ><mat-icon class="ot-tab-icon">view_kanban</mat-icon
              >{{ t('board.title') }}</ng-template
            >
            <ng-template matTabContent>
              <ot-board-tab [communityId]="c.id" [canEdit]="canEdit()" />
            </ng-template>
          </mat-tab>

          <mat-tab>
            <ng-template mat-tab-label
              ><mat-icon class="ot-tab-icon">account_balance_wallet</mat-icon
              >{{ t('condominium.accounts') }}</ng-template
            >
            <table
              mat-table
              class="table"
              [dataSource]="accounts.value() ?? []"
              data-testid="unit-accounts"
            >
              <ng-container matColumnDef="reference">
                <th mat-header-cell *matHeaderCellDef>{{ t('condominium.reference') }}</th>
                <td mat-cell *matCellDef="let a">
                  <a [routerLink]="['/unit-accounts', a.id]">{{ a.reference }}</a>
                </td>
              </ng-container>
              <ng-container matColumnDef="unit">
                <th mat-header-cell *matHeaderCellDef>{{ t('condominium.unit') }}</th>
                <td mat-cell *matCellDef="let a">{{ a.unitName }}</td>
              </ng-container>
              <ng-container matColumnDef="owners">
                <th mat-header-cell *matHeaderCellDef>{{ t('condominium.owners') }}</th>
                <td mat-cell *matCellDef="let a">{{ a.owners.join('; ') }}</td>
              </ng-container>
              <ng-container matColumnDef="period">
                <th mat-header-cell *matHeaderCellDef>{{ t('condominium.period') }}</th>
                <td mat-cell *matCellDef="let a">
                  {{ formatPeriod(a.validFrom, a.validTo, lang) }}
                </td>
              </ng-container>
              <tr mat-header-row *matHeaderRowDef="accountColumns"></tr>
              <tr mat-row otRowLink *matRowDef="let a; columns: accountColumns"></tr>
            </table>
            @if (canEdit()) {
              <h3>{{ t('condominium.ownerChange') }}</h3>
              <p class="hint">{{ t('condominium.ownerChangeHint') }}</p>
              <form
                class="inline"
                [formGroup]="ownerForm"
                (submit)="$event.preventDefault(); changeOwner()"
              >
                <mat-form-field>
                  <mat-label>{{ t('condominium.unit') }}</mat-label>
                  <mat-select formControlName="unitId">
                    @for (u of units.value() ?? []; track u.unitId) {
                      <mat-option [value]="u.unitId">{{ u.name }}</mat-option>
                    }
                  </mat-select>
                </mat-form-field>
                <mat-form-field>
                  <mat-label>{{ t('condominium.transferDate') }}</mat-label>
                  <input
                    [matDatepicker]="pickerTransferdate"
                    matInput
                    formControlName="transferDate"
                  />
                  <mat-datepicker-toggle matIconSuffix [for]="pickerTransferdate" />
                  <mat-datepicker #pickerTransferdate />
                </mat-form-field>
                <button matButton="tonal" type="submit" [disabled]="busy()">
                  {{ t('condominium.splitAccount') }}
                </button>
              </form>
            }
          </mat-tab>

          <mat-tab>
            <ng-template mat-tab-label
              ><mat-icon class="ot-tab-icon">savings</mat-icon
              >{{ t('condominium.reserves') }}</ng-template
            >
            <table
              mat-table
              class="table"
              [dataSource]="reserves.value() ?? []"
              data-testid="reserves"
            >
              <ng-container matColumnDef="name">
                <th mat-header-cell *matHeaderCellDef>{{ t('condominium.reserve') }}</th>
                <td mat-cell *matCellDef="let r">{{ r.name }}</td>
              </ng-container>
              <ng-container matColumnDef="opening">
                <th mat-header-cell *matHeaderCellDef class="number">
                  {{ t('condominium.openingBalance') }}
                </th>
                <td mat-cell *matCellDef="let r" class="number">
                  {{ formatMoney(r.openingBalance, lang) }} ({{ formatDate(r.openingDate, lang) }})
                </td>
              </ng-container>
              <tr mat-header-row *matHeaderRowDef="['name', 'opening']"></tr>
              <tr mat-row *matRowDef="let r; columns: ['name', 'opening']"></tr>
            </table>
            @if (canEdit()) {
              <form
                class="inline"
                [formGroup]="reserveForm"
                (submit)="$event.preventDefault(); addReserve()"
              >
                <mat-form-field>
                  <mat-label>{{ t('condominium.reserve') }}</mat-label>
                  <input matInput formControlName="name" data-testid="reserve-name" />
                </mat-form-field>
                <mat-form-field>
                  <mat-label>{{ t('condominium.openingBalance') }}</mat-label>
                  <input matInput type="number" step="0.01" formControlName="openingBalance" />
                </mat-form-field>
                <mat-form-field>
                  <mat-label>{{ t('condominium.openingDate') }}</mat-label>
                  <input
                    [matDatepicker]="pickerOpeningdate"
                    matInput
                    formControlName="openingDate"
                  />
                  <mat-datepicker-toggle matIconSuffix [for]="pickerOpeningdate" />
                  <mat-datepicker #pickerOpeningdate />
                </mat-form-field>
                <button matButton="tonal" type="submit" data-testid="reserve-add">
                  {{ t('condominium.addReserve') }}
                </button>
              </form>
            }
          </mat-tab>

          <mat-tab>
            <ng-template mat-tab-label
              ><mat-icon class="ot-tab-icon">account_balance</mat-icon
              >{{ t('condominium.bank.title') }}</ng-template
            >
            <p class="hint">{{ t('condominium.bank.hint') }}</p>
            <table
              mat-table
              class="table"
              [dataSource]="bankAccounts.value() ?? []"
              data-testid="community-bank-accounts"
            >
              <ng-container matColumnDef="name">
                <th mat-header-cell *matHeaderCellDef>{{ t('condominium.bank.account') }}</th>
                <td mat-cell *matCellDef="let b">{{ b.name }} · {{ b.iban }}</td>
              </ng-container>
              <ng-container matColumnDef="opening">
                <th mat-header-cell *matHeaderCellDef class="number">
                  {{ t('condominium.openingBalance') }}
                </th>
                <td mat-cell *matCellDef="let b" class="number">
                  {{ formatMoney(b.openingBalance, lang) }} ({{ formatDate(b.openingDate, lang) }})
                </td>
              </ng-container>
              <ng-container matColumnDef="actions">
                <th mat-header-cell *matHeaderCellDef></th>
                <td mat-cell *matCellDef="let b">
                  @if (canEdit()) {
                    <button
                      matIconButton
                      type="button"
                      (click)="removeBankAccount(b)"
                      [attr.aria-label]="t('common.delete')"
                      [matTooltip]="t('common.delete')"
                    >
                      <mat-icon>delete</mat-icon>
                    </button>
                  }
                </td>
              </ng-container>
              <tr mat-header-row *matHeaderRowDef="['name', 'opening', 'actions']"></tr>
              <tr mat-row *matRowDef="let b; columns: ['name', 'opening', 'actions']"></tr>
            </table>
            @if (canEdit()) {
              <form
                class="inline"
                [formGroup]="bankForm"
                (submit)="$event.preventDefault(); addBankAccount()"
              >
                <mat-form-field>
                  <mat-label>{{ t('condominium.bank.account') }}</mat-label>
                  <mat-select formControlName="bankAccountId" data-testid="bank-account-select">
                    @for (a of managedAccounts.value() ?? []; track a.id) {
                      <mat-option [value]="a.id">{{ a.name }} · {{ a.iban }}</mat-option>
                    }
                  </mat-select>
                </mat-form-field>
                <mat-form-field>
                  <mat-label>{{ t('condominium.openingBalance') }}</mat-label>
                  <input matInput type="number" step="0.01" formControlName="openingBalance" />
                </mat-form-field>
                <mat-form-field>
                  <mat-label>{{ t('condominium.openingDate') }}</mat-label>
                  <input
                    [matDatepicker]="pickerOpeningdate2"
                    matInput
                    formControlName="openingDate"
                  />
                  <mat-datepicker-toggle matIconSuffix [for]="pickerOpeningdate2" />
                  <mat-datepicker #pickerOpeningdate2 />
                </mat-form-field>
                <button matButton="tonal" type="submit" [disabled]="busy()">
                  {{ t('condominium.bank.add') }}
                </button>
              </form>
            }
          </mat-tab>

          <mat-tab>
            <ng-template mat-tab-label
              ><mat-icon class="ot-tab-icon">add_card</mat-icon
              >{{ t('condominium.specialLevies') }}</ng-template
            >
            <table
              mat-table
              class="table"
              [dataSource]="levies.value() ?? []"
              data-testid="special-levies"
            >
              <ng-container matColumnDef="purpose">
                <th mat-header-cell *matHeaderCellDef>{{ t('condominium.purpose') }}</th>
                <td mat-cell *matCellDef="let l">{{ l.purpose }}</td>
              </ng-container>
              <ng-container matColumnDef="amount">
                <th mat-header-cell *matHeaderCellDef class="number">
                  {{ t('condominium.amount') }}
                </th>
                <td mat-cell *matCellDef="let l" class="number">
                  {{ formatMoney(l.amount, lang) }}
                </td>
              </ng-container>
              <ng-container matColumnDef="due">
                <th mat-header-cell *matHeaderCellDef>{{ t('condominium.dueDate') }}</th>
                <td mat-cell *matCellDef="let l">{{ formatDate(l.dueDate, lang) }}</td>
              </ng-container>
              <tr mat-header-row *matHeaderRowDef="['purpose', 'amount', 'due']"></tr>
              <tr mat-row *matRowDef="let l; columns: ['purpose', 'amount', 'due']"></tr>
            </table>
            @if (currentUser.canApproveAccounting() && !c.propertyArchived) {
              <form
                class="inline"
                [formGroup]="levyForm"
                (submit)="$event.preventDefault(); addLevy()"
              >
                <mat-form-field>
                  <mat-label>{{ t('condominium.purpose') }}</mat-label>
                  <input matInput formControlName="purpose" data-testid="levy-purpose" />
                </mat-form-field>
                <mat-form-field>
                  <mat-label>{{ t('condominium.amount') }}</mat-label>
                  <input
                    matInput
                    type="number"
                    step="0.01"
                    formControlName="amount"
                    data-testid="levy-amount"
                  />
                </mat-form-field>
                <mat-form-field>
                  <mat-label>{{ t('condominium.key') }}</mat-label>
                  <mat-select formControlName="allocationKey">
                    @for (k of keys; track k) {
                      <mat-option [value]="k">{{ t('condominium.keys.' + k) }}</mat-option>
                    }
                  </mat-select>
                </mat-form-field>
                <mat-form-field>
                  <mat-label>{{ t('condominium.dueDate') }}</mat-label>
                  <input
                    [matDatepicker]="pickerDuedate"
                    matInput
                    formControlName="dueDate"
                    data-testid="levy-due"
                  />
                  <mat-datepicker-toggle matIconSuffix [for]="pickerDuedate" />
                  <mat-datepicker #pickerDuedate />
                </mat-form-field>
                <mat-form-field>
                  <mat-label>{{ t('condominium.resolutionDate') }}</mat-label>
                  <input
                    [matDatepicker]="pickerResolutiondate"
                    matInput
                    formControlName="resolutionDate"
                    data-testid="levy-resolution"
                  />
                  <mat-datepicker-toggle matIconSuffix [for]="pickerResolutiondate" />
                  <mat-datepicker #pickerResolutiondate />
                </mat-form-field>
                <button matButton="tonal" type="submit" data-testid="levy-add" [disabled]="busy()">
                  {{ t('condominium.chargeLevy') }}
                </button>
              </form>
            }
          </mat-tab>
        </mat-tab-group>
      }
    </ng-container>
  `,
  styles: `
    .inline {
      display: flex;
      flex-wrap: wrap;
      gap: var(--ot-space-2);
      align-items: baseline;
      margin-top: var(--ot-space-4);
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class CommunityPage {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly router = inject(Router);
  protected readonly currentUser = inject(CurrentUserService);

  readonly id = input.required<string>();

  protected readonly accountColumns = ['reference', 'unit', 'owners', 'period'];
  protected readonly statementColumns = ['year', 'status', 'total', 'settlement'];
  protected readonly keys = BUDGET_KEYS;
  protected readonly formatDate = formatDate;
  protected readonly formatMoney = formatMoney;
  protected readonly formatPeriod = formatPeriod;
  protected readonly busy = signal(false);
  protected readonly community = resource({
    params: () => ({ id: Number(this.id()) }),
    loader: ({ params }) => this.api.invoke(getCommunity, params),
  });
  protected readonly budgets = resource({
    params: () => ({ id: Number(this.id()) }),
    loader: ({ params }) => this.api.invoke(listBudgets, params),
  });
  protected readonly accounts = resource({
    params: () => ({ id: Number(this.id()) }),
    loader: ({ params }) => this.api.invoke(listUnitAccounts, params),
  });
  protected readonly units = resource({
    params: () => ({ id: Number(this.id()) }),
    loader: ({ params }) => this.api.invoke(listCommunityUnits, params),
  });
  protected readonly reserves = resource({
    params: () => ({ id: Number(this.id()) }),
    loader: ({ params }) => this.api.invoke(listReserves, params),
  });
  protected readonly statements = resource({
    params: () => ({ id: Number(this.id()) }),
    loader: ({ params }) => this.api.invoke(listCommunityStatements, params),
  });
  protected readonly bankAccounts = resource({
    params: () => ({ id: Number(this.id()) }),
    loader: ({ params }) => this.api.invoke(listCommunityBankAccounts, params),
  });
  /** The managed bank accounts to choose from (editors only). */
  protected readonly managedAccounts = resource({
    params: () => (this.currentUser.canEditCondominium() ? {} : undefined),
    loader: () => this.api.invoke(listManagedBankAccounts, {}),
  });
  protected readonly levies = resource({
    params: () => ({ id: Number(this.id()) }),
    loader: ({ params }) => this.api.invoke(listSpecialLevies, params),
  });

  protected readonly budgetForm = new FormGroup({
    year: new FormControl<number>(new Date().getFullYear() + 1, { nonNullable: true }),
  });
  protected readonly ownerForm = new FormGroup({
    unitId: new FormControl<number | null>(null, Validators.required),
    transferDate: new FormControl('', { nonNullable: true, validators: Validators.required }),
  });
  protected readonly reserveForm = new FormGroup({
    name: new FormControl('Erhaltungsrücklage', {
      nonNullable: true,
      validators: Validators.required,
    }),
    openingBalance: new FormControl<number>(0, { nonNullable: true }),
    openingDate: new FormControl(`${new Date().getFullYear()}-01-01`, { nonNullable: true }),
  });
  protected readonly statementForm = new FormGroup({
    year: new FormControl<number>(new Date().getFullYear() - 1, { nonNullable: true }),
  });
  protected readonly bankForm = new FormGroup({
    bankAccountId: new FormControl<number | null>(null, Validators.required),
    openingBalance: new FormControl<number>(0, { nonNullable: true }),
    openingDate: new FormControl(`${new Date().getFullYear()}-01-01`, {
      nonNullable: true,
      validators: Validators.required,
    }),
  });
  protected readonly levyForm = new FormGroup({
    purpose: new FormControl('', { nonNullable: true, validators: Validators.required }),
    amount: new FormControl<number | null>(null, [Validators.required, Validators.min(0.01)]),
    allocationKey: new FormControl<SpecialLevyRequest['allocationKey']>('CO_OWNERSHIP_SHARE', {
      nonNullable: true,
    }),
    dueDate: new FormControl('', { nonNullable: true, validators: Validators.required }),
    resolutionDate: new FormControl('', { nonNullable: true, validators: Validators.required }),
  });

  protected canEdit(): boolean {
    return (
      this.currentUser.canEditCondominium() &&
      this.community.hasValue() &&
      !this.community.value().propertyArchived
    );
  }

  protected async addBudget(): Promise<void> {
    await this.run(async () => {
      const created = await this.api.invoke(createBudget, {
        id: Number(this.id()),
        body: { year: this.budgetForm.controls.year.value },
      });
      await this.router.navigate(['/budgets', created.id]);
    });
  }

  protected async addStatement(): Promise<void> {
    await this.run(async () => {
      const created = await this.api.invoke(createCommunityStatement, {
        id: Number(this.id()),
        body: { year: this.statementForm.controls.year.value },
      });
      await this.router.navigate(['/community-statements', created.statement.id]);
    });
  }

  protected async addBankAccount(): Promise<void> {
    if (this.bankForm.invalid) {
      this.bankForm.markAllAsTouched();
      return;
    }
    const v = this.bankForm.getRawValue();
    await this.run(async () => {
      this.bankAccounts.set(
        await this.api.invoke(addCommunityBankAccount, {
          id: Number(this.id()),
          body: {
            bankAccountId: v.bankAccountId!,
            openingBalance: v.openingBalance,
            openingDate: v.openingDate,
          },
        }),
      );
      this.bankForm.controls.bankAccountId.reset();
    });
  }

  protected async removeBankAccount(account: CommunityBankAccountResponse): Promise<void> {
    await this.run(async () => {
      await this.api.invoke(removeCommunityBankAccount, {
        id: Number(this.id()),
        accountId: account.id,
        version: account.version,
      });
      this.bankAccounts.reload();
    });
  }

  protected async addReserve(): Promise<void> {
    const v = this.reserveForm.getRawValue();
    await this.run(async () => {
      await this.api.invoke(createReserve, {
        id: Number(this.id()),
        body: { name: v.name.trim(), openingBalance: v.openingBalance, openingDate: v.openingDate },
      });
      this.reserves.reload();
    });
  }

  protected async changeOwner(): Promise<void> {
    if (this.ownerForm.invalid) {
      this.ownerForm.markAllAsTouched();
      return;
    }
    const v = this.ownerForm.getRawValue();
    await this.run(async () => {
      this.accounts.set(
        await this.api.invoke(changeUnitOwner, {
          id: Number(this.id()),
          body: { unitId: v.unitId!, transferDate: v.transferDate },
        }),
      );
      this.ownerForm.reset();
    });
  }

  protected async addLevy(): Promise<void> {
    if (this.levyForm.invalid) {
      this.levyForm.markAllAsTouched();
      return;
    }
    const v = this.levyForm.getRawValue();
    await this.run(async () => {
      await this.api.invoke(chargeSpecialLevy, {
        id: Number(this.id()),
        body: {
          purpose: v.purpose.trim(),
          amount: v.amount!,
          allocationKey: v.allocationKey,
          dueDate: v.dueDate,
          resolutionDate: v.resolutionDate,
        },
      });
      this.levyForm.reset();
      this.levies.reload();
    });
  }

  private async run(action: () => Promise<void>): Promise<void> {
    this.busy.set(true);
    try {
      await action();
      this.feedback.saved();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.community.reload());
    } finally {
      this.busy.set(false);
    }
  }
}
