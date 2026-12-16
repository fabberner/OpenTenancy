import type { AppointmentResponse } from '../../api/models/appointment-response';
import {
  entriesByDay,
  instantOf,
  isoDay,
  monthDays,
  overlapping,
  timeOf,
  weekDays,
} from './calendar';

describe('calendar (requirement 177)', () => {
  it('shows a month as whole weeks from Monday', () => {
    // December 2026 starts on a Tuesday and ends on a Thursday.
    const days = monthDays(new Date(2026, 11, 15));
    expect(isoDay(days[0])).toBe('2026-11-30');
    expect(isoDay(days[days.length - 1])).toBe('2027-01-03');
    expect(days.length % 7).toBe(0);
  });

  it('shows a week from Monday', () => {
    const days = weekDays(new Date(2026, 11, 6));
    expect(isoDay(days[0])).toBe('2026-11-30');
    expect(isoDay(days[6])).toBe('2026-12-06');
  });

  it('converts local times and back', () => {
    const instant = instantOf('2026-12-07', '09:30');
    expect(timeOf(instant)).toBe('09:30');
    expect(isoDay(new Date(instant))).toBe('2026-12-07');
  });

  it('sorts appointments by time and adds tasks and inspections to their day', () => {
    const map = entriesByDay(
      [
        {
          id: 2,
          title: 'Später',
          startsAt: instantOf('2026-12-07', '14:00'),
          endsAt: instantOf('2026-12-07', '15:00'),
          allDay: false,
          status: 'PLANNED',
          participants: [],
          version: 0,
        },
        {
          id: 1,
          title: 'Früher',
          startsAt: instantOf('2026-12-07', '09:00'),
          endsAt: instantOf('2026-12-07', '10:00'),
          allDay: false,
          status: 'CANCELLED',
          participants: [],
          version: 0,
        },
      ],
      [{ kind: 'INSPECTION', day: '2026-12-07', subject: 'Baumkontrolle', key: 'i1' }],
    );
    const day = map.get('2026-12-07')!;
    expect(day.map((e) => e.title)).toEqual(['Früher', 'Später', 'Baumkontrolle']);
    expect(day[0].cancelled).toBe(true);
    expect(day[0].time).toBe('09:00');
    expect(day[2].kind).toBe('INSPECTION');
  });

  describe('overlapping (requirement 216)', () => {
    const appointment = (
      id: number,
      from: string,
      to: string,
      participants: AppointmentResponse['participants'],
      extra: Partial<AppointmentResponse> = {},
    ): AppointmentResponse => ({
      id,
      title: 'Termin ' + id,
      startsAt: instantOf('2026-12-07', from),
      endsAt: instantOf('2026-12-07', to),
      allDay: false,
      status: 'PLANNED',
      participants,
      version: 0,
      ...extra,
    });
    const mia = { userId: 5, name: 'Mia Manager', hasEmail: true };
    const max = { contactId: 9, name: 'Max Muster', hasEmail: true };
    const other = { contactId: 10, name: 'Anna Andere', hasEmail: true };
    const candidate = (from: string, to: string, allDay = false) => ({
      startsAt: instantOf('2026-12-07', allDay ? '00:00' : from),
      endsAt: instantOf('2026-12-07', allDay ? '23:59' : to),
      allDay,
      userIds: [5],
      contactIds: [9],
    });

    it('finds an appointment of the same staff member or contact in the same time', () => {
      const result = overlapping(
        [
          appointment(1, '10:00', '11:00', [mia, other]),
          appointment(2, '10:30', '12:00', [max]),
          appointment(3, '10:00', '11:00', [other]),
        ],
        candidate('10:30', '11:30'),
      );
      expect(result.map((o) => o.appointment.id)).toEqual([1, 2]);
      // Only the shared participants are named.
      expect(result[0].names).toEqual(['Mia Manager']);
      expect(result[1].names).toEqual(['Max Muster']);
    });

    it('does not count touching ends, cancelled appointments or the one being edited', () => {
      const result = overlapping(
        [
          appointment(1, '09:00', '10:00', [mia]),
          appointment(2, '11:00', '12:00', [mia]),
          appointment(3, '10:00', '11:00', [mia], { status: 'CANCELLED' }),
          appointment(4, '10:00', '11:00', [mia]),
        ],
        { ...candidate('10:00', '11:00'), id: 4 },
      );
      expect(result).toEqual([]);
    });

    it('lets an all-day appointment cover the whole day', () => {
      const allDay = appointment(1, '00:00', '23:59', [max], { allDay: true });
      expect(overlapping([allDay], candidate('18:00', '19:00'))).toHaveLength(1);
      expect(
        overlapping([appointment(2, '23:59', '23:59', [mia])], candidate('', '', true)),
      ).toHaveLength(1);
    });
  });
});
