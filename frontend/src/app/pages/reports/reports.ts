import { dateLocale } from '../../core/format';

/** The filter of the reports (requirement 068), kept in the URL. */
export interface ReportFilter {
  readonly propertyId: number | null;
  readonly ownerId: number | null;
  /** YYYY-MM or null for the default period of each report. */
  readonly from: string | null;
  readonly to: string | null;
  /** Comparison with the same months 1–3 years earlier (requirement 068, decision 609); null for none. */
  readonly compare?: number | null;
}

export const REPORT_TABS = ['letting', 'rents', 'costs', 'finances'] as const;
export type ReportTab = (typeof REPORT_TABS)[number];

export function isReportTab(value: string | null | undefined): value is ReportTab {
  return (REPORT_TABS as readonly string[]).includes(value ?? '');
}

/** Query parameters of a report request; empty values are left out. */
export function reportParams(filter: ReportFilter): {
  propertyId?: number;
  ownerId?: number;
  from?: string;
  to?: string;
} {
  return {
    ...(filter.propertyId ? { propertyId: filter.propertyId } : {}),
    ...(filter.ownerId ? { ownerId: filter.ownerId } : {}),
    ...(filter.from ? { from: filter.from } : {}),
    ...(filter.to ? { to: filter.to } : {}),
  };
}

/** Filter from the query parameters of the URL. */
export function filterFromQuery(query: Record<string, string | undefined>): ReportFilter {
  const id = (value: string | undefined) => (value && /^\d+$/.test(value) ? Number(value) : null);
  const month = (value: string | undefined) => (value && /^\d{4}-\d{2}$/.test(value) ? value : null);
  return {
    propertyId: id(query['propertyId']),
    ownerId: id(query['ownerId']),
    from: month(query['from']),
    to: month(query['to']),
    compare: query['compare'] && /^[1-3]$/.test(query['compare']) ? Number(query['compare']) : null,
  };
}

/** The choices of the comparison chip: none, 1, 2 or 3 years earlier. */
export const COMPARE_YEARS = [1, 2, 3] as const;

/** Whether two sets of report parameters are the same, so a change of the comparison does not reload a report. */
export function sameParams(a: ReturnType<typeof reportParams>, b: ReturnType<typeof reportParams>): boolean {
  return (
    a.propertyId === b.propertyId && a.ownerId === b.ownerId && a.from === b.from && a.to === b.to
  );
}

/** A month (YYYY-MM) shifted by whole years. */
export function shiftMonth(month: string, years: number): string {
  return `${Number(month.slice(0, 4)) + years}${month.slice(4, 7)}`;
}

/**
 * The same months a number of years earlier, from the months of the first answer, so that the default period of each
 * report works too; null without months.
 */
export function shiftedPeriod(
  months: readonly string[],
  years: number,
): { from: string; to: string } | null {
  if (months.length === 0) {
    return null;
  }
  return { from: shiftMonth(months[0], -years), to: shiftMonth(months.at(-1)!, -years) };
}

/** The name of an earlier period in the charts: its year, or "2024–2025" when it spans two years. */
export function periodYears(period: { from: string; to: string }): string {
  const from = period.from.slice(0, 4);
  const to = period.to.slice(0, 4);
  return from === to ? from : `${from}–${to}`;
}

/** The report of an earlier period of the comparison. */
export interface Comparison<T> {
  /** How many years earlier (1–3). */
  readonly years: number;
  /** The name of the period, e.g. "2025". */
  readonly label: string;
  readonly report: T;
}

/** The parameters of the comparison requests, or undefined (no request) without comparison or months. */
export function comparisonParams(
  filter: ReportFilter,
  months: readonly string[],
): { compare: number; months: readonly string[]; base: ReturnType<typeof reportParams> } | undefined {
  return filter.compare && months.length > 0
    ? { compare: filter.compare, months, base: reportParams({ ...filter, from: null, to: null }) }
    : undefined;
}

/** Loads the same report for the months shifted by 1 up to {@code compare} years. */
export function loadComparisons<T>(
  params: { compare: number; months: readonly string[]; base: ReturnType<typeof reportParams> },
  load: (params: ReturnType<typeof reportParams>) => Promise<T>,
): Promise<Comparison<T>[]> {
  return Promise.all(
    COMPARE_YEARS.filter((years) => years <= params.compare).map(async (years) => {
      const period = shiftedPeriod(params.months, years)!;
      return { years, label: periodYears(period), report: await load({ ...params.base, ...period }) };
    }),
  );
}

/**
 * The values of an earlier period in the months of the current one: for each current month the value of the same month
 * {@code years} earlier, null where the earlier report has no such month.
 */
