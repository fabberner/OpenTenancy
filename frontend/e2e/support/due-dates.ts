/** The nationwide public holidays in Germany that can fall on a weekday, as `month-day`. */
function germanHolidays(year: number): Set<string> {
  // Easter Sunday (Gregorian calendar, anonymous algorithm).
  const a = year % 19;
  const b = Math.floor(year / 100);
  const c = year % 100;
  const d =
    (19 * a + b - Math.floor(b / 4) - Math.floor((b - Math.floor((b + 8) / 25) + 1) / 3) + 15) % 30;
  const e = (32 + 2 * (b % 4) + 2 * Math.floor(c / 4) - d - (c % 4)) % 7;
  const f = d + e - 7 * Math.floor((a + 11 * d + 22 * e) / 451) + 114;
  const key = (day: Date) => `${day.getMonth()}-${day.getDate()}`;
  const easter = (offset: number) =>
    key(new Date(year, Math.floor(f / 31) - 1, (f % 31) + 1 + offset));
  return new Set([
    key(new Date(year, 0, 1)),
    easter(-2),
    easter(1),
    key(new Date(year, 4, 1)),
    easter(39),
    easter(50),
    key(new Date(year, 9, 3)),
    key(new Date(year, 11, 25)),
    key(new Date(year, 11, 26)),
  ]);
}

/**
 * Whether rent and house money of the current month are due: from the third working day on (§ 556b BGB, decision 23).
 * The accounts show charges from their due date, so on the first days of a month the newest one is still missing.
 */
export function dueThisMonth(today = new Date()): boolean {
  const holidays = germanHolidays(today.getFullYear());
  let workingDays = 0;
  for (let day = 1; day <= today.getDate(); day++) {
    const date = new Date(today.getFullYear(), today.getMonth(), day);
    const weekend = date.getDay() === 0 || date.getDay() === 6;
    if (!weekend && !holidays.has(`${date.getMonth()}-${day}`)) {
      workingDays++;
    }
  }
  return workingDays >= 3;
}

/** How many months of the current year are due, 0 on the first days of January. */
export function monthsDueThisYear(today = new Date()): number {
  return today.getMonth() + (dueThisMonth(today) ? 1 : 0);
}
