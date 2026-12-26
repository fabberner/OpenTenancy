import { ChangeDetectionStrategy, Component, inject, input, resource, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatTooltipModule } from '@angular/material/tooltip';
import { Router, RouterLink } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';

import { Api } from '../../api/api';
import { listBills } from '../../api/fn/bills/list-bills';
import { listCostTypes } from '../../api/fn/cost-types/list-cost-types';
import { downloadDocument } from '../../api/fn/documents/download-document';
import { uploadPropertyDocument } from '../../api/fn/documents/upload-property-document';
import { deleteServiceContract } from '../../api/fn/service-contracts/delete-service-contract';
import { deleteServiceContractAmount } from '../../api/fn/service-contracts/delete-service-contract-amount';
import { getServiceContract } from '../../api/fn/service-contracts/get-service-contract';
import { linkServiceContractDocument } from '../../api/fn/service-contracts/link-service-contract-document';
import { unlinkServiceContractDocument } from '../../api/fn/service-contracts/unlink-service-contract-document';
import type { AmountResponse } from '../../api/models/amount-response';
import type { ServiceContractResponse } from '../../api/models/service-contract-response';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { confirm } from '../../core/dialog/confirm-dialog';
import { openFile } from '../../core/files/save-file';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { formatDate, formatMoney } from '../../core/format';
import { PageHeader } from '../../core/layout/page-header';
import { HelpLink } from '../../help/help-link';
import { BillDialog, BillDialogData, BillDialogResult } from '../bills/bill-dialog';
import { today } from '../tasks/tasks';
import { ContractAmountDialog, ContractNoticeDialog } from './contract-change-dialogs';
import { ServiceContractDialog, ServiceContractDialogData } from './service-contract-dialog';
import { noticeSoon, statusIcon } from './service-contracts';
import { dialogSize } from '../../core/dialog/dialog-size';
import { SectionHeader } from '../../core/layout/section-header';

