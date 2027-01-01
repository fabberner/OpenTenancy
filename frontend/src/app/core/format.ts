/** Number in the notation of the UI language, e.g. 1.250,5 (de) or 1,250.5 (en). */
export function formatDecimal(
  value: number | null | undefined,
  language: string,
  maximumFractionDigits = 2,
): string {
  if (value === null || value === undefined) {
    return '';
  }
  return new Intl.NumberFormat(language, { maximumFractionDigits }).format(value);
}

/**
 * Locale of dates: German, or British English so that the day comes first like in the date fields (ADR-024):
 * 31.12.2026 (de), 31/12/2026 (en).
 */
export function dateLocale(language: string): string {
  return language === 'de' ? 'de-DE' : 'en-GB';
}

const DAY: Intl.DateTimeFormatOptions = { day: '2-digit', month: '2-digit', year: 'numeric' };

/** A date (ISO string, no time) in the notation of the UI language, e.g. 31.12.2026 (de), 31/12/2026 (en). */
export function formatDate(value: string | null | undefined, language: string): string {
  if (!value) {
    return '';
  }
  // Interpreted and formatted in UTC, so the day does not shift with the browser's time zone.
  return new Intl.DateTimeFormat(dateLocale(language), { ...DAY, timeZone: 'UTC' }).format(
    new Date(`${value}T00:00:00Z`),
  );
}

/** The day of a point in time (UTC from the backend) in Europe/Berlin, e.g. 31.12.2026 (de). */
export function formatInstantDate(value: string | null | undefined, language: string): string {
  if (!value) {
    return '';
  }
  return new Intl.DateTimeFormat(dateLocale(language), {
    ...DAY,
    timeZone: 'Europe/Berlin',
  }).format(new Date(value));
}

/** A point in time (UTC from the backend) as date and time in Europe/Berlin. */
export function formatDateTime(value: string | null | undefined, language: string): string {
  if (!value) {
    return '';
  }
  return new Intl.DateTimeFormat(dateLocale(language), {
    ...DAY,
    hour: '2-digit',
    minute: '2-digit',
    timeZone: 'Europe/Berlin',
  }).format(new Date(value));
}

/** "01/01/2020 – …" with "…" for an open end; empty if both ends are open. */
export function formatPeriod(
  from: string | null | undefined,
  to: string | null | undefined,
  language: string,
): string {
  if (!from && !to) {
    return '';
  }
  return `${from ? formatDate(from, language) : '…'} – ${to ? formatDate(to, language) : '…'}`;
}

/** An amount in euros in the notation of the UI language, e.g. 1.234,50 € (de) or €1,234.50 (en). */
export function formatMoney(value: number | null | undefined, language: string): string {
  if (value === null || value === undefined) {
    return '';
  }
  // Also −0, e.g. a balance of 0 shown with the opposite sign, is "0,00 €".
  return new Intl.NumberFormat(language, { style: 'currency', currency: 'EUR' }).format(
    value === 0 ? 0 : value,
  );
}

/** The day of an instant in Europe/Berlin as ISO date (YYYY-MM-DD), e.g. the day a document came in. */
export function berlinDay(instant: string): string {
  return new Intl.DateTimeFormat('sv-SE', { timeZone: 'Europe/Berlin' }).format(new Date(instant));
}
