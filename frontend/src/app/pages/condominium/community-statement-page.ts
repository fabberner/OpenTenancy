import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  resource,
  signal,
} from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatTabsModule } from '@angular/material/tabs';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective } from '@jsverse/transloco';
import { PageHeader } from '../../core/layout/page-header';

import {
  Api,
  UnitStatementResponse,
  calculateCommunityStatement,
  deleteCommunityStatement,
  downloadCommunityStatement,
  downloadUnitStatement,
  finalizeCommunityStatement,
  getCommunityStatement,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { saveFile } from '../../core/files/save-file';
import { formatDate, formatInstantDate, formatMoney } from '../../core/format';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { HelpLink } from '../../help/help-link';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';

/**
 * A WEG annual statement (requirement 030): total statement, individual statements, asset report and checks;
 * recalculation while it is a draft, finalizing after the owners' resolution.
 */
@Component({
  selector: 'ot-community-statement-page',
  imports: [
    PageHeader,
    MatTooltipModule,
    DATE_PICKER,
    HelpLink,
    ReactiveFormsModule,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatProgressBarModule,
    MatTabsModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: '../properties/property-detail-page.scss',
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      @if (statement.isLoading()) {
        <mat-progress-bar mode="indeterminate" />
      }
      @if (statement.hasValue()) {
        @let d = statement.value();
        @let s = d.statement;
        <!-- Requirement 133: the common page header. -->
        <ot-page-header
          [crumbs]="[{ label: d.communityName, link: ['/communities', s.communityId] }]"
        >
          <div class="ot-title">
            <h1 data-testid="statement-title">
              {{ t('condominium.statements.titleYear', { year: s.year }) }}
              @if (s.correction) {
                ({{ t('condominium.statements.correction') }})
              }
            </h1>
            <ot-help-link chapter="weg-annual-statement" anchor="prepare" />
          </div>
        </ot-page-header>
        <p data-testid="statement-status">
          {{ t('condominium.statements.statuses.' + s.status) }}
          @if (s.calculatedAt) {
            ·
            {{
              t('condominium.statements.calculatedAt', {
                date: formatInstantDate(s.calculatedAt, lang),
              })
            }}
          }
          @if (s.resolutionDate) {
            · {{ t('condominium.resolution', { date: formatDate(s.resolutionDate, lang) }) }}
            {{ d.resolutionReference ?? '' }}
          }
          @if (d.settlementDueDate) {
            ·
            {{ t('condominium.statements.dueOn', { date: formatDate(d.settlementDueDate, lang) }) }}
          }
        </p>
        <div class="actions">
          <button
            matButton="tonal"
            type="button"
            (click)="downloadTotal()"
            data-testid="statement-pdf"
          >
            <mat-icon>picture_as_pdf</mat-icon>{{ t('condominium.statements.totalPdf') }}
          </button>
          @if (draft() && canEdit()) {
            <button
              matButton
              type="button"
              (click)="recalculate()"
              [disabled]="busy()"
              data-testid="statement-recalculate"
            >
              <mat-icon>refresh</mat-icon>{{ t('condominium.statements.recalculate') }}
            </button>
            <button
              matButton
              type="button"
              (click)="remove()"
              [disabled]="busy()"
              data-testid="statement-delete"
            >
              {{ t('common.delete') }}
            </button>
          }
        </div>
        @if (errors() > 0) {
          <p class="warn" role="alert" data-testid="statement-errors">
            {{ t('condominium.statements.hasErrors', { count: errors() }) }}
          </p>
        }

        <mat-tab-group>
          <mat-tab>
            <ng-template mat-tab-label
              ><mat-icon class="ot-tab-icon">functions</mat-icon
              >{{ t('condominium.statements.total') }}</ng-template
            >
            <table class="table" data-testid="statement-lines">
              <thead>
                <tr>
                  <th>{{ t('condominium.statements.line') }}</th>
                  <th>{{ t('condominium.key') }}</th>
                  <th class="number">{{ t('condominium.amount') }}</th>
                  <th class="number">{{ t('condominium.statements.apportionable') }}</th>
                </tr>
              </thead>
              <tbody>
                @for (l of d.lines; track l.id) {
                  <tr>
                    <td>
                      {{ l.label }}
                      <span class="hint">· {{ t('condominium.statements.kinds.' + l.kind) }}</span>
                    </td>
                    <td>{{ keys(l.keys, t) }}</td>
                    <td class="number">{{ formatMoney(l.amount, lang) }}</td>
                    <td class="number">{{ formatMoney(l.apportionable, lang) }}</td>
                  </tr>
                }
              </tbody>
              <tfoot>
                <tr>
                  <th colspan="2">{{ t('condominium.total') }}</th>
                  <th class="number" data-testid="statement-total">
                    {{ formatMoney(s.allocatedTotal, lang) }}
                  </th>
                  <th></th>
                </tr>
              </tfoot>
            </table>
            <h3>{{ t('condominium.statements.expenses') }}</h3>
            <p class="hint">{{ t('condominium.statements.expensesHint') }}</p>
            <table class="table" data-testid="statement-expenses">
              <tbody>
                @for (e of d.expenses; track e.costTypeId) {
                  <tr>
                    <td>{{ e.costTypeName }}</td>
                    <td class="number">{{ formatMoney(e.amount, lang) }}</td>
                  </tr>
                }
                @for (w of d.withdrawals; track $index) {
                  <tr>
                    <td>
                      {{ w.costTypeName }} ·
                      {{ t('condominium.statements.withdrawal', { reserve: w.reserveName }) }}
                    </td>
                    <td class="number">{{ formatMoney(w.amount, lang) }}</td>
                  </tr>
                }
              </tbody>
            </table>
          </mat-tab>

          <mat-tab>
            <ng-template mat-tab-label
              ><mat-icon class="ot-tab-icon">meeting_room</mat-icon
              >{{ t('condominium.statements.units') }}</ng-template
            >
            <table class="table" data-testid="statement-units">
              <thead>
                <tr>
                  <th>{{ t('condominium.unit') }}</th>
                  <th class="number">{{ t('condominium.statements.allocated') }}</th>
                  <th class="number">{{ t('condominium.statements.advancesDue') }}</th>
                  <th class="number">{{ t('condominium.statements.advancesPaid') }}</th>
                  <th class="number">{{ t('condominium.statements.settlement') }}</th>
                  <th></th>
                </tr>
              </thead>
              <tbody>
                @for (u of d.units; track u.id) {
                  <tr>
                    <td>
                      {{ u.unitName }}
                      @if (u.reference) {
                        <span class="hint">· {{ u.reference }}</span>
                      }
                      @if (u.formerOwners.length > 0) {
                        <div class="hint">
                          {{
                            t('condominium.statements.formerOwners', {
                              count: u.formerOwners.length,
                            })
                          }}
                        </div>
                      }
                    </td>
                    <td class="number">{{ formatMoney(u.allocatedTotal, lang) }}</td>
                    <td class="number">{{ formatMoney(u.advancesDue, lang) }}</td>
                    <td class="number">{{ formatMoney(u.advancesPaid, lang) }}</td>
                    <td class="number" [attr.data-testid]="'settlement-' + u.unitName">
                      {{ formatMoney(u.settlement, lang) }}
                    </td>
                    <td>
                      <button
                        matIconButton
                        type="button"
                        (click)="downloadUnit(u)"
                        [attr.aria-label]="t('condominium.statements.unitPdf')"
                        [matTooltip]="t('condominium.statements.unitPdf')"
                        [attr.data-testid]="'unit-pdf-' + u.unitName"
                      >
                        <mat-icon>picture_as_pdf</mat-icon>
                      </button>
                    </td>
                  </tr>
                }
              </tbody>
              <tfoot>
                <tr>
                  <th>{{ t('condominium.total') }}</th>
                  <th class="number">{{ formatMoney(s.allocatedTotal, lang) }}</th>
                  <th class="number">{{ formatMoney(d.advancesDue, lang) }}</th>
                  <th class="number">{{ formatMoney(d.advancesPaid, lang) }}</th>
                  <th class="number">{{ formatMoney(s.settlement, lang) }}</th>
                  <th></th>
                </tr>
              </tfoot>
            </table>
            <p class="hint">{{ t('condominium.statements.settlementHint') }}</p>
          </mat-tab>

          <mat-tab>
            <ng-template mat-tab-label
              ><mat-icon class="ot-tab-icon">inventory_2</mat-icon
              >{{ t('condominium.statements.assets') }}</ng-template
            >
            @if (d.assets; as a) {
              <h3>{{ t('condominium.reserves') }}</h3>
              <table class="table" data-testid="asset-reserves">
                <thead>
                  <tr>
                    <th>{{ t('condominium.reserve') }}</th>
                    <th class="number">{{ t('condominium.statements.opening') }}</th>
                    <th class="number">{{ t('condominium.statements.contributions') }}</th>
                    <th class="number">{{ t('condominium.statements.withdrawals') }}</th>
                    <th class="number">{{ t('condominium.statements.closing') }}</th>
                  </tr>
                </thead>
                <tbody>
                  @for (r of a.reserves; track r.reserveId) {
                    <tr>
                      <td>{{ r.name }}</td>
                      <td class="number">{{ formatMoney(r.opening, lang) }}</td>
                      <td class="number">{{ formatMoney(r.contributions, lang) }}</td>
                      <td class="number">{{ formatMoney(r.withdrawals, lang) }}</td>
                      <td class="number" data-testid="reserve-closing">
                        {{ formatMoney(r.closing, lang) }}
                      </td>
                    </tr>
                  }
                </tbody>
              </table>
              <h3>{{ t('condominium.bank.title') }}</h3>
              <table class="table" data-testid="asset-bank">
                <thead>
                  <tr>
                    <th>{{ t('condominium.bank.account') }}</th>
                    <th class="number">{{ t('condominium.statements.opening') }}</th>
                    <th class="number">{{ t('condominium.statements.receipts') }}</th>
                    <th class="number">{{ t('condominium.statements.payments') }}</th>
                    <th class="number">{{ t('condominium.statements.closing') }}</th>
                  </tr>
                </thead>
                <tbody>
                  @for (b of a.bank; track b.bankAccountId) {
                    <tr>
                      <td>
                        {{ b.name }} <span class="hint">· {{ b.iban }}</span>
                      </td>
                      <td class="number">{{ formatMoney(b.opening, lang) }}</td>
                      <td class="number">{{ formatMoney(b.receipts, lang) }}</td>
                      <td class="number">{{ formatMoney(b.payments, lang) }}</td>
                      <td class="number">{{ formatMoney(b.closing, lang) }}</td>
                    </tr>
                  }
                </tbody>
              </table>
              <h3>{{ t('condominium.statements.claims') }}</h3>
              <p class="hint">{{ t('condominium.statements.claimsHint') }}</p>
              <table class="table" data-testid="asset-claims">
                <tbody>
                  @for (c of a.claims; track c.unitAccountId) {
                    <tr>
                      <td>{{ c.reference }} · {{ c.unitName }}</td>
                      <td class="number">{{ formatMoney(c.total, lang) }}</td>
                    </tr>
                  } @empty {
                    <tr>
                      <td colspan="2">{{ t('condominium.statements.none') }}</td>
                    </tr>
                  }
                </tbody>
              </table>
              <h3>{{ t('condominium.statements.liabilities') }}</h3>
              <table class="table" data-testid="asset-liabilities">
                <tbody>
                  @for (l of a.liabilities; track $index) {
                    <tr>
                      <td>
                        {{ l.costTypeName }} · {{ l.vendorName ?? '' }} {{ l.invoiceNumber ?? '' }}
                      </td>
                      <td>{{ formatDate(l.invoiceDate, lang) }}</td>
                      <td class="number">{{ formatMoney(l.amount, lang) }}</td>
                    </tr>
                  } @empty {
                    <tr>
                      <td colspan="3">{{ t('condominium.statements.none') }}</td>
                    </tr>
                  }
                </tbody>
              </table>
            }
          </mat-tab>

          <mat-tab>
            <ng-template mat-tab-label
              ><mat-icon class="ot-tab-icon">rule</mat-icon
              >{{ t('condominium.statements.checks') }}</ng-template
            >
            <ul class="checks" data-testid="statement-checks">
              @for (c of d.checks; track $index) {
                <li [class.warn]="c.error">
                  {{ t('condominium.statements.checkCodes.' + c.code) }}
                  @if (c.amount !== undefined && c.amount !== null) {
                    ({{ c.code === 'UNPAID_BILLS' ? c.amount : formatMoney(c.amount, lang) }})
                  }
                </li>
              } @empty {
                <li>{{ t('condominium.statements.noChecks') }}</li>
              }
            </ul>
          </mat-tab>
        </mat-tab-group>

        @if (draft() && currentUser.canApproveAccounting() && !d.propertyArchived) {
          <h2>{{ t('condominium.statements.finalize') }}</h2>
          <p class="hint">{{ t('condominium.statements.finalizeHint') }}</p>
          <form
            class="inline"
            [formGroup]="finalizeForm"
            (submit)="$event.preventDefault(); finalize()"
          >
            <mat-form-field>
              <mat-label>{{ t('condominium.resolutionDate') }}</mat-label>
              <input
                [matDatepicker]="pickerResolutiondate"
                matInput
                formControlName="resolutionDate"
                data-testid="finalize-resolution"
              />
              <mat-datepicker-toggle matIconSuffix [for]="pickerResolutiondate" />
              <mat-datepicker #pickerResolutiondate />
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('condominium.resolutionReference') }}</mat-label>
              <input
                matInput
                formControlName="resolutionReference"
                data-testid="finalize-reference"
              />
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('condominium.statements.settlementDue') }}</mat-label>
              <input
                [matDatepicker]="pickerSettlementduedate"
                matInput
                formControlName="settlementDueDate"
              />
              <mat-datepicker-toggle matIconSuffix [for]="pickerSettlementduedate" />
              <mat-datepicker #pickerSettlementduedate />
              <mat-hint>{{ t('condominium.statements.settlementDueHint') }}</mat-hint>
            </mat-form-field>
            <button
              matButton="filled"
              type="submit"
              [disabled]="busy() || errors() > 0"
              data-testid="finalize-submit"
            >
              {{ t('condominium.statements.finalizeAction') }}
            </button>
          </form>
        }
      }
    </ng-container>
  `,
  styles: `
    .actions,
    .inline {
      display: flex;
      flex-wrap: wrap;
      gap: var(--ot-space-2);
      align-items: baseline;
      margin: var(--ot-space-2) 0;
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
    .warn {
      color: var(--mat-sys-error);
    }
    .checks li {
      margin: var(--ot-space-1) 0;
    }
  `,
})
export class CommunityStatementPage {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly router = inject(Router);
  protected readonly currentUser = inject(CurrentUserService);

  readonly id = input.required<string>();

  protected readonly formatDate = formatDate;
  protected readonly formatInstantDate = formatInstantDate;
  protected readonly formatMoney = formatMoney;
  protected readonly busy = signal(false);
  protected readonly statement = resource({
    params: () => ({ id: Number(this.id()) }),
    loader: ({ params }) => this.api.invoke(getCommunityStatement, params),
  });
  protected readonly draft = computed(
    () => this.statement.hasValue() && this.statement.value().statement.status === 'DRAFT',
  );
  protected readonly errors = computed(() =>
    this.statement.hasValue() ? this.statement.value().checks.filter((c) => c.error).length : 0,
  );
  protected readonly finalizeForm = new FormGroup({
    resolutionDate: new FormControl('', { nonNullable: true, validators: Validators.required }),
    resolutionReference: new FormControl('', { nonNullable: true }),
    settlementDueDate: new FormControl('', { nonNullable: true }),
  });

  protected canEdit(): boolean {
    return (
      this.currentUser.canEditCondominium() &&
      this.statement.hasValue() &&
      !this.statement.value().propertyArchived
    );
  }

  protected keys(keys: string[], t: (key: string) => string): string {
    return keys.map((k) => t('condominium.statements.keys.' + k)).join(', ');
  }

  protected async recalculate(): Promise<void> {
    if (!this.statement.hasValue()) {
      return;
    }
    const version = this.statement.value().statement.version;
    await this.run(async () => {
      this.statement.set(
        await this.api.invoke(calculateCommunityStatement, {
          id: Number(this.id()),
          body: { version },
        }),
      );
    });
  }

  protected async remove(): Promise<void> {
    if (!this.statement.hasValue()) {
      return;
    }
    const { communityId, version } = this.statement.value().statement;
    await this.run(async () => {
      await this.api.invoke(deleteCommunityStatement, { id: Number(this.id()), version });
      await this.router.navigate(['/communities', communityId]);
    });
  }

  protected async finalize(): Promise<void> {
    if (!this.statement.hasValue() || this.finalizeForm.invalid) {
      this.finalizeForm.markAllAsTouched();
      return;
    }
    const v = this.finalizeForm.getRawValue();
    const version = this.statement.value().statement.version;
    await this.run(async () => {
      this.statement.set(
        await this.api.invoke(finalizeCommunityStatement, {
          id: Number(this.id()),
          body: {
            resolutionDate: v.resolutionDate,
            ...(v.resolutionReference.trim()
              ? { resolutionReference: v.resolutionReference.trim() }
              : {}),
            ...(v.settlementDueDate ? { settlementDueDate: v.settlementDueDate } : {}),
            version,
          },
        }),
      );
    });
  }

  protected async downloadTotal(): Promise<void> {
    if (!this.statement.hasValue()) {
      return;
    }
    const year = this.statement.value().statement.year;
    const content = await this.api.invoke(downloadCommunityStatement, { id: Number(this.id()) });
    saveFile(new Blob([content], { type: 'application/pdf' }), `Jahresabrechnung-${year}.pdf`);
  }

  protected async downloadUnit(unit: UnitStatementResponse): Promise<void> {
    const content = await this.api.invoke(downloadUnitStatement, { id: unit.id });
    saveFile(
      new Blob([content], { type: 'application/pdf' }),
      `Einzelabrechnung-${unit.unitName}.pdf`,
    );
  }

  private async run(action: () => Promise<void>): Promise<void> {
    this.busy.set(true);
    try {
      await action();
      this.feedback.saved();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.statement.reload());
    } finally {
      this.busy.set(false);
    }
  }
}
