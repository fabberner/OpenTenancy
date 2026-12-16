import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  resource,
  signal,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { RouterLink } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import {
  Api,
  DashboardResponse,
  DeadlineResponse,
  finishSetup,
  getDashboard,
  getDashboardCharts,
  getSetup,
  listProperties,
} from '../../api';
import { MatDialog } from '@angular/material/dialog';
import { confirm } from '../../core/dialog/confirm-dialog';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { SETUP_STEPS } from '../setup/setup-steps';
import { AuthService } from '../../core/auth/auth.service';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { SessionService } from '../../core/auth/session.service';
import { ChartSeries, OtChart } from '../../core/charts/chart';
import { dateLocale, formatDate, formatDecimal, formatMoney } from '../../core/format';
import { TaskBadgeService } from '../tasks/task-badge.service';
import {
  TodoLevel,
  attentionCount,
  deadlineDays,
  firstName,
  greetingKey,
  todoItems,
} from './dashboard-todo';
import { taskTitle } from '../tasks/tasks';
import { HelpLink } from '../../help/help-link';
import { monthLabel } from '../reports/reports';
import { DonationNotice } from '../../core/donation/donation';
import { OperatingProblems } from '../../core/problems/operating-problems';
import { Notice } from '../../core/layout/notice';
import { EmptyState } from '../../core/layout/empty-state';
import { PageHeader } from '../../core/layout/page-header';
import { FilterChip, FilterOption, signalFilter } from '../../core/list/list-toolbar';

/** Remembers the property filter per browser (a convenience; the dashboard works without it). */
const PROPERTY_KEY = 'ot.dashboard.propertyId';
const PROPERTY_CHOICES = 100;

function storedProperty(): number | null {
  try {
    const value = localStorage.getItem(PROPERTY_KEY);
    return value ? Number(value) : null;
  } catch {
    return null;
  }
}

function storeProperty(id: number | null): void {
  try {
    if (id === null) {
      localStorage.removeItem(PROPERTY_KEY);
    } else {
      localStorage.setItem(PROPERTY_KEY, String(id));
    }
  } catch {
    // Storage blocked: the filter is simply not remembered.
  }
}

/**
 * Start page (requirements 021, 172): the key figures in one band, "To do" by urgency for what the user may work
 * on, the deadlines of the next 60 days by day, the charts of the last 12 months and the vacant units.
 */
