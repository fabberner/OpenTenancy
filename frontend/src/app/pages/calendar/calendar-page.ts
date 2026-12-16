import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  resource,
  signal,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatSelectModule } from '@angular/material/select';
import { MatTooltipModule } from '@angular/material/tooltip';
import { Router } from '@angular/router';
import { TranslocoDirective } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';

import { Api } from '../../api/api';
import { getCalendar } from '../../api/fn/appointments/get-calendar';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { PropertyOptions } from '../../core/list/property-options';
import { HelpLink } from '../../help/help-link';
import {
  AppointmentDialog,
  AppointmentDialogData,
  AppointmentDialogResult,
} from './appointment-dialog';
import { CalendarEntry, entriesByDay, isoDay, monthDays, weekDays } from './calendar';
import { dialogSize } from '../../core/dialog/dialog-size';
import { PageHeader } from '../../core/layout/page-header';
import { ViewSwitch } from '../../core/list/view-switch';
import { FilterChip, ToggleChip, signalFilter } from '../../core/list/list-toolbar';
import { Truncated } from '../../core/layout/truncated';

type View = 'month' | 'week';

/**
 * Operations › Calendar (requirement 177, decision 482): appointments with my due tasks and the inspections due, as
 * month or week; on phones as a list of the days with entries.
 */
