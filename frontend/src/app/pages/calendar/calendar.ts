import type { AppointmentResponse } from '../../api/models/appointment-response';
import type { DayItemResponse } from '../../api/models/day-item-response';

/** A local date as ISO string (YYYY-MM-DD). */
export function isoDay(date: Date): string {
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`;
}

/** The instant of a local date and time "HH:mm" (the browser's time zone, Europe/Berlin for the users). */
export function instantOf(day: string, time: string): string {
  const [y, m, d] = day.split('-').map(Number);
  const [h, min] = (time || '00:00').split(':').map(Number);
  return new Date(y, m - 1, d, h, min).toISOString();
}

/** Local "HH:mm" of an instant. */
export function timeOf(instant: string): string {
  const date = new Date(instant);
  return `${String(date.getHours()).padStart(2, '0')}:${String(date.getMinutes()).padStart(2, '0')}`;
}

/** The days of a month view: whole weeks from Monday, so the grid has 5 or 6 rows. */
export function monthDays(month: Date): Date[] {
  const first = new Date(month.getFullYear(), month.getMonth(), 1);
  const start = new Date(first);
  start.setDate(first.getDate() - ((first.getDay() + 6) % 7));
  const last = new Date(month.getFullYear(), month.getMonth() + 1, 0);
  const end = new Date(last);
  end.setDate(last.getDate() + (6 - ((last.getDay() + 6) % 7)));
  const days: Date[] = [];
  for (const d = new Date(start); d <= end; d.setDate(d.getDate() + 1)) {
    days.push(new Date(d));
  }
  return days;
}

/** The seven days of the week (Monday first) containing the date. */
export function weekDays(date: Date): Date[] {
  const monday = new Date(date.getFullYear(), date.getMonth(), date.getDate());
  monday.setDate(monday.getDate() - ((monday.getDay() + 6) % 7));
  return Array.from({ length: 7 }, (_, i) => {
    const d = new Date(monday);
    d.setDate(monday.getDate() + i);
    return d;
  });
}

/** One entry of a calendar day. */
export interface CalendarEntry {
  readonly key: string;
  readonly kind: 'APPOINTMENT' | 'TASK' | 'INSPECTION';
  readonly time: string | null;
  readonly title: string;
  readonly cancelled: boolean;
  readonly appointment?: AppointmentResponse;
}

/** The entries of each day (ISO date): appointments by start time, then tasks and inspections. */
export function entriesByDay(
  appointments: readonly AppointmentResponse[],
  days: readonly DayItemResponse[],
): Map<string, CalendarEntry[]> {
  const map = new Map<string, CalendarEntry[]>();
  const add = (day: string, entry: CalendarEntry) => {
    const list = map.get(day) ?? [];
    list.push(entry);
    map.set(day, list);
  };
  for (const a of [...appointments].sort((x, y) => x.startsAt.localeCompare(y.startsAt))) {
    add(isoDay(new Date(a.startsAt)), {
      key: 'a' + a.id,
      kind: 'APPOINTMENT',
      time: a.allDay ? null : timeOf(a.startsAt),
      title: a.title,
      cancelled: a.status === 'CANCELLED',
      appointment: a,
    });
  }
  for (const d of days) {
    add(d.day, {
      key: d.key,
      kind: d.kind === 'INSPECTION' ? 'INSPECTION' : 'TASK',
      time: null,
      title: d.subject + (d.propertyName ? ` (${d.propertyName})` : ''),
      cancelled: false,
    });
  }
  return map;
}

/** The appointment being entered in the dialog, to compare with the others of its day (requirement 216). */
export interface OverlapCandidate {
  /** The appointment being edited; it does not overlap itself. */
  readonly id?: number;
  readonly startsAt: string;
  readonly endsAt: string;
  readonly allDay: boolean;
  readonly userIds: readonly number[];
  readonly contactIds: readonly number[];
}

/** An appointment that overlaps the candidate, with the names of the participants both share. */
export interface Overlap {
  readonly appointment: AppointmentResponse;
  readonly names: readonly string[];
}

/** The time range of an appointment in ms; an all-day appointment covers its whole days. */
function range(startsAt: string, endsAt: string, allDay: boolean): [number, number] {
  if (!allDay) {
    return [new Date(startsAt).getTime(), new Date(endsAt).getTime()];
  }
  const start = new Date(startsAt);
  const end = new Date(endsAt);
  return [
    new Date(start.getFullYear(), start.getMonth(), start.getDate()).getTime(),
    new Date(end.getFullYear(), end.getMonth(), end.getDate() + 1).getTime(),
  ];
}

/**
 * The planned appointments that overlap the candidate in time and share a participant – a staff user or a contact
 * (requirement 177 line 24, requirement 216). Touching ends do not overlap; overlaps are only a hint.
 */
export function overlapping(
  appointments: readonly AppointmentResponse[],
  candidate: OverlapCandidate,
): Overlap[] {
  const [start, end] = range(candidate.startsAt, candidate.endsAt, candidate.allDay);
  const users = new Set(candidate.userIds);
  const contacts = new Set(candidate.contactIds);
  const result: Overlap[] = [];
  for (const a of [...appointments].sort((x, y) => x.startsAt.localeCompare(y.startsAt))) {
    if (a.status !== 'PLANNED' || a.id === candidate.id) {
      continue;
    }
    const [otherStart, otherEnd] = range(a.startsAt, a.endsAt, a.allDay);
    if (!(start < otherEnd && otherStart < end)) {
      continue;
    }
    const shared = a.participants.filter(
      (p) =>
        (p.userId != null && users.has(p.userId)) ||
        (p.contactId != null && contacts.has(p.contactId)),
    );
    if (shared.length > 0) {
      result.push({ appointment: a, names: shared.map((p) => p.name ?? '') });
    }
  }
  return result;
}
