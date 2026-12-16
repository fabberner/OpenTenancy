import { DestroyRef, Injectable, Provider, inject } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { DateAdapter, MAT_DATE_FORMATS, MatDateFormats } from '@angular/material/core';
import { TranslocoService } from '@jsverse/transloco';

import { dateLocale } from '../format';

/**
 * Date pickers on the ISO strings the forms and the API use ("2030-03-01"), so that no form changes its value type.
 * Shown and typed in the format of the UI language: German 01.03.2030, English (British) 01/03/2030; ISO is accepted
 * when typing as well. An empty field has the value "", like the browser's date input before.
 */
export const ISO_DATE_FORMATS: MatDateFormats = {
  parse: { dateInput: 'date' },
  display: {
    dateInput: 'date',
    monthYearLabel: 'monthYear',
    dateA11yLabel: 'long',
    monthYearA11yLabel: 'monthYearLong',
  },
};

const ISO_DATE = /^(\d{4})-(\d{2})-(\d{2})$/;
const DAY_MONTH_YEAR = /^(\d{1,2})[./-](\d{1,2})[./-](\d{4})$/;
const INVALID = 'invalid';

function pad(value: number, length = 2): string {
  return String(value).padStart(length, '0');
}

/** Days of a month (month 0–11). */
function daysInMonth(year: number, month: number): number {
  return new Date(Date.UTC(year, month + 1, 0)).getUTCDate();
}

@Injectable()
export class IsoDateAdapter extends DateAdapter<string> {
  constructor() {
    super();
    const transloco = inject(TranslocoService);
    this.setLocale(transloco.getActiveLang());
    transloco.langChanges$
      .pipe(takeUntilDestroyed(inject(DestroyRef)))
      .subscribe((language) => this.setLocale(language));
  }

  /** Locale for Intl: British English, so that the day comes first like in German. */
  protected get intlLocale(): string {
    return dateLocale(this.locale);
  }

  /** Year, month (0–11) and day of a valid value. */
  protected parts(date: string): [number, number, number] {
    const [, y, m, d] = ISO_DATE.exec(date)!;
    return [Number(y), Number(m) - 1, Number(d)];
  }

  protected toUtc(date: string): Date {
    const [y, m, d] = this.parts(date);
    return new Date(Date.UTC(y, m, d));
  }

  protected fromParts(year: number, month: number, day: number): string {
    return `${pad(year, 4)}-${pad(month + 1)}-${pad(day)}`;
  }

  getYear(date: string): number {
    return this.parts(date)[0];
  }

  getMonth(date: string): number {
    return this.parts(date)[1];
  }

  getDate(date: string): number {
    return this.parts(date)[2];
  }

  getDayOfWeek(date: string): number {
    return this.toUtc(date).getUTCDay();
  }

  getMonthNames(style: 'long' | 'short' | 'narrow'): string[] {
    const format = new Intl.DateTimeFormat(this.intlLocale, { month: style, timeZone: 'UTC' });
    return Array.from({ length: 12 }, (_, m) => format.format(new Date(Date.UTC(2017, m, 1))));
  }

  getDateNames(): string[] {
    return Array.from({ length: 31 }, (_, i) => String(i + 1));
  }

  getDayOfWeekNames(style: 'long' | 'short' | 'narrow'): string[] {
    const format = new Intl.DateTimeFormat(this.intlLocale, { weekday: style, timeZone: 'UTC' });
    // 1 January 2017 was a Sunday.
    return Array.from({ length: 7 }, (_, i) => format.format(new Date(Date.UTC(2017, 0, i + 1))));
  }

  getYearName(date: string): string {
    return String(this.getYear(date));
  }

  /** Weeks start on Monday in Germany and in British English. */
  getFirstDayOfWeek(): number {
    return 1;
  }

  getNumDaysInMonth(date: string): number {
    const [y, m] = this.parts(date);
    return daysInMonth(y, m);
  }

  clone(date: string): string {
    return date;
  }

  createDate(year: number, month: number, date: number): string {
    return this.fromParts(year, month, date);
  }

  today(): string {
    const now = new Date();
    return this.fromParts(now.getFullYear(), now.getMonth(), now.getDate());
  }

  parse(value: unknown): string | null {
    if (typeof value !== 'string' || value.trim() === '') {
      return null;
    }
    const text = value.trim();
    const iso = ISO_DATE.exec(text);
    if (iso) {
      return this.checked(Number(iso[1]), Number(iso[2]) - 1, Number(iso[3]));
    }
    const dmy = DAY_MONTH_YEAR.exec(text);
    return dmy ? this.checked(Number(dmy[3]), Number(dmy[2]) - 1, Number(dmy[1])) : INVALID;
  }

