import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  resource,
  signal,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { RouterLink } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { EmptyState } from '../../core/layout/empty-state';
import { PageHeader } from '../../core/layout/page-header';
import { firstValueFrom } from 'rxjs';

import {
  Api,
  SaleResponse,
  cancelSale,
  getProcess,
  getSale,
  setSaleLandRegisterDate,
  writeSaleConsentLetter,
  writeSaleTenantLetters,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { formatDate, formatMoney } from '../../core/format';
import { HelpLink } from '../../help/help-link';
import { ProcessReasonDialog, ProcessReasonDialogData } from '../processes/process-reason-dialog';
import { ProcessSection } from '../processes/process-section';
import { Notify } from '../../core/notify';
import { dialogSize } from '../../core/dialog/dialog-size';
import { Status } from '../../core/status/status';
import { Notice } from '../../core/layout/notice';

/**
 * A sale (requirement 063): what was sold to whom, the dates, the leases with their deposits, the letters, and the
 * process "Change of owner"; undo while only the first step is done.
 */
@Component({
  selector: 'ot-sale-page',
  imports: [
    Notice,
    Status,
    PageHeader,
    EmptyState,
    DATE_PICKER,
    FormsModule,
    HelpLink,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    ProcessSection,
    RouterLink,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrls: ['../properties/property-detail-page.scss'],
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      @if (sale.error()) {
        <ot-notice tone="error" role="alert">{{ t('common.errors.loadFailed') }}</ot-notice>
      } @else if (sale.hasValue()) {
        @let s = sale.value();
        <!-- Requirement 133: the common page header. -->
        <ot-page-header [crumbs]="[{ label: s.propertyName, link: ['/properties', s.propertyId] }]">
          <div class="ot-title">
            <h1 data-testid="sale-title">
              {{ t('sales.summary', { date: formatDate(s.transferDate, lang) }) }}
            </h1>
            <ot-help-link chapter="ownership" anchor="owner-change" />
          </div>
          @if (s.status === 'CANCELLED') {
            <ot-status
              value="CANCELLED"
              [hint]="t('sales.statusHints.CANCELLED')"
              data-testid="sale-status"
              >{{ t('sales.statuses.CANCELLED') }}</ot-status
            >
          }
          <ng-container ngProjectAs="[pageHeaderActions]">
            @if (s.undoable && currentUser.canRecordSales()) {
              <button
                matButton
                type="button"
                data-testid="sale-undo"
                [disabled]="busy()"
                (click)="undo(s)"
              >
                <mat-icon>undo</mat-icon>{{ t('sales.undo') }}
              </button>
            }
          </ng-container>
        </ot-page-header>

        <section class="card">
          <dl class="facts">
            <dt>{{ t('sales.fields.property') }}</dt>
            <dd>
              <a [routerLink]="['/properties', s.propertyId]">{{ s.propertyName }}</a>
            </dd>
            <dt>{{ t('sales.fields.contractDate') }}</dt>
            <dd>{{ formatDate(s.contractDate, lang) || '–' }}</dd>
            <dt>{{ t('sales.fields.transferDate') }}</dt>
            <dd>{{ formatDate(s.transferDate, lang) }}</dd>
            <dt>{{ t('sales.fields.landRegisterDate') }}</dt>
            <dd data-testid="sale-land-register">
              {{ formatDate(s.landRegisterDate, lang) || '–' }}
            </dd>
            @if (s.firstSaleAfterDivision) {
              <dt></dt>
              <dd>{{ t('sales.fields.firstSaleAfterDivision') }}</dd>
            }
            @if (s.description) {
              <dt>{{ t('sales.fields.description') }}</dt>
              <dd>{{ s.description }}</dd>
            }
          </dl>
          <h2 id="buyers">{{ t('sales.items') }}</h2>
          <ul class="list" data-testid="sale-items">
            @for (i of s.items; track $index) {
              <li>
                @if (i.unitId) {
                  <a [routerLink]="['/units', i.unitId]">{{ i.unitName }}</a>
                } @else {
                  {{ t('sales.wholeProperty') }}
                }
                ({{ i.soldShare }}):
                <a [routerLink]="['/contacts', i.sellerContactId]">{{ i.sellerName }}</a>
                →
                @for (b of i.buyers; track b.contactId; let last = $last) {
                  <a [routerLink]="['/contacts', b.contactId]">{{ b.name }}</a> {{ b.share
                  }}{{ last ? '' : ',' }}
                }
                @if (i.unitAccountSplit) {
                  <div class="hint" id="unit-accounts">{{ t('sales.accountSplit') }}</div>
                }
              </li>
            }
          </ul>
        </section>

        @if (s.status === 'RECORDED' && currentUser.canEditMasterData()) {
          <section class="card" id="land-register">
            <h2>{{ t('sales.fields.landRegisterDate') }}</h2>
            <p class="hint">{{ t('sales.landRegisterHint') }}</p>
            <div class="row">
              <mat-form-field>
                <mat-label>{{ t('sales.fields.landRegisterDate') }}</mat-label>
                <input
                  matInput
                  [matDatepicker]="pickerLand"
                  [ngModel]="landRegister() ?? s.landRegisterDate"
                  (ngModelChange)="landRegister.set($event || null)"
                  data-testid="sale-land-register-input"
                />
                <mat-datepicker-toggle matIconSuffix [for]="pickerLand" />
                <mat-datepicker #pickerLand />
              </mat-form-field>
              <button
                matButton="tonal"
                type="button"
                [disabled]="busy() || !landRegister()"
                data-testid="sale-land-register-save"
                (click)="saveLandRegister(s)"
              >
                {{ t('common.save') }}
              </button>
            </div>
          </section>
        }

        <section class="card" id="deposits">
          <h2>{{ t('sales.leases') }}</h2>
          @if (s.leases?.length) {
            <ul class="list" data-testid="sale-leases">
              @for (l of s.leases; track l.leaseId) {
                <li>
                  <a [routerLink]="['/leases', l.leaseId]">{{ l.reference }}</a>
                  · {{ l.tenants.join(', ') }} · {{ l.units.join(', ') }}
                  @if (l.depositAmount) {
                    · {{ t('sales.deposit', { amount: formatMoney(l.depositAmount, lang) }) }}
                    @if (l.depositReceived) {
                      ({{
                        t('sales.depositReceived', { date: formatDate(l.depositReceived, lang) })
                      }})
                    }
                  }
                </li>
              }
            </ul>
            <p class="hint">{{ t('sales.depositHint') }}</p>
          } @else {
            <ot-empty-state icon="description" [text]="t('sales.noLeases')" />
          }
          @if (s.status === 'RECORDED' && currentUser.canWriteLetters()) {
            <div class="row" id="letters">
              @if (s.leases?.length) {
                <button
                  matButton="tonal"
                  type="button"
                  [disabled]="busy()"
                  data-testid="sale-tenant-letters"
                  (click)="tenantLetters(s)"
                >
                  <mat-icon>mail</mat-icon>{{ t('sales.tenantLetters') }}
                </button>
              }
              @if (consentStep()) {
                <button
                  matButton="tonal"
                  type="button"
                  [disabled]="busy()"
                  data-testid="sale-consent-letter"
                  (click)="consentLetter(s)"
                >
                  <mat-icon>approval</mat-icon>{{ t('sales.consentLetter') }}
                </button>
              }
            </div>
          }
        </section>

        <ot-process-section
          [object]="{ type: 'OWNERSHIP_CHANGE', id: s.id }"
          [startable]="false"
          [refresh]="refresh()"
        />
      }
    </ng-container>
  `,
  styles: `
    .header {
      display: flex;
      align-items: center;
      gap: var(--ot-space-4);
      flex-wrap: wrap;
    }
    .spacer {
      flex: 1;
    }
    .facts {
      display: grid;
      grid-template-columns: max-content 1fr;
      gap: var(--ot-space-1) var(--ot-space-4);
    }
    .facts dd {
      margin: 0;
    }
    .facts dt {
      font-weight: 500;
    }
    .list {
      margin: 0 0 var(--ot-space-2);
      padding-left: 1.25rem;
    }
    .row {
      display: flex;
      gap: var(--ot-space-3);
      align-items: baseline;
      flex-wrap: wrap;
    }
  `,
})
export class SalePage {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly feedback = inject(SaveFeedback);
  private readonly notify = inject(Notify);
  private readonly transloco = inject(TranslocoService);
  protected readonly currentUser = inject(CurrentUserService);

  readonly id = input.required<string>();

  protected readonly sale = resource({
    params: () => ({ id: Number(this.id()) }),
    loader: ({ params }) => this.api.invoke(getSale, params),
  });
  private readonly process = resource({
    params: () => {
      const id = this.sale.hasValue() ? this.sale.value().processId : undefined;
      return id ? { id } : undefined;
    },
    loader: ({ params }) => this.api.invoke(getProcess, params),
  });
  /** The consent step (§ 12 WEG) applies and is open. */
  protected readonly consentStep = computed(
    () =>
      this.process.hasValue() &&
      this.process
        .value()
        .steps.some((st) => st.actionParam === 'WEG_SALE_CONSENT' && st.status === 'OPEN'),
  );
  protected readonly landRegister = signal<string | null>(null);
  protected readonly busy = signal(false);
  protected readonly refresh = signal(0);
  protected readonly formatDate = formatDate;
  protected readonly formatMoney = formatMoney;

  protected saveLandRegister(sale: SaleResponse): Promise<void> {
    return this.run(async () => {
      this.sale.set(
        await this.api.invoke(setSaleLandRegisterDate, {
          id: sale.id,
          body: { landRegisterDate: this.landRegister()!, version: sale.version },
        }),
      );
      this.landRegister.set(null);
    });
  }

  protected tenantLetters(sale: SaleResponse): Promise<void> {
    return this.run(async () => {
      const result = await this.api.invoke(writeSaleTenantLetters, { id: sale.id });
      this.notify.confirm(
        this.transloco.translate('sales.lettersWritten', { count: result.letters }),
      );
      this.sale.reload();
    });
  }

  protected consentLetter(sale: SaleResponse): Promise<void> {
    return this.run(async () => {
      await this.api.invoke(writeSaleConsentLetter, {
        id: sale.id,
        body: { contactId: sale.items[0].sellerContactId },
      });
      this.sale.reload();
    });
  }

  protected async undo(sale: SaleResponse): Promise<void> {
    const reason = await firstValueFrom(
      this.dialog
        .open<ProcessReasonDialog, ProcessReasonDialogData, string | undefined>(
          ProcessReasonDialog,
          {
            data: {
              titleKey: 'sales.undoTitle',
              subject: this.transloco.translate('sales.undoHint'),
            },
            ...dialogSize('s'),
          },
        )
        .afterClosed(),
    );
    if (reason) {
      await this.run(async () =>
        this.sale.set(
          await this.api.invoke(cancelSale, {
            id: sale.id,
            body: { reason, version: sale.version },
          }),
        ),
      );
    }
  }

  private async run(call: () => Promise<unknown>): Promise<void> {
    this.busy.set(true);
    try {
      await call();
      this.feedback.saved();
      this.process.reload();
      this.refresh.update((n) => n + 1);
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.sale.reload());
    } finally {
      this.busy.set(false);
    }
  }
}
