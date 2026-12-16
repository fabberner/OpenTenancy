import { expect, test } from '@playwright/test';

import { USERS, login } from '../e2e/support/login';
import { escape, forEachLanguage, openDialog, settle, shoot } from './support/shoot';
import { moreAction } from '../e2e/support/more';

/**
 * Screenshots of the calendar (requirement 177): the month (also on a phone), the week, a new appointment with the
 * hint at an overlap (requirement 216), the dialog offering time slots and the appointments in the tenant portal.
 */
forEachLanguage((language) => {
  test('calendar', async ({ page }) => {
    await login(page, USERS.adminA, '/calendar');
    await expect(page.getByTestId('calendar-grid')).toContainText('Heizungswartung');
    await settle(page);
    await shoot(page, language, 'calendar', 'month', { mobile: true });

    await page.getByTestId('calendar-week').click();
    await expect(page.getByTestId('calendar-grid')).toContainText('Heizungswartung');
    await settle(page);
    await shoot(page, language, 'calendar', 'week');

    // Tall enough that the dialog shows the overlap hint without scrolling.
    await page.setViewportSize({ width: 1280, height: 1100 });
    const created = await openDialog(page, page.getByTestId('appointment-create'));
    await page
      .getByTestId('appointment-title')
      .fill(language === 'de' ? 'Begehung Dach' : 'Roof inspection');
    await page.getByTestId('appointment-day').fill(isoDate(1));
    await page.getByTestId('appointment-from').fill('10:00');
    await page.getByTestId('appointment-to').fill('12:00');
    await page.getByTestId('appointment-place').fill('Lindenstraße 12, 10969 Berlin');
    await page.getByTestId('appointment-staff').click();
    await page.getByRole('option', { name: 'Alice Admin' }).click();
    await page.keyboard.press('Escape');
    await expect(page.getByTestId('appointment-overlaps')).toContainText('Heizungswartung');
    await settle(page);
    await shoot(page, language, 'calendar', 'dialog', { area: created });
    await escape(page);
    await expect(created).toBeHidden();
    await page.setViewportSize({ width: 1280, height: 800 });

    await page.goto('/tickets');
    await page.getByRole('link', { name: /T-000002/ }).click();
    await page.waitForURL(/\/tickets\/\d+$/);
    const dialog = await openDialog(page, await moreAction(page, 'ticket-offer'));
    await expect(async () => {
      await page.getByTestId('offer-lease').click();
      await page.getByRole('option').first().click({ timeout: 1000 });
    }).toPass();
    await page.getByTestId('offer-slot-day-0').fill(isoDate(6));
    await page.getByTestId('offer-slot-add').click();
    await page.getByTestId('offer-slot-from-1').fill('14:00');
    await page.getByTestId('offer-slot-to-1').fill('15:00');
    await shoot(page, language, 'calendar', 'offer', { area: dialog });
  });

  test('portal-tenant-appointments', async ({ page }) => {
    await login(page, USERS.tenantA, '/portal/appointments');
    await expect(page.locator('[data-testid^="portal-offer-"]').first()).toBeVisible();
    await settle(page);
    await shoot(page, language, 'portal-tenant', 'appointments', { mobile: true });
  });
});

/** The day in `days` days as ISO date. */
function isoDate(days: number): string {
  const day = new Date();
  day.setDate(day.getDate() + days);
  return `${day.getFullYear()}-${String(day.getMonth() + 1).padStart(2, '0')}-${String(day.getDate()).padStart(2, '0')}`;
}