  format(date: string, displayFormat: unknown): string {
    if (!this.isValid(date)) {
      return '';
    }
    const options: Record<string, Intl.DateTimeFormatOptions> = {
      date: { day: '2-digit', month: '2-digit', year: 'numeric' },
      monthYear: { month: 'short', year: 'numeric' },
      long: { day: 'numeric', month: 'long', year: 'numeric' },
      monthYearLong: { month: 'long', year: 'numeric' },
    };
    return new Intl.DateTimeFormat(this.intlLocale, {
      ...(options[displayFormat as string] ?? options['date']),
      timeZone: 'UTC',
    }).format(this.toUtc(date));
  }

  addCalendarYears(date: string, years: number): string {
    return this.addCalendarMonths(date, years * 12);
  }

  addCalendarMonths(date: string, months: number): string {
    const [y, m, d] = this.parts(date);
    const target = new Date(Date.UTC(y, m + months, 1));
    const year = target.getUTCFullYear();
    const month = target.getUTCMonth();
    // The 31st becomes the last day of a shorter month, like the native adapter.
    return this.fromParts(year, month, Math.min(d, daysInMonth(year, month)));
  }

  addCalendarDays(date: string, days: number): string {
    const result = this.toUtc(date);
    result.setUTCDate(result.getUTCDate() + days);
    return this.fromParts(result.getUTCFullYear(), result.getUTCMonth(), result.getUTCDate());
  }

  toIso8601(date: string): string {
    return date;
  }

  /** Every string counts as a date instance, so that invalid input is reported as a parse error. */
  isDateInstance(obj: unknown): boolean {
    return typeof obj === 'string';
  }

  isValid(date: string): boolean {
    if (!ISO_DATE.test(date)) {
      return false;
    }
    const [y, m, d] = this.parts(date);
    return m >= 0 && m < 12 && d >= 1 && d <= daysInMonth(y, m);
  }

  invalid(): string {
    return INVALID;
  }

  /** Empty and missing values are no date, valid values are kept, everything else is invalid. */
  override deserialize(value: unknown): string | null {
    if (value === null || value === undefined || value === '') {
      return null;
    }
    return typeof value === 'string' && this.isValid(value) ? value : this.invalid();
  }

  /** An empty field is "" (not null), like the browser's date input the forms were written for. */
  override getValidDateOrNull(obj: unknown): string | null {
    return typeof obj === 'string' && this.isValid(obj) ? obj : '';
  }

  private checked(year: number, month: number, day: number): string {
    const date = this.fromParts(year, month, day);
    return this.isValid(date) ? date : INVALID;
  }
}

const ISO_MONTH = /^(\d{4})-(\d{2})$/;
const MONTH_YEAR = /^(\d{1,2})[./-](\d{4})$/;

/**
 * Month fields ("2030-03"): shown as 03.2030 (German) or 03/2030 (English); the calendar starts with the years and
 * closes when a month is chosen (`otMonthPicker`).
 */
@Injectable()
export class IsoMonthAdapter extends IsoDateAdapter {
  protected override parts(date: string): [number, number, number] {
    const [, y, m] = ISO_MONTH.exec(date)!;
    return [Number(y), Number(m) - 1, 1];
  }

  protected override fromParts(year: number, month: number): string {
    return `${pad(year, 4)}-${pad(month + 1)}`;
  }

  override parse(value: unknown): string | null {
    if (typeof value !== 'string' || value.trim() === '') {
      return null;
    }
    const text = value.trim();
    const iso = ISO_MONTH.exec(text);
    const my = MONTH_YEAR.exec(text);
    const [year, month] = iso
      ? [Number(iso[1]), Number(iso[2])]
      : my
        ? [Number(my[2]), Number(my[1])]
        : [0, 0];
    return month >= 1 && month <= 12 ? this.fromParts(year, month - 1) : this.invalid();
  }

  override format(date: string, displayFormat: unknown): string {
    if (!this.isValid(date)) {
      return '';
    }
    if (displayFormat === 'date') {
      const [y, m] = this.parts(date);
      return `${pad(m + 1)}${this.locale === 'de' ? '.' : '/'}${y}`;
    }
    return super.format(date, displayFormat);
  }

  override isValid(date: string): boolean {
    const match = ISO_MONTH.exec(date);
    return !!match && Number(match[2]) >= 1 && Number(match[2]) <= 12;
  }

  override addCalendarDays(date: string): string {
    return date;
  }
}

/** Providers of the date pickers, for the application and the unit tests. */
export function provideIsoDateAdapter(): Provider[] {
  return [
    { provide: DateAdapter, useClass: IsoDateAdapter },
    { provide: MAT_DATE_FORMATS, useValue: ISO_DATE_FORMATS },
  ];
}