@Component({
  selector: 'ot-calendar-page',
  imports: [
    Truncated,
    FilterChip,
    ToggleChip,
    ViewSwitch,
    PageHeader,
    HelpLink,
    MatButtonModule,
    MatButtonToggleModule,
    MatIconModule,
    MatSelectModule,
    MatTooltipModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      <ot-page-header>
        <div class="ot-title">
          <h1>{{ t('appointments.calendar') }}</h1>
          <ot-help-link chapter="calendar" anchor="calendar" />
        </div>
        <ng-container ngProjectAs="[pageHeaderActions]">
          @if (currentUser.canEditTasks()) {
            <button
              matButton="filled"
              type="button"
              (click)="create()"
              data-testid="appointment-create"
            >
              <mat-icon>add</mat-icon>{{ t('appointments.create') }}
            </button>
          }
        </ng-container>
      </ot-page-header>
      <div class="toolbar">
        <button
          matIconButton
          type="button"
          (click)="move(-1)"
          [attr.aria-label]="t('appointments.previous')"
          [matTooltip]="t('appointments.previous')"
          data-testid="calendar-previous"
        >
          <mat-icon>chevron_left</mat-icon>
        </button>
        <button matButton type="button" (click)="reference.set(now())" data-testid="calendar-today">
          {{ t('appointments.today') }}
        </button>
        <button
          matIconButton
          type="button"
          (click)="move(1)"
          [attr.aria-label]="t('appointments.next')"
          [matTooltip]="t('appointments.next')"
          data-testid="calendar-next"
        >
          <mat-icon>chevron_right</mat-icon>
        </button>
        <h2 class="range" data-testid="calendar-range">{{ rangeLabel(lang) }}</h2>
        <span class="spacer"></span>
        <!-- Requirement 193: the filters as chips like in the lists. -->
        <ot-toggle-chip
          [list]="filters"
          name="mine"
          [label]="t('appointments.mine')"
          testId="calendar-mine"
        />
        <ot-filter-chip
          [list]="filters"
          name="propertyId"
          [label]="t('appointments.property')"
          [options]="propertyOptions.options()"
          testId="calendar-property"
        />
        <ot-view-switch
          [options]="[
            {
              value: 'month',
              icon: 'calendar_view_month',
              label: t('appointments.month'),
              testId: 'calendar-month',
            },
            {
              value: 'week',
              icon: 'view_week',
              label: t('appointments.week'),
              testId: 'calendar-week',
            },
          ]"
          [value]="view()"
          (valueChange)="view.set($any($event))"
          [label]="t('appointments.view')"
        />
      </div>

      <div class="grid" [class.week]="view() === 'week'" data-testid="calendar-grid">
        @for (name of weekdayNames(lang); track name) {
          <div class="weekday">{{ name }}</div>
        }
        @for (day of days(); track day.iso) {
          <div
            class="day"
            [class.other]="!day.inMonth"
            [class.today]="day.iso === todayIso"
            [attr.data-testid]="'calendar-day-' + day.iso"
          >
            <div class="date">{{ day.date.getDate() }}</div>
            @for (e of day.entries; track e.key) {
              <button
                type="button"
                class="entry"
                [class]="'entry entry-' + e.kind"
                [class.cancelled]="e.cancelled"
                (click)="open(e)"
                [attr.data-testid]="'calendar-entry-' + e.key"
              >
                <mat-icon inline>{{ icon(e) }}</mat-icon>
                @if (e.time) {
                  <span class="time">{{ e.time }}</span>
                }
                <span class="text" otTruncated>{{ e.title }}</span>
              </button>
            }
          </div>
        }
      </div>

      <ul class="list" data-testid="calendar-list">
        @for (day of days(); track day.iso) {
          @if (day.entries.length) {
            <li>
              <strong>{{
                day.date.toLocaleDateString(lang, {
                  weekday: 'short',
                  day: 'numeric',
                  month: 'short',
                })
              }}</strong>
              @for (e of day.entries; track e.key) {
                <button
                  type="button"
                  class="entry"
                  [class.cancelled]="e.cancelled"
                  (click)="open(e)"
                >
                  <mat-icon inline>{{ icon(e) }}</mat-icon>
                  @if (e.time) {
                    <span class="time">{{ e.time }}</span>
                  }
                  <span class="text" otTruncated>{{ e.title }}</span>
                </button>
              }
            </li>
          }
        } @empty {
          <li class="hint">{{ t('appointments.empty') }}</li>
        }
      </ul>
    </ng-container>
  `,
  styles: `
    @use 'breakpoints' as bp;
    .header,
    .toolbar {
      display: flex;
      align-items: center;
      gap: var(--ot-space-2);
      flex-wrap: wrap;
    }
    .spacer {
      flex: 1;
    }
    .range {
      margin: 0 var(--ot-space-2);
      font: var(--mat-sys-title-medium);
    }
    .property {
      width: 200px;
    }
    .grid {
      display: grid;
      grid-template-columns: repeat(7, minmax(0, 1fr));
      border-top: 1px solid var(--mat-sys-outline-variant);
      border-left: 1px solid var(--mat-sys-outline-variant);
      margin-top: var(--ot-space-3);
    }
    .weekday {
      padding: var(--ot-space-1) var(--ot-space-2);
      font: var(--mat-sys-label-medium);
      color: var(--mat-sys-on-surface-variant);
      border-right: 1px solid var(--mat-sys-outline-variant);
      border-bottom: 1px solid var(--mat-sys-outline-variant);
    }
    .day {
      min-height: 96px;
      padding: var(--ot-space-1);
      border-right: 1px solid var(--mat-sys-outline-variant);
      border-bottom: 1px solid var(--mat-sys-outline-variant);
      display: flex;
      flex-direction: column;
      gap: 2px;
      min-width: 0;
    }
    .grid.week .day {
      min-height: 320px;
    }
    .day.other {
      background: var(--mat-sys-surface-container-low);
      color: var(--mat-sys-on-surface-variant);
    }
    .day.today .date {
      background: var(--mat-sys-primary);
      color: var(--mat-sys-on-primary);
      border-radius: 50%;
      width: 24px;
      text-align: center;
    }
    .entry {
      display: flex;
      align-items: center;
      gap: var(--ot-space-1);
      width: 100%;
      text-align: left;
      border: none;
      border-radius: 6px;
      padding: 2px var(--ot-space-1);
      font: var(--mat-sys-body-small);
      cursor: pointer;
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;
      background: var(--mat-sys-secondary-container);
      color: var(--mat-sys-on-secondary-container);
    }
    .entry-TASK,
    .entry-INSPECTION {
      background: var(--mat-sys-surface-container-high);
      color: var(--mat-sys-on-surface);
    }
    .entry.cancelled {
      text-decoration: line-through;
      opacity: 0.7;
    }
    .time {
      font-weight: 600;
      flex: none;
    }
    .entry mat-icon {
      flex: none;
      width: 16px;
      height: 16px;
      font-size: 16px;
      overflow: hidden;
    }
    .text {
      flex: 1 1 auto;
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;
      min-width: 0;
    }
    .list {
      display: none;
      list-style: none;
      padding: 0;
    }
    .list li {
      display: flex;
      flex-direction: column;
      gap: var(--ot-space-1);
      margin-bottom: var(--ot-space-3);
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
    @include bp.content-below(27rem) {
      .grid {
        display: none;
      }
      .list {
        display: block;
      }
      .view {
        display: none;
      }
    }
  `,
})
export class CalendarPage {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly router = inject(Router);
  protected readonly currentUser = inject(CurrentUserService);
  protected readonly propertyOptions = inject(PropertyOptions);

  protected readonly view = signal<View>('month');
  protected readonly mine = signal(false);
  protected readonly propertyId = signal<number | null>(null);
  /** The filters as chips (requirement 193). */
  protected readonly filters = signalFilter({
    mine: Object.assign(() => (this.mine() ? 'true' : null), {
      set: (value: string | null) => this.mine.set(value === 'true'),
    }),
    propertyId: Object.assign(
      () => {
        const id = this.propertyId();
        return id === null ? null : String(id);
      },
      { set: (value: string | null) => this.propertyId.set(value === null ? null : Number(value)) },
    ),
  });
  protected readonly reference = signal(this.now());
  protected readonly todayIso = isoDay(new Date());

  private readonly dates = computed(() =>
    this.view() === 'week' ? weekDays(this.reference()) : monthDays(this.reference()),
  );
  protected readonly calendar = resource({
    params: () => {
      const dates = this.dates();
      return {
        from: isoDay(dates[0]),
        to: isoDay(dates.at(-1)!),
        mine: this.mine(),
        ...(this.propertyId() ? { propertyId: this.propertyId()! } : {}),
      };
    },
    loader: ({ params }) => this.api.invoke(getCalendar, params),
  });
  protected readonly days = computed(() => {
    const value = this.calendar.hasValue() ? this.calendar.value() : null;
    const entries = entriesByDay(value?.appointments ?? [], value?.days ?? []);
    const month = this.reference().getMonth();
    return this.dates().map((date) => ({
      date,
      iso: isoDay(date),
      inMonth: this.view() === 'week' || date.getMonth() === month,
      entries: entries.get(isoDay(date)) ?? [],
    }));
  });

  protected now(): Date {
    return new Date();
  }

  protected move(step: number): void {
    const ref = new Date(this.reference());
    if (this.view() === 'week') {
      ref.setDate(ref.getDate() + 7 * step);
    } else {
      ref.setDate(1);
      ref.setMonth(ref.getMonth() + step);
    }
    this.reference.set(ref);
  }

  protected rangeLabel(lang: string): string {
    const dates = this.dates();
    if (this.view() === 'week') {
      const first = dates[0].toLocaleDateString(lang, { day: 'numeric', month: 'short' });
      const last = dates[6].toLocaleDateString(lang, {
        day: 'numeric',
        month: 'short',
        year: 'numeric',
      });
      return `${first} – ${last}`;
    }
    return this.reference().toLocaleDateString(lang, { month: 'long', year: 'numeric' });
  }

  protected weekdayNames(lang: string): string[] {
    return weekDays(new Date(2026, 0, 5)).map((d) =>
      d.toLocaleDateString(lang, { weekday: 'short' }),
    );
  }

  protected icon(entry: CalendarEntry): string {
    switch (entry.kind) {
      case 'TASK':
        return 'task_alt';
      case 'INSPECTION':
        return 'fact_check';
      default:
        return entry.cancelled ? 'event_busy' : 'event';
    }
  }

  protected async create(): Promise<void> {
    await this.edit({
      ...(this.propertyId() ? { links: { propertyId: this.propertyId()! } } : {}),
    });
  }

  protected async open(entry: CalendarEntry): Promise<void> {
    if (entry.appointment && this.currentUser.canEditTasks()) {
      await this.edit({ appointment: entry.appointment });
    } else if (entry.kind !== 'APPOINTMENT') {
      void this.router.navigate([entry.kind === 'TASK' ? '/tasks' : '/inspections']);
    }
  }

  private async edit(data: AppointmentDialogData): Promise<void> {
    const result = await firstValueFrom(
      this.dialog
        .open<AppointmentDialog, AppointmentDialogData, AppointmentDialogResult>(
          AppointmentDialog,
          {
            data,
            ...dialogSize('m'),
          },
        )
        .afterClosed(),
    );
    if (result) {
      this.calendar.reload();
    }
  }
}
