import { ChangeDetectionStrategy, Component, computed, inject, resource } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import {
  Api,
  PortalDocumentResponse,
  downloadPortalDocument,
  getPortalLeaseAccount,
  getPortalMe,
  listPortalCommunities,
  listPortalDocuments,
  listPortalLeases,
  listPortalReadingRequests,
  listPortalTickets,
} from '../../api';
import { dateLocale, formatDate, formatInstantDate, formatMoney } from '../../core/format';
import { saveFile } from '../../core/files/save-file';
import { documentIcon, downloadShared, isOpen, place } from './portal';
import { AuthService } from '../../core/auth/auth.service';
import { PortalKeys } from './portal-keys';
import { PortalNotices } from './portal-notices';
import { PortalMissingRent } from './portal-missing-rent';
import { SectionHeader } from '../../core/layout/section-header';
import { DonationNotice } from '../../core/donation/donation';
import { Notice } from '../../core/layout/notice';
import { EmptyState } from '../../core/layout/empty-state';
import { PageHeader } from '../../core/layout/page-header';
import { HelpLink } from '../../help/help-link';
import { SessionService } from '../../core/auth/session.service';
import { Status } from '../../core/status/status';

/**
 * Start page of the tenant portal (requirement 027): the leases with rent and deposit, the balance of each rent
 * account, missing rent (requirement 066), the latest documents and the open damage reports. Owners see per WEG
 * the balance of their unit accounts and the next invited meeting (requirement 215).
 */