@Component({
  selector: 'ot-dashboard-page',
  imports: [
    FilterChip,
    PageHeader,
    EmptyState,
    Notice,
    DonationNotice,
    OperatingProblems,
    RouterLink,
    MatButtonModule,
    MatCardModule,
    MatFormFieldModule,
    MatIconModule,
    MatProgressBarModule,
    MatSelectModule,
    TranslocoDirective,
    HelpLink,
    OtChart,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './dashboard-page.html',
  styleUrl: './dashboard-page.scss',
})
export class DashboardPage {
  private readonly api = inject(Api);

  protected readonly propertyId = signal<number | null>(storedProperty());
  protected readonly properties = resource({
    loader: async () =>
      (await this.api.invoke(listProperties, { size: PROPERTY_CHOICES, sort: 'name' })).items,
  });
  protected readonly dashboard = resource({
    params: () => ({ propertyId: this.propertyId() }),
    loader: ({ params }) =>
      this.api.invoke(getDashboard, params.propertyId ? { propertyId: params.propertyId } : {}),
  });
  protected readonly currentUser = inject(CurrentUserService);
  protected readonly session = inject(SessionService);
  private readonly transloco = inject(TranslocoService);
  private readonly auth = inject(AuthService);
  private readonly badges = inject(TaskBadgeService);
  private readonly dialog = inject(MatDialog);
  private readonly feedback = inject(SaveFeedback);

  /** The steps of the setup, loaded only while it is pending (requirement 222). */
  private readonly setup = resource({
    params: () => (this.session.setupPending() ? true : undefined),
    loader: () => this.api.invoke(getSetup),
  });
  /** "Setup: 2 of 4 steps done"; null until the steps are loaded. */
  protected readonly setupProgress = computed(() => {
    const steps = this.setup.hasValue() ? this.setup.value()?.steps : undefined;
    return steps
      ? {
          done: SETUP_STEPS.filter((step) => steps.includes(step)).length,
          total: SETUP_STEPS.length,
        }
      : null;
  });

  /** Hiding the card finishes the setup (decision 639); the assistant stays in the settings. */
  protected async hideSetup(): Promise<void> {
    const confirmed = await confirm(this.dialog, {
      titleKey: 'setup.card.hideTitle',
      messageKey: 'setup.card.hideConfirm',
      confirmKey: 'setup.card.hide',
    });
    if (!confirmed) {
      return;
    }
    try {
      await this.api.invoke(finishSetup);
      this.session.setSetupPending(false);
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.setup.reload());
    }
  }

  /** Icon of each level: colour and shape tell them apart (requirement 172). */
  protected readonly levelIcon: Record<TodoLevel, string> = {
    urgent: 'error',
    soon: 'schedule',
    review: 'visibility',
  };

  /** Whether the user may work on anything of "To do"; readers see figures and deadlines only (decision 461). */
  protected readonly mayWorkOnTodos = computed(
    () =>
      this.currentUser.canEditMasterData() ||
      this.currentUser.canEditTasks() ||
      this.currentUser.canEditAccounting() ||
      this.currentUser.canDecideRequests() ||
      this.currentUser.canUseDocumentInbox(),
  );

  /** The rows of "To do" (requirement 172). */
  protected readonly todos = computed(() =>
    this.dashboard.hasValue()
      ? todoItems(
          this.dashboard.value(),
          { openRequests: this.badges.openRequests(), documentInbox: this.badges.documentInbox() },
          {
            tickets: this.currentUser.canEditMasterData(),
            tasks: this.currentUser.canEditTasks(),
            accounting: this.currentUser.canEditAccounting(),
            requests: this.currentUser.canDecideRequests(),
            documentInbox: this.currentUser.canUseDocumentInbox(),
          },
          (params) => this.withProperty(params),
        )
      : [],
  );

  protected readonly attention = computed(() => attentionCount(this.todos()));

  /** The deadlines by day, statements of one year and lease ends of one day summed up (decision 462). */
  protected readonly deadlineDays = computed(() =>
    this.dashboard.hasValue() ? deadlineDays(this.dashboard.value().deadlines) : [],
  );

  protected readonly firstName = computed(() => firstName(this.auth.displayName()));
  /** Morning, day or evening when the page was opened. */
  protected readonly greeting = signal(greetingKey(new Date()));

  /** Today in words, e.g. "Sonntag, 6. Dezember 2026". */
  protected today(language: string): string {
    return new Intl.DateTimeFormat(dateLocale(language), {
      weekday: 'long',
      day: 'numeric',
      month: 'long',
      year: 'numeric',
      timeZone: 'Europe/Berlin',
    }).format(new Date());
  }

  /** The day of a group of deadlines, e.g. "Di., 8. Dez." */
  protected dayLabel(date: string, language: string): string {
    return new Intl.DateTimeFormat(dateLocale(language), {
      weekday: 'short',
      day: 'numeric',
      month: 'short',
      timeZone: 'UTC',
    }).format(new Date(`${date}T00:00:00Z`));
  }

  /** Vacant apartments and commercial units: the units the vacancy rate is about (decision 68). */
  protected vacantUnits(d: DashboardResponse): number {
    return d.vacancy.residentialVacant + d.vacancy.commercialVacant;
  }

  protected totalUnits(d: DashboardResponse): number {
    return d.vacancy.residentialUnits + d.vacancy.commercialUnits;
  }

  protected openTickets(d: DashboardResponse): number {
    return Object.values(d.tickets.openByStatus).reduce((sum, n) => sum + n, 0);
  }

  /** Charts of the last 12 months (requirement 068). */
  protected readonly charts = resource({
    params: () => ({ propertyId: this.propertyId() }),
    loader: ({ params }) =>
      this.api.invoke(
        getDashboardCharts,
        params.propertyId ? { propertyId: params.propertyId } : {},
      ),
  });
  protected readonly chartLabels = computed(() =>
    (this.charts.hasValue() ? (this.charts.value().vacancy ?? []) : []).map((m) =>
      monthLabel(m.month ?? '', this.transloco.getActiveLang()),
    ),
  );
  protected readonly vacancySeries = computed<ChartSeries[]>(() => [
    {
      label: this.transloco.translate('reports.letting.vacancyRate'),
      data: (this.charts.hasValue() ? (this.charts.value().vacancy ?? []) : []).map(
        (m) => m.rate ?? 0,
      ),
      color: 1,
    },
  ]);
  protected readonly moneySeries = computed<ChartSeries[]>(() => {
    if (!this.charts.hasValue()) {
      return [];
    }
    const t = (key: string) => this.transloco.translate(key);
    const finances = this.charts.value().finances ?? [];
    if (finances.length > 0) {
      return [
        { label: t('reports.finances.income'), data: finances.map((m) => m.income ?? 0), color: 1 },
        {
          label: t('reports.finances.expenses'),
          data: finances.map((m) => m.expenseTotal ?? 0),
          color: 2,
        },
      ];
    }
    const received = this.charts.value().received ?? [];
    return [
      {
        label: t('reports.rents.status.PAID'),
        data: received.map((m) => m.inTime ?? 0),
        color: 'good',
        stack: 'r',
      },
      {
        label: t('reports.rents.status.PAID_LATE'),
        data: received.map((m) => m.late ?? 0),
        color: 'warning',
        stack: 'r',
      },
      {
        label: t('reports.rents.status.MISSING'),
        data: received.map((m) => m.missing ?? 0),
        color: 'critical',
        stack: 'r',
      },
    ];
  });
  protected readonly formatDate = formatDate;
  protected readonly formatDecimal = formatDecimal;
  protected readonly formatMoney = formatMoney;

  /** The property filter as a chip (requirement 193). */
  protected readonly filters = signalFilter({
    propertyId: Object.assign(
      () => {
        const id = this.propertyId();
        return id === null ? null : String(id);
      },
      { set: (value: string | null) => this.choose(value === null ? null : Number(value)) },
    ),
  });
  protected readonly propertyOptions = computed<FilterOption[]>(() =>
    this.properties.hasValue()
      ? this.properties.value().map((p) => ({ value: String(p.id), label: p.name }))
      : [],
  );

  protected choose(propertyId: number | null): void {
    this.propertyId.set(propertyId);
    storeProperty(propertyId);
  }

  /** Query parameters that keep the property filter on the linked list. */
  protected withProperty(params: Record<string, string> = {}): Record<string, string> {
    const id = this.propertyId();
    return id ? { ...params, propertyId: String(id) } : params;
  }

  /** Translation key and parameters of a deadline's text. */
  protected deadlineText(d: DeadlineResponse): { key: string; params: Record<string, unknown> } {
    if (d.kind === 'TASK') {
      const generated = d.taskKind
        ? taskTitle({ kind: d.taskKind, subject: d.subject } as never)
        : null;
      return generated ?? { key: 'dashboard.deadlines.task', params: { title: d.title ?? '' } };
    }
    return {
      key: `dashboard.deadlines.${d.kind}`,
      params: { year: d.subject ?? '', reference: d.leaseReference ?? '' },
    };
  }

  protected deadlineLink(d: DeadlineResponse): unknown[] {
    switch (d.kind) {
      case 'STATEMENT':
        return ['/accounting/statements/deadlines'];
      case 'TASK':
        return d.leaseId ? ['/leases', d.leaseId] : ['/tasks'];
      default:
        return ['/leases', d.leaseId];
    }
  }
}
