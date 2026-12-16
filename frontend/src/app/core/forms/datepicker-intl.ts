import { Directive, Injectable, inject } from '@angular/core';
import { MatDatepickerIntl, MatDatepickerModule } from '@angular/material/datepicker';
import { TranslocoService } from '@jsverse/transloco';

/**
 * Translates the labels of the date pickers (buttons, screen reader texts; keys `datepicker.*`) for the whole
 * application. Created by `DatepickerLabels` with the first date field, so that the date picker code stays out of
 * the start bundle.
 */
@Injectable({ providedIn: 'root' })
export class DatepickerTranslation {
  private readonly intl = inject(MatDatepickerIntl);
  private readonly transloco = inject(TranslocoService);

  constructor() {
    this.intl.formatYearRangeLabel = (start, end) =>
      this.transloco.translate('datepicker.yearRange', { start, end });
    this.transloco.selectTranslation().subscribe(() => this.translate());
  }

  private translate(): void {
    const t = (key: string) => this.transloco.translate(`datepicker.${key}`);
    Object.assign(this.intl, {
      calendarLabel: t('calendar'),
      openCalendarLabel: t('openCalendar'),
      closeCalendarLabel: t('closeCalendar'),
      prevMonthLabel: t('previousMonth'),
      nextMonthLabel: t('nextMonth'),
      prevYearLabel: t('previousYear'),
      nextYearLabel: t('nextYear'),
      prevMultiYearLabel: t('previousYears'),
      nextMultiYearLabel: t('nextYears'),
      switchToMonthViewLabel: t('chooseDate'),
      switchToMultiYearViewLabel: t('chooseMonthAndYear'),
      startDateLabel: t('startDate'),
      endDateLabel: t('endDate'),
      comparisonDateLabel: t('comparisonDate'),
    });
    this.intl.changes.next();
  }
}

/** On every calendar toggle: makes sure the labels are translated. */
// Matches Material's toggle element on purpose, so that no template needs an extra attribute.
// eslint-disable-next-line @angular-eslint/directive-selector
@Directive({ selector: 'mat-datepicker-toggle' })
export class DatepickerLabels {
  constructor() {
    inject(DatepickerTranslation);
  }
}

/** What a component with date fields imports: the Material date picker with translated labels. */
export const DATE_PICKER = [MatDatepickerModule, DatepickerLabels] as const;