@Component({
  selector: 'ot-portal-home-page',
  imports: [
    Status,
    HelpLink,
    PageHeader,
    EmptyState,
    Notice,
    SectionHeader,
    MatTooltipModule,
    RouterLink,
    MatButtonModule,
    MatCardModule,
    MatIconModule,
    MatProgressBarModule,
    TranslocoDirective,
    PortalKeys,
    PortalMissingRent,
    PortalNotices,
    DonationNotice,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; read: 'portal'">
      @if (me.hasValue()) {
        <ot-page-header>
          <div class="ot-title">
            <h1 data-testid="portal-greeting">
              {{ t('home.greeting', { name: auth.displayName() ?? me.value().displayName }) }}
            </h1>
            @if (helpChapter() === 'portal-owner') {
              <ot-help-link chapter="portal-owner" anchor="home" />
            } @else {
              <ot-help-link chapter="portal-tenant" anchor="overview" />
            }
          </div>
        </ot-page-header>
        <p class="subtitle">
          {{ t('home.organization', { organization: me.value().organizationName }) }}
        </p>
      }
      <!-- One notice per reading date and deadline, however many requests (requirement 131). -->
      @if (readingRequests.hasValue()) {
        @for (r of readingNotices(); track r.id) {
          <ot-notice
            tone="info"
            icon="speed"
            class="reading-notice"
            [attr.data-testid]="'portal-home-reading-request-' + r.id"
          >
            {{ t('readings.requested', { date: date(r.readingDate), deadline: date(r.deadline) }) }}
            <a routerLink="/portal/meter-readings">{{ t('nav.meterReadings') }}</a>
          </ot-notice>
        }
      }
      <!-- Current circulars of the management at the top (requirement 178). -->
      <ot-portal-notices [currentOnly]="true" />
      <div class="portal-columns">
        <div>
          @if (leases.isLoading()) {
            <mat-progress-bar mode="indeterminate" />
          }
          @if (leases.error()) {
            <ot-notice tone="error" role="alert">{{ t('loadFailed') }}</ot-notice>
          }
          @if (leases.hasValue()) {
            @if (leases.value().length === 0) {
              @if (me.hasValue() && me.value().owner) {
                @if (withoutCommunity()) {
                  <mat-card appearance="outlined" class="card" data-testid="portal-owner-card">
                    <mat-card-header>
                      <mat-icon matCardAvatar>apartment</mat-icon>
                      <mat-card-title>{{ t('nav.ownership') }}</mat-card-title>
                    </mat-card-header>
                    <mat-card-content>
                      <p>{{ t('home.ownerHint') }}</p>
                    </mat-card-content>
                    <mat-card-actions>
                      <a matButton routerLink="/portal/ownership">{{ t('nav.ownership') }}</a>
                      @if (me.value().development) {
                        <a
                          matButton
                          routerLink="/portal/development"
                          data-testid="portal-to-development"
                        >
                          {{ t('development.title') }}
                        </a>
                      }
                    </mat-card-actions>
                  </mat-card>
                }
              } @else {
                <ot-empty-state [text]="t('home.noLease')" data-testid="portal-no-lease" />
              }
            }
            @for (lease of leases.value(); track lease.id) {
              <ot-portal-missing-rent [leaseId]="lease.id" [showLink]="true" />
              <mat-card appearance="outlined" class="card" data-testid="portal-lease">
                <mat-card-header>
                  <mat-icon matCardAvatar>home</mat-icon>
                  <mat-card-title>{{ lease.propertyName }}</mat-card-title>
                  <mat-card-subtitle>
                    {{ unitNames(lease.units) }} · {{ t('statuses.' + lease.status) }}
                  </mat-card-subtitle>
                </mat-card-header>
                <mat-card-content>
                  <dl class="facts">
                    <dt>{{ t('home.reference') }}</dt>
                    <dd>{{ lease.reference ?? '–' }}</dd>
                    <dt>{{ t('home.period') }}</dt>
                    <dd>
                      {{ date(lease.startDate) }} –
                      {{ lease.endDate ? date(lease.endDate) : t('home.open') }}
                    </dd>
                    @for (component of lease.rent; track $index) {
                      <dt>{{ t('components.' + component.type) }}</dt>
                      <dd>{{ money(component.amount) }}</dd>
                    }
                    <dt class="total">{{ t('home.rentTotal') }}</dt>
                    <dd class="total" data-testid="portal-rent-total">
                      {{ money(lease.rentTotal) }}
                    </dd>
                    @if (lease.deposit; as deposit) {
                      <dt>{{ t('home.deposit') }}</dt>
                      <dd>{{ money(deposit.amount) }}</dd>
                    }
                    @if (balances.hasValue() && balances.value()[lease.id] !== undefined) {
                      <dt>{{ t('home.balance') }}</dt>
                      <dd data-testid="portal-balance" [class.due]="balances.value()[lease.id] > 0">
                        {{ balanceText(balances.value()[lease.id], t) }}
                      </dd>
                    }
                  </dl>
                  <ot-portal-keys [leaseId]="lease.id" />
                </mat-card-content>
                <mat-card-actions>
                  <a
                    matButton
                    [routerLink]="['/portal/leases', lease.id, 'account']"
                    data-testid="portal-account-link"
                  >
                    {{ t('home.account') }}
                  </a>
                </mat-card-actions>
              </mat-card>
            }
          }
          <!-- Per WEG the house money accounts and the next meeting (requirement 215). -->
          @for (c of ownerCommunities(); track c.id) {
            <mat-card
              appearance="outlined"
              class="card"
              [attr.data-testid]="'portal-home-community-' + c.id"
            >
              <mat-card-header>
                <mat-icon matCardAvatar>apartment</mat-icon>
                <mat-card-title>{{ c.name }}</mat-card-title>
                <mat-card-subtitle>{{ c.propertyName }}</mat-card-subtitle>
              </mat-card-header>
              <mat-card-content>
                @if (c.accounts.length) {
                  <dl class="facts">
                    @for (a of c.accounts; track a.id) {
                      <dt>{{ a.unitName }} · {{ a.reference }}</dt>
                      <dd
                        [class.due]="a.balance > 0"
                        [attr.data-testid]="'portal-home-balance-' + a.id"
                      >
                        {{ accountBalance(a.balance, t) }}
                      </dd>
                    }
                  </dl>
                }
                <p class="meeting" data-testid="portal-home-meeting">
                  @if (c.nextMeeting; as m) {
                    {{
                      t('home.community.nextMeeting', {
                        date: meetingDate(m.startsAt),
                        place: m.place,
                      })
                    }}
                  } @else {
                    {{ t('home.community.noMeeting') }}
                  }
                </p>
              </mat-card-content>
              <mat-card-actions>
                <a matButton [routerLink]="['/portal/communities', c.id]">
                  {{ t('home.community.open') }}
                </a>
                @if (c.nextMeeting?.invitationDocumentId; as invitation) {
                  <button
                    matButton
                    type="button"
                    data-testid="portal-home-invitation"
                    (click)="downloadInvitation(invitation)"
                  >
                    <mat-icon>download</mat-icon>
                    {{ t('home.community.invitation') }}
                  </button>
                }
              </mat-card-actions>
            </mat-card>
          }
        </div>
        <div>
          <section class="section first">
            <ot-section-header>
              <h2>{{ t('home.documents') }}</h2>
              <a matButton routerLink="/portal/documents">{{ t('home.allDocuments') }}</a>
            </ot-section-header>
            @if (documents.hasValue()) {
              @if (documents.value().items.length === 0) {
                <ot-empty-state [text]="t('documents.empty')" />
              }
              <ul class="ot-card-list">
                @for (document of documents.value().items; track document.id) {
                  <li>
                    <div class="ot-list-card">
                      <mat-icon aria-hidden="true">{{ icon(document.category) }}</mat-icon>
                      <span class="ot-list-card-body">
                        <span class="ot-list-card-title">{{
                          document.description ?? document.fileName
                        }}</span>
                        <span class="ot-list-card-meta">{{ instant(document.sharedAt) }}</span>
                      </span>
                      <span class="ot-list-card-end"
                        ><button
                          matIconButton
                          type="button"
                          [attr.aria-label]="t('documents.download')"
                          [matTooltip]="t('documents.download')"
                          (click)="download(document)"
                        >
                          <mat-icon>download</mat-icon>
                        </button></span
                      >
                    </div>
                  </li>
                }
              </ul>
            }
          </section>

          <section class="section">
            <ot-section-header>
              <h2>{{ t('home.tickets') }}</h2>
              <a matButton="filled" routerLink="/portal/tickets/new" data-testid="portal-report">
                <mat-icon>add</mat-icon>
                {{ t('tickets.report') }}
              </a>
            </ot-section-header>
            @if (openTickets().length === 0) {
              <ot-empty-state [text]="t('home.noOpenTickets')" />
            }
            <ul class="ot-card-list">
              @for (ticket of openTickets(); track ticket.id) {
                <li>
                  <a class="ot-list-card" [routerLink]="['/portal/tickets', ticket.id]">
                    <mat-icon aria-hidden="true">build</mat-icon>
                    <span class="ot-list-card-body">
                      <span class="ot-list-card-title">{{ ticket.title }}</span>
                      <span class="ot-list-card-meta">{{ placeOf(ticket) }}</span>
                    </span>
                    <span class="ot-list-card-end"
                      ><ot-status
                        [value]="ticket.status"
                        [hint]="t('ticketStatusHints.' + ticket.status)"
                        >{{ t('ticketStatuses.' + ticket.status) }}</ot-status
                      ></span
                    >
                  </a>
                </li>
              }
            </ul>
          </section>
        </div>
      </div>
      @if (me.hasValue() && me.value().owner) {
        <ot-donation-notice />
      }
    </ng-container>
  `,
  styles: `
    h1 {
      margin-bottom: 0;
    }
    .subtitle {
      color: var(--mat-sys-on-surface-variant);
    }
    .card {
      margin-bottom: var(--ot-space-4);
    }
    .facts {
      display: grid;
      grid-template-columns: auto auto;
      justify-content: start;
      column-gap: var(--ot-space-5);
      row-gap: var(--ot-space-1);
      margin: 0;
    }
    dd {
      margin: 0;
      text-align: right;
    }
    .total {
      font-weight: 600;
    }
    .due {
      color: var(--mat-sys-error);
      font-weight: 600;
    }
    .section {
      margin-top: var(--ot-space-5);
    }
    .section.first h2 {
      margin-top: 0;
    }
    .first {
      margin-top: 0;
    }
    .meeting {
      margin: var(--ot-space-3) 0 0;
    }
  `,
})
export class PortalHomePage {
  private readonly session = inject(SessionService);
  /** Owners without lease read the owner chapter of the portal help. */
  protected readonly helpChapter = computed(() =>
    this.session.portalRole() === 'OWNER' ? 'portal-owner' : 'portal-tenant',
  );
  private readonly api = inject(Api);
  private readonly transloco = inject(TranslocoService);

  protected readonly auth = inject(AuthService);
  protected readonly me = resource({ loader: () => this.api.invoke(getPortalMe) });
  protected readonly leases = resource({ loader: () => this.api.invoke(listPortalLeases) });
  protected readonly balances = resource({
    params: () =>
      this.leases.hasValue() ? { ids: this.leases.value().map((l) => l.id) } : undefined,
    loader: async ({ params }) => {
      const accounts = await Promise.all(
        params.ids.map((id) => this.api.invoke(getPortalLeaseAccount, { id })),
      );
      return Object.fromEntries(params.ids.map((id, i) => [id, accounts[i].balance])) as Record<
        number,
        number
      >;
    },
  });
  /** The owner's communities with balances and the next meeting; not loaded for tenants. */
  protected readonly communities = resource({
    params: () => (this.me.hasValue() && this.me.value().owner ? {} : undefined),
    loader: () => this.api.invoke(listPortalCommunities),
  });
  protected readonly ownerCommunities = computed(() =>
    this.communities.hasValue() ? this.communities.value() : [],
  );
  /** The general owner card is for owners without a WEG (once the communities are known). */
  protected readonly withoutCommunity = computed(
    () => !this.communities.isLoading() && this.ownerCommunities().length === 0,
  );
  protected readonly documents = resource({
    loader: () => this.api.invoke(listPortalDocuments, { page: 0, size: 5 }),
  });
  private readonly tickets = resource({ loader: () => this.api.invoke(listPortalTickets) });
  /** Open requests to report meter readings (requirement 060). */
  protected readonly readingRequests = resource({
    loader: () => this.api.invoke(listPortalReadingRequests),
  });
  /** The open requests, one per reading date and deadline (several units or meters ask for the same). */
  protected readonly readingNotices = computed(() => {
    const requests = this.readingRequests.hasValue() ? this.readingRequests.value() : [];
    const seen = new Set<string>();
    return requests.filter((r) => {
      const key = `${r.readingDate}|${r.deadline}`;
      if (seen.has(key)) {
        return false;
      }
      seen.add(key);
      return true;
    });
  });
  protected readonly openTickets = () =>
    this.tickets.hasValue() ? this.tickets.value().filter(isOpen) : [];

  protected readonly icon = documentIcon;
  protected readonly placeOf = place;

  protected unitNames(units: readonly { name: string }[]): string {
    return units.map((u) => u.name).join(', ');
  }

  protected date(value: string | null | undefined): string {
    return formatDate(value, this.transloco.getActiveLang());
  }

  protected instant(value: string | null | undefined): string {
    return formatInstantDate(value, this.transloco.getActiveLang());
  }

  protected money(value: number): string {
    return formatMoney(value, this.transloco.getActiveLang());
  }

  protected balanceText(balance: number, t: (key: string, params?: object) => string): string {
    if (balance > 0) {
      return t('home.balanceDue', { amount: this.money(balance) });
    }
    if (balance < 0) {
      return t('home.balanceCredit', { amount: this.money(-balance) });
    }
    return t('home.balanceSettled');
  }

  /** "Due 295.00 €", "Credit 10.00 €" or "Settled" for a unit account. */
  protected accountBalance(balance: number, t: (key: string, params?: object) => string): string {
    if (balance > 0) {
      return t('home.community.due', { amount: this.money(balance) });
    }
    if (balance < 0) {
      return t('home.community.credit', { amount: this.money(-balance) });
    }
    return t('home.community.settled');
  }

  /** "Thu, 12 March 2027, 18:00" in Berlin time. */
  protected meetingDate(value: string): string {
    return new Intl.DateTimeFormat(dateLocale(this.transloco.getActiveLang()), {
      weekday: 'short',
      day: 'numeric',
      month: 'long',
      year: 'numeric',
      hour: '2-digit',
      minute: '2-digit',
      timeZone: 'Europe/Berlin',
    }).format(new Date(value));
  }

  protected async downloadInvitation(documentId: number): Promise<void> {
    const content = await this.api.invoke(downloadPortalDocument, { id: documentId });
    saveFile(content, 'Einladung.pdf');
  }

  protected download(document: PortalDocumentResponse): void {
    void downloadShared(this.api, document);
  }
}
