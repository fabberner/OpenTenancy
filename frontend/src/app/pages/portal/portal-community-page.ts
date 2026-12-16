import { ChangeDetectionStrategy, Component, inject, input, resource, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { PageHeader } from '../../core/layout/page-header';

import {
  Api,
  downloadPortalDocument,
  getPortalCommunity,
  getPortalCommunityAudit,
  listPortalResolutions,
} from '../../api';
import { saveFile } from '../../core/files/save-file';
import { formatDate, formatDateTime, formatMoney } from '../../core/format';
import { HelpLink } from '../../help/help-link';
import { Notice } from '../../core/layout/notice';
import { EmptyState } from '../../core/layout/empty-state';

/**
 * A WEG community in the owner portal (requirement 032, decision 116): own unit accounts, budget, annual statements,
 * meetings with invitation and minutes, the resolution register, the advisory board, and for its members the
 * bills and bank transactions of a year.
 */
@Component({
  selector: 'ot-portal-community-page',
  imports: [
    EmptyState,
    Notice,
    PageHeader,
    MatTooltipModule,
    HelpLink,
    RouterLink,
    MatButtonModule,
    MatCardModule,
    MatIconModule,
    MatProgressBarModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; read: 'portal'">
      @if (community.isLoading()) {
        <mat-progress-bar mode="indeterminate" />
      }
      @if (community.error()) {
        <ot-notice tone="error" role="alert">{{ t('loadFailed') }}</ot-notice>
      }
      @if (community.hasValue()) {
        @let c = community.value();
        <!-- Requirement 133: the common page header. -->
        <ot-page-header [crumbs]="[{ label: t('owner.title'), link: '/portal/ownership' }]">
          <div class="ot-title">
            <h1 data-testid="portal-community-title">{{ c.name }}</h1>
            <ot-help-link chapter="portal-owner" anchor="weg-statements" />
          </div>
        </ot-page-header>

        <h2>{{ t('owner.accounts') }}</h2>
        @for (a of c.accounts; track a.id) {
          <mat-card appearance="outlined" class="card" data-testid="portal-unit-account">
            <mat-card-header>
              <mat-card-title>{{ a.unitName }} · {{ a.reference }}</mat-card-title>
              <mat-card-subtitle [class.due]="a.balance > 0">
                {{
                  a.balance > 0
                    ? t('owner.due', { amount: money(a.balance) })
                    : t('owner.settled', { amount: money(-a.balance) })
                }}
              </mat-card-subtitle>
            </mat-card-header>
            <mat-card-actions>
              <a matButton [routerLink]="['/portal/unit-accounts', a.id]">{{
                t('owner.openAccount')
              }}</a>
            </mat-card-actions>
          </mat-card>
        }

        @if (c.budget; as b) {
          <h2>{{ t('owner.budget', { year: b.year }) }}</h2>
          <table class="table ot-table" data-testid="portal-budget">
            <tbody>
              @for (u of b.units; track u.unitName) {
                <tr>
                  <td>{{ u.unitName }}</td>
                  <td class="number">{{ t('owner.monthly', { amount: money(u.monthly) }) }}</td>
                  <td class="number">{{ t('owner.yearly', { amount: money(u.yearTotal) }) }}</td>
                </tr>
              }
            </tbody>
          </table>
          @if (b.resolutionReference) {
            <p class="subtitle">{{ t('owner.resolved', { reference: b.resolutionReference }) }}</p>
          }
        }

        @if (c.statements.length > 0) {
          <h2>{{ t('owner.annualStatements') }}</h2>
          @for (s of c.statements; track s.id) {
            <div class="row">
              <strong>{{ s.year }}</strong>
              @if (s.documentId) {
                <button
                  matButton
                  type="button"
                  (click)="download(s.documentId, 'Jahresabrechnung-' + s.year + '.pdf')"
                >
                  {{ t('owner.totalStatement') }}
                </button>
              }
              @for (u of s.units; track u.unitName) {
                <span
                  >{{ u.unitName }}:
                  {{ t('owner.settlement', { amount: money(u.settlement) }) }}</span
                >
                @if (u.documentId) {
                  <button
                    matButton
                    type="button"
                    (click)="download(u.documentId, 'Einzelabrechnung-' + s.year + '.pdf')"
                  >
                    {{ t('owner.unitStatement') }}
                  </button>
                }
              }
            </div>
          }
        }

        <h2>{{ t('owner.meetings') }}</h2>
        @for (m of c.meetings; track m.id) {
          <div class="row" data-testid="portal-meeting">
            <strong>{{ dateTime(m.startsAt) }}</strong> · {{ m.place }}
            @if (m.invitationDocumentId) {
              <button
                matButton
                type="button"
                (click)="download(m.invitationDocumentId, 'Einladung.pdf')"
              >
                {{ t('owner.invitation') }}
              </button>
            }
            @if (m.signedMinutesDocumentId || m.minutesDocumentId) {
              <button
                matButton
                type="button"
                (click)="
                  download((m.signedMinutesDocumentId ?? m.minutesDocumentId)!, 'Protokoll.pdf')
                "
              >
                {{ t('owner.minutes') }}
              </button>
            }
          </div>
        } @empty {
          <ot-empty-state [text]="t('owner.noMeetings')" />
        }

        <h2>{{ t('owner.register') }}</h2>
        <ol class="register" data-testid="portal-register">
          @for (r of resolutions.value() ?? []; track r.number) {
            <li>
              <strong>{{ r.number }}. {{ r.title }}</strong> ({{ date(r.resolvedOn) }}) –
              {{ t('owner.results.' + r.result) }}
              <div>{{ r.wording }}</div>
              @for (a of r.annotations; track $index) {
                <div class="subtitle">{{ a }}</div>
              }
            </li>
          }
        </ol>

        @if (c.board.length > 0) {
          <h2>{{ t('owner.board') }}</h2>
          <p data-testid="portal-board">
            @for (m of c.board; track $index; let last = $last) {
              {{ m.name }}{{ m.chair ? ' (' + t('owner.chair') + ')' : '' }}{{ last ? '' : ', ' }}
            }
          </p>
        }

        @if (c.boardMember) {
          <h2>{{ t('owner.audit', { year: auditYear() }) }}</h2>
          <div class="row">
            <button matButton type="button" (click)="auditYear.set(auditYear() - 1)">‹</button>
            <button matButton type="button" (click)="auditYear.set(auditYear() + 1)">›</button>
          </div>
          @if (audit.hasValue()) {
            <table class="table ot-table" data-testid="portal-audit">
              <tbody>
                @for (b of audit.value().bills; track $index) {
                  <tr>
                    <td>{{ date(b.paidDate) }}</td>
                    <td>{{ b.costTypeName }} {{ b.vendorName ?? '' }}</td>
                    <td class="number">{{ money(b.amount) }}</td>
                    <td>
                      @if (b.documentId) {
                        <button
                          matIconButton
                          type="button"
                          (click)="download(b.documentId, 'Rechnung.pdf')"
                          [attr.aria-label]="t('owner.download')"
                          [matTooltip]="t('owner.download')"
                        >
                          <mat-icon>download</mat-icon>
                        </button>
                      }
                    </td>
                  </tr>
                }
              </tbody>
            </table>
            <h3>{{ t('owner.transactions') }}</h3>
            <table class="table ot-table">
              <tbody>
                @for (tx of audit.value().transactions; track $index) {
                  <tr>
                    <td>{{ date(tx.date) }}</td>
                    <td>{{ tx.counterparty ?? '' }} {{ tx.purpose ?? '' }}</td>
                    <td class="number">{{ money(tx.incoming ? tx.amount : -tx.amount) }}</td>
                  </tr>
                }
              </tbody>
            </table>
          }
        }
      }
    </ng-container>
  `,
  styles: `
    .card {
      margin-bottom: var(--ot-space-3);
    }
    .row {
      display: flex;
      flex-wrap: wrap;
      gap: var(--ot-space-2);
      align-items: baseline;
      margin: var(--ot-space-2) 0;
    }
    .subtitle {
      color: var(--mat-sys-on-surface-variant);
    }
    .due {
      color: var(--mat-sys-error);
    }
    .table {
      border-collapse: collapse;
    }
    .table td {
      padding: var(--ot-space-1) var(--ot-space-3) var(--ot-space-1) 0;
    }
    .number {
      text-align: right;
    }
  `,
})
export class PortalCommunityPage {
  private readonly api = inject(Api);
  private readonly transloco = inject(TranslocoService);

  readonly id = input.required<string>();

  protected readonly auditYear = signal(new Date().getFullYear() - 1);
  protected readonly community = resource({
    params: () => ({ id: Number(this.id()) }),
    loader: ({ params }) => this.api.invoke(getPortalCommunity, params),
  });
  protected readonly resolutions = resource({
    params: () => ({ id: Number(this.id()) }),
    loader: ({ params }) => this.api.invoke(listPortalResolutions, params),
  });
  protected readonly audit = resource({
    params: () =>
      this.community.hasValue() && this.community.value().boardMember
        ? { id: Number(this.id()), year: this.auditYear() }
        : undefined,
    loader: ({ params }) => this.api.invoke(getPortalCommunityAudit, params),
  });

  protected date(value: string): string {
    return formatDate(value, this.transloco.getActiveLang());
  }

  protected dateTime(value: string): string {
    return formatDateTime(value, this.transloco.getActiveLang());
  }

  protected money(value: number): string {
    return formatMoney(value, this.transloco.getActiveLang());
  }

  protected async download(documentId: number, fileName: string): Promise<void> {
    const content = await this.api.invoke(downloadPortalDocument, { id: documentId });
    saveFile(content, fileName);
  }
}