/** A service contract with its term, amounts, documents and bills (requirement 174). */
@Component({
  selector: 'ot-service-contract-page',
  imports: [
    SectionHeader,
    HelpLink,
    MatButtonModule,
    MatIconModule,
    MatTooltipModule,
    PageHeader,
    RouterLink,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: '../reports/report-sections.scss',
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      @if (contract.hasValue()) {
        @let c = contract.value();
        <div class="section-head">
          <ot-page-header
            [crumbs]="[{ label: t('serviceContracts.title'), link: '/service-contracts' }]"
          >
            <div class="ot-title">
              <h1 data-testid="contract-title">{{ c.subject }}</h1>
              <ot-help-link chapter="service-contracts" anchor="contract" />
            </div>
          </ot-page-header>
          @if (currentUser.canEditMasterData()) {
            <button matButton type="button" (click)="edit(c)" data-testid="contract-edit">
              <mat-icon>edit</mat-icon>{{ t('common.edit') }}
            </button>
            @if (c.status === 'RUNNING') {
              <button matButton type="button" (click)="notice(c)" data-testid="contract-notice">
                <mat-icon>event_busy</mat-icon>{{ t('serviceContracts.recordNotice') }}
              </button>
            }
            <button matButton type="button" (click)="remove(c)" data-testid="contract-delete">
              <mat-icon>delete</mat-icon>{{ t('common.delete') }}
            </button>
          }
        </div>

        <div class="tiles">
          <div class="tile" data-testid="contract-status">
            <span class="value">
              <mat-icon inline>{{ statusIcon(c.status) }}</mat-icon>
              {{ t('serviceContracts.statuses.' + c.status) }}
            </span>
            <span class="label">
              @if (c.endWithoutNotice) {
                {{ t('serviceContracts.endsOn', { date: date(c.endWithoutNotice, lang) }) }}
              } @else {
                {{ t('serviceContracts.since', { date: date(c.startDate, lang) }) }}
              }
            </span>
          </div>
          @if (c.status === 'RUNNING') {
            <div
              class="tile"
              [class.soon]="noticeSoon(c, todayDate)"
              data-testid="contract-last-notice"
            >
              <span class="value">
                {{ c.lastNoticeDay ? date(c.lastNoticeDay, lang) : t('serviceContracts.anyDay') }}
              </span>
              <span class="label">
                {{ t('serviceContracts.fields.lastNoticeDay') }} ·
                {{ t('serviceContracts.forEnd', { date: date(c.nextEnd, lang) }) }}
              </span>
            </div>
          }
          <div class="tile" data-testid="contract-current-amount">
            <span class="value">{{
              c.currentAmount ? money(c.currentAmount.amount, lang) : '–'
            }}</span>
            <span class="label">
              {{
                c.currentAmount
                  ? t('serviceContracts.periods.' + c.currentAmount.period)
                  : t('serviceContracts.fields.amount')
              }}
            </span>
          </div>
        </div>
        <p class="hint">{{ t('serviceContracts.calculatedHint') }}</p>

        <section class="section">
          <dl class="facts" data-testid="contract-facts">
            <dt>{{ t('serviceContracts.fields.provider') }}</dt>
            <dd>
              <a [routerLink]="['/contacts', c.contactId]">{{ c.contactName }}</a>
            </dd>
            <dt>{{ t('serviceContracts.fields.property') }}</dt>
            <dd>
              <a [routerLink]="['/properties', c.propertyId]">{{ c.propertyName }}</a>
              @if (c.scope.length) {
                · {{ scopeNames(c) }}
              }
            </dd>
            @if (c.trade) {
              <dt>{{ t('serviceContracts.fields.trade') }}</dt>
              <dd>{{ c.trade }}</dd>
            }
            @if (c.contractNumber) {
              <dt>{{ t('serviceContracts.fields.contractNumber') }}</dt>
              <dd>{{ c.contractNumber }}</dd>
            }
            <dt>{{ t('serviceContracts.fields.costType') }}</dt>
            <dd>
              {{ c.costTypeName ?? '–' }}
              @if (c.costTypeName) {
                ·
                {{
                  c.apportionable
                    ? t('serviceContracts.apportionable')
                    : t('serviceContracts.notApportionable')
                }}
              }
            </dd>
            <dt>{{ t('serviceContracts.termTitle') }}</dt>
            <dd data-testid="contract-term">{{ term(c, lang) }}</dd>
            @if (c.noticeDate) {
              <dt>{{ t('serviceContracts.fields.noticeDate') }}</dt>
              <dd>{{ date(c.noticeDate, lang) }}</dd>
            }
            @if (c.notes) {
              <dt>{{ t('serviceContracts.fields.notes') }}</dt>
              <dd class="notes">{{ c.notes }}</dd>
            }
          </dl>
        </section>

        <section class="section">
          <ot-section-header>
            <h2>{{ t('serviceContracts.amounts') }}</h2>
            <span class="spacer"></span>
            @if (currentUser.canEditMasterData()) {
              <button
                matButton
                type="button"
                (click)="addAmount(c)"
                data-testid="contract-add-amount"
              >
                <mat-icon>add</mat-icon>{{ t('serviceContracts.addAmount') }}
              </button>
            }
          </ot-section-header>
          <div class="table-box">
            <table class="report-table ot-table" data-testid="contract-amounts">
              <thead>
                <tr>
                  <th>{{ t('serviceContracts.fields.validFrom') }}</th>
                  <th class="number">{{ t('serviceContracts.fields.amount') }}</th>
                  <th>{{ t('serviceContracts.fields.period') }}</th>
                  <th></th>
                </tr>
              </thead>
              <tbody>
                @for (a of c.amounts; track a.id) {
                  <tr [attr.data-testid]="'contract-amount-' + a.id">
                    <td>{{ date(a.validFrom, lang) }}</td>
                    <td class="number">{{ money(a.amount, lang) }}</td>
                    <td>{{ t('serviceContracts.periods.' + a.period) }}</td>
                    <td class="actions">
                      @if (currentUser.canEditMasterData()) {
                        <button
                          matIconButton
                          type="button"
                          (click)="removeAmount(c, a)"
                          [attr.aria-label]="t('common.delete')"
                          [matTooltip]="t('common.delete')"
                        >
                          <mat-icon>delete</mat-icon>
                        </button>
                      }
                    </td>
                  </tr>
                } @empty {
                  <tr>
                    <td colspan="4">{{ t('serviceContracts.noAmounts') }}</td>
                  </tr>
                }
              </tbody>
            </table>
          </div>
        </section>

        <section class="section">
          <ot-section-header>
            <h2>{{ t('serviceContracts.documents') }}</h2>
            <span class="spacer"></span>
            @if (currentUser.canEditMasterData()) {
              <label matButton class="upload" data-testid="contract-upload">
                <mat-icon>upload_file</mat-icon>{{ t('serviceContracts.upload') }}
                <input
                  type="file"
                  class="ot-visually-hidden"
                  (change)="upload(c, $event)"
                  data-testid="contract-upload-input"
                />
              </label>
            }
          </ot-section-header>
          <ul class="documents" data-testid="contract-documents">
            @for (d of c.documents; track d.id) {
              <li>
                <button matButton type="button" (click)="openDocument(d.id, d.fileName)">
                  <mat-icon>description</mat-icon>{{ d.fileName }}
                </button>
                @if (currentUser.canEditMasterData()) {
                  <button
                    matIconButton
                    type="button"
                    (click)="unlink(c, d.id)"
                    [attr.aria-label]="t('serviceContracts.unlink')"
                    [matTooltip]="t('serviceContracts.unlink')"
                  >
                    <mat-icon>link_off</mat-icon>
                  </button>
                }
              </li>
            } @empty {
              <li class="hint">{{ t('serviceContracts.noDocuments') }}</li>
            }
          </ul>
        </section>

        <section class="section">
          <ot-section-header>
            <h2>{{ t('serviceContracts.bills') }}</h2>
            <span class="spacer"></span>
            @if (currentUser.canEditAccounting() && c.costTypeId) {
              <button
                matButton
                type="button"
                [disabled]="!costTypes.hasValue()"
                (click)="recordBill(c)"
                data-testid="contract-record-bill"
              >
                <mat-icon>receipt_long</mat-icon>{{ t('serviceContracts.recordBill') }}
              </button>
            }
          </ot-section-header>
          <div class="table-box">
            <table class="report-table ot-table" data-testid="contract-bills">
              <thead>
                <tr>
                  <th>{{ t('serviceContracts.billDate') }}</th>
                  <th>{{ t('serviceContracts.billNumber') }}</th>
                  <th class="number">{{ t('serviceContracts.fields.amount') }}</th>
                </tr>
              </thead>
              <tbody>
                @for (b of bills.value()?.items ?? []; track b.id) {
                  <tr>
                    <td>{{ date(b.invoiceDate, lang) }}</td>
                    <td>{{ b.invoiceNumber ?? '–' }}</td>
                    <td class="number">{{ money(b.grossAmount, lang) }}</td>
                  </tr>
                } @empty {
                  <tr>
                    <td colspan="3">{{ t('serviceContracts.noBills') }}</td>
                  </tr>
                }
              </tbody>
            </table>
          </div>
        </section>
      }
    </ng-container>
  `,
  styles: `
    .spacer {
      flex: 1;
    }
    .facts {
      display: grid;
      grid-template-columns: max-content 1fr;
      gap: var(--ot-space-1) var(--ot-space-4);
      margin: 0;
    }
    .facts dt {
      color: var(--mat-sys-on-surface-variant);
    }
    .facts dd {
      margin: 0;
    }
    .notes {
      white-space: pre-line;
    }
    .soon .value {
      color: var(--mat-sys-error);
    }
    .documents {
      list-style: none;
      padding: 0;
      margin: 0;
    }
    .documents li {
      display: flex;
      align-items: center;
      gap: var(--ot-space-1);
    }
    .actions {
      text-align: right;
    }
    .upload {
      cursor: pointer;
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class ServiceContractPage {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly router = inject(Router);
  private readonly feedback = inject(SaveFeedback);
  private readonly transloco = inject(TranslocoService);
  protected readonly currentUser = inject(CurrentUserService);

  readonly id = input.required<string>();

  protected readonly contract = resource({
    params: () => ({ id: Number(this.id()) }),
    loader: ({ params }) => this.api.invoke(getServiceContract, params),
  });
  protected readonly bills = resource({
    params: () => ({ serviceContractId: Number(this.id()) }),
    loader: ({ params }) =>
      this.api.invoke(listBills, { ...params, size: 100, sort: 'invoiceDate,desc' }),
  });
  protected readonly costTypes = resource({ loader: () => this.api.invoke(listCostTypes) });
  protected readonly busy = signal(false);
  protected readonly todayDate = today();
  protected readonly statusIcon = statusIcon;
  protected readonly noticeSoon = noticeSoon;

  protected date(value: string | undefined, lang: string): string {
    return value ? formatDate(value, lang) : '–';
  }

  protected money(value: number, lang: string): string {
    return formatMoney(value, lang);
  }

  protected scopeNames(c: ServiceContractResponse): string {
    return c.scope.map((s) => s.name ?? '').join(', ');
  }

  /** "From 01/01/2026, minimum term 24 months, renewed by 12 months, notice 3 months to the end of the term". */
  protected term(c: ServiceContractResponse, lang: string): string {
    const t = (key: string, params?: Record<string, unknown>) =>
      this.transloco.translate('serviceContracts.' + key, params);
    const parts = [t('termFrom', { date: formatDate(c.startDate, lang) })];
    if (c.endDate && !c.noticeDate) {
      parts.push(t('termUntil', { date: formatDate(c.endDate, lang) }));
    }
    if (c.minimumTermMonths) {
      parts.push(
        t('termMinimum', { months: c.minimumTermMonths }),
        c.renewalMonths ? t('termRenewal', { months: c.renewalMonths }) : t('termNoRenewal'),
      );
    }
    if (c.noticeAmount && c.noticeUnit) {
      parts.push(
        t('termNotice', {
          amount: c.noticeAmount,
          unit: t('noticeUnits.' + c.noticeUnit),
          to: t('noticeTos.' + c.noticeTo),
        }),
      );
    }
    return parts.join(', ');
  }

  protected async edit(c: ServiceContractResponse): Promise<void> {
    const saved = await firstValueFrom(
      this.dialog
        .open<ServiceContractDialog, ServiceContractDialogData, ServiceContractResponse>(
          ServiceContractDialog,
          { data: { contract: c }, ...dialogSize('m') },
        )
        .afterClosed(),
    );
    if (saved !== undefined) {
      this.contract.reload();
    }
  }

  protected async notice(c: ServiceContractResponse): Promise<void> {
    const saved = await firstValueFrom(
      this.dialog.open(ContractNoticeDialog, { data: c, ...dialogSize('s') }).afterClosed(),
    );
    if (saved !== undefined) {
      this.contract.reload();
    }
  }

  protected async addAmount(c: ServiceContractResponse): Promise<void> {
    const saved = await firstValueFrom(
      this.dialog.open(ContractAmountDialog, { data: c, ...dialogSize('s') }).afterClosed(),
    );
    if (saved !== undefined) {
      this.contract.reload();
    }
  }

  protected async removeAmount(c: ServiceContractResponse, a: AmountResponse): Promise<void> {
    if (
      !(await confirm(this.dialog, {
        titleKey: 'serviceContracts.deleteAmount',
        messageKey: 'serviceContracts.deleteAmountConfirm',
        confirmKey: 'common.delete',
      }))
    ) {
      return;
    }
    await this.run(() =>
      this.api.invoke(deleteServiceContractAmount, {
        id: c.id,
        amountId: a.id,
        version: a.version,
      }),
    );
  }

  protected async remove(c: ServiceContractResponse): Promise<void> {
    if (
      !(await confirm(this.dialog, {
        titleKey: 'serviceContracts.delete',
        messageKey: 'serviceContracts.deleteConfirm',
        confirmKey: 'common.delete',
      }))
    ) {
      return;
    }
    try {
      await this.api.invoke(deleteServiceContract, { id: c.id, version: c.version });
      this.feedback.saved();
      void this.router.navigate(['/service-contracts']);
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.contract.reload());
    }
  }

  /** Stores the file as contract document of the property and links it to the contract. */
  protected async upload(c: ServiceContractResponse, event: Event): Promise<void> {
    const input = event.target as HTMLInputElement;
    const file = input.files?.[0];
    input.value = '';
    if (!file) {
      return;
    }
    await this.run(async () => {
      const document = await this.api.invoke(uploadPropertyDocument, {
        propertyId: c.propertyId,
        body: { file, category: 'CONTRACT' },
      });
      await this.api.invoke(linkServiceContractDocument, {
        id: c.id,
        body: { documentId: document.id },
      });
    });
  }

  protected async unlink(c: ServiceContractResponse, documentId: number): Promise<void> {
    await this.run(() => this.api.invoke(unlinkServiceContractDocument, { id: c.id, documentId }));
  }

  protected async openDocument(id: number, fileName: string): Promise<void> {
    openFile(await this.api.invoke(downloadDocument, { id }), fileName);
  }

  /** Records a bill prefilled from the contract (decision 476). */
  protected async recordBill(c: ServiceContractResponse): Promise<void> {
    const result = await firstValueFrom(
      this.dialog
        .open<BillDialog, BillDialogData, BillDialogResult>(BillDialog, {
          data: {
            properties: [{ id: c.propertyId, name: c.propertyName }],
            costTypes: this.costTypes.hasValue() ? this.costTypes.value() : [],
            serviceContractId: c.id,
            prefill: {
              vendor: { id: c.contactId, displayName: c.contactName },
              ...(c.costTypeId ? { costTypeId: c.costTypeId } : {}),
              ...(c.currentAmount ? { grossAmount: c.currentAmount.amount } : {}),
              apportionable: c.apportionable,
              description:
                c.subject +
                (c.currentAmount
                  ? ' – ' +
                    this.transloco.translate('serviceContracts.periods.' + c.currentAmount.period)
                  : ''),
              sources: {},
            },
          },
        })
        .afterClosed(),
    );
    if (result) {
      this.bills.reload();
    }
  }

  private async run(action: () => Promise<unknown>): Promise<void> {
    this.busy.set(true);
    try {
      await action();
      this.feedback.saved();
      this.contract.reload();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.contract.reload());
    } finally {
      this.busy.set(false);
    }
  }
}