export function alignedValues<M extends { month?: string }>(
  months: readonly string[],
  earlier: readonly M[],
  years: number,
  value: (month: M) => number | undefined,
): (number | null)[] {
  const byMonth = new Map(earlier.map((m) => [(m.month ?? '').slice(0, 7), m]));
  return months.map((month) => {
    const m = byMonth.get(shiftMonth(month, -years));
    return m === undefined ? null : (value(m) ?? 0);
  });
}

/** Quick choices of the period chip (requirement 088); the default period of each report is "no period". */
export const QUICK_PERIODS = ['thisYear', 'lastYear', 'last24Months'] as const;
export type QuickPeriod = (typeof QUICK_PERIODS)[number];

/** The months of a quick choice relative to a day. */
export function quickPeriod(quick: QuickPeriod, today: Date): { from: string; to: string } {
  const year = today.getFullYear();
  const month = (y: number, m: number) => {
    const date = new Date(y, m, 1);
    return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}`;
  };
  switch (quick) {
    case 'thisYear':
      return { from: `${year}-01`, to: month(year, today.getMonth()) };
    case 'lastYear':
      return { from: `${year - 1}-01`, to: `${year - 1}-12` };
    default:
      return { from: month(year, today.getMonth() - 23), to: month(year, today.getMonth()) };
  }
}

/** Short month label, e.g. "Nov. 26" (de) or "Nov 26" (en). */
export function monthLabel(month: string, language: string): string {
  return new Intl.DateTimeFormat(dateLocale(language), {
    month: 'short',
    year: '2-digit',
    timeZone: 'UTC',
  }).format(new Date(`${month.slice(0, 7)}-01T00:00:00Z`));
}

/** Values of a map keyed by year, in the order of the years; missing years are 0. */
export function byYear(
  values: Record<string, number> | undefined,
  years: readonly number[],
): (number | null)[] {
  return years.map((y) => values?.[String(y)] ?? 0);
}

/** Sum of numbers, null and undefined count as 0. */
export function total(values: readonly (number | null | undefined)[]): number {
  return Math.round(values.reduce<number>((sum, v) => sum + (v ?? 0), 0) * 100) / 100;
}

/** Kinds of report exports (requirement 069), as the backend names them. */
export type ReportExportKind =
  | 'VACANCY'
  | 'TURNOVER'
  | 'RENT_ROLL'
  | 'RECEIVED'
  | 'ARREARS'
  | 'OPERATING_COSTS'
  | 'COSTS_PER_UNIT'
  | 'HEATING'
  | 'REPAIRS'
  | 'FINANCES';

/** The change of a value against the year before, for a key figure (requirement 088). */
export function yearChange(
  current: number | undefined,
  previous: number | undefined,
  previousYear: number | undefined,
  language: string,
  translate: (key: string, params: Record<string, unknown>) => string,
): { detail: string; trend: 'up' | 'down' | 'flat' | null } {
  if (current === undefined || !previous || previousYear === undefined) {
    return { detail: '', trend: null };
  }
  const percent = Math.round(((current - previous) / previous) * 1000) / 10;
  const sign = percent > 0 ? '+' : percent < 0 ? '−' : '±';
  const formatted = new Intl.NumberFormat(language === 'de' ? 'de-DE' : 'en-GB', {
    maximumFractionDigits: 1,
  }).format(Math.abs(percent));
  return {
    detail: translate('reports.kpi.vsYear', { change: `${sign}${formatted} %`, year: previousYear }),
    trend: percent > 0 ? 'up' : percent < 0 ? 'down' : 'flat',
  };
}

/**
 * Series in the fixed palette order (requirement 088): the largest first, at most seven, the rest folded into one
 * "Other" series in the neutral colour, so colours never repeat.
 */
export function foldSeries(
  items: readonly { label: string; data: readonly (number | null)[] }[],
  other: string,
  stack: string,
  max = 7,
): { label: string; data: (number | null)[]; color: number | 'neutral'; stack: string }[] {
  // By size, also for expenses drawn below the axis (negative values).
  const size = (data: readonly (number | null)[]) =>
    data.reduce<number>((a, b) => a + Math.abs(b ?? 0), 0);
  const sorted = [...items].sort((a, b) => size(b.data) - size(a.data));
  const shown = sorted.slice(0, max).map((item, i) => ({
    label: item.label,
    data: [...item.data],
    color: i + 1 as number | 'neutral',
    stack,
  }));
  const rest = sorted.slice(max);
  if (rest.length > 0) {
    const length = rest[0].data.length;
    shown.push({
      label: other,
      data: Array.from({ length }, (_, i) => rest.reduce((a, item) => a + (item.data[i] ?? 0), 0)),
      color: 'neutral',
      stack,
    });
  }
  return shown;
}

/**
 * The last complete year of a list of years for key figures (requirement 088): the current calendar year has only some
 * months, so it is compared only when there is no earlier year.
 */
export function completeYears(years: readonly number[], today = new Date()): number[] {
  const complete = years.filter((y) => y < today.getFullYear());
  return complete.length > 0 ? complete : [...years];
}
