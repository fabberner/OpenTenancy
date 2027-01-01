import { Page, expect, test } from '@playwright/test';

import {
  TestCommunity,
  createDraftBudget,
  createTestCommunity,
  unitAccounts,
} from './support/community-data';
import { monthsDueThisYear } from './support/due-dates';
import { USERS, login } from './support/login';
import { archiveScenarioProperty } from './support/scenario-data';
import { openTab } from './support/tabs';

/** Requirement 031: owners' meetings and the resolution register of the demo WEG "Ahornweg 5". */
test.describe('meetings', () => {
  const year = new Date().getFullYear();

  async function openCommunity(page: Page) {
    await login(page, USERS.managerA, '/properties');
    await page.getByTestId('property-view-list').click();
    await page.getByTestId('property-search').fill('Ahornweg');
    await page
      .getByTestId('property-table')
      .getByRole('row', { name: /Ahornweg 5/ })
      .click();
    await openTab(page, 'property-tab-weg');
    await page.getByTestId('community-open').click();
    await expect(page.getByTestId('community-title')).toHaveText('WEG Ahornweg 5');
  }

  async function select(page: Page, testId: string, option: string) {
    await page.getByTestId(testId).click();
    await page.getByRole('option', { name: option, exact: true }).click();
  }

  test('manager runs a meeting: agenda, attendance, votes by head principle, register entry', async ({
    page,
  }) => {
    await openCommunity(page);
    await page.getByRole('tab', { name: 'Resolutions' }).click();
    await expect(page.getByTestId('resolution-1')).toContainText(`Wirtschaftsplan ${year}`);
    await expect(page.getByTestId('resolution-2')).toContainText('Dachreparatur');

    await page.getByRole('tab', { name: 'Meetings' }).click();
    await expect(page.getByTestId('meetings')).toContainText('Held');
    await page.getByTestId('meeting-starts').fill(`${year + 1}-05-20T18:00`);
    await page.getByTestId('meeting-place').fill(`E2E Saal ${Date.now()}`);
    await page.getByTestId('meeting-create').click();
    await expect(page.getByTestId('meeting-status')).toContainText('Planned');

    await page.getByTestId('item-add').click();
    await page.getByTestId('agenda-0').getByTestId('item-title').fill('Fahrradständer');
    await page
      .getByTestId('agenda-0')
      .getByTestId('item-proposal')
      .fill('Im Hof wird ein Fahrradständer aufgestellt.');
    const saved = page.waitForResponse((r) => r.url().endsWith('/agenda'));
    await page.getByTestId('agenda-save').click();
    expect((await saved).status()).toBe(200);

    for (const unit of ['W1', 'W2', 'W3', 'W4']) {
      await select(page, `mode-${unit}`, 'Present');
    }
    await page.getByTestId('attendance-save').click();
    await expect(page.getByTestId('meeting-represented')).toContainText('4 of 4 votes');

    // Head principle: three yes, one no.
    await select(page, 'choice-1-W1', 'Yes');
    await select(page, 'choice-1-W2', 'No');
    await select(page, 'choice-1-W3', 'Yes');
    await select(page, 'choice-1-W4', 'Yes');
    await page.getByTestId('votes-save-1').click();
    await expect(page.getByTestId('result-1')).toContainText(
      'Accepted: yes 3, no 1, abstentions 0',
    );

    await page.getByTestId('close-chair').fill('Mia Manager');
    await page.getByTestId('meeting-close').click();
    await expect(page.getByTestId('meeting-status')).toContainText('Held');
    await expect(page.getByText(/Resolution no. \d+/)).toBeVisible();
  });

  test('an accepted resolution activates the budget; the house money follows (requirements 031, 225)', async ({
    page,
  }) => {
    // A whole flow: community, meeting, votes, register, budget and accounts.
    test.slow();
    await login(page, USERS.managerA, '/');
    let community: TestCommunity | undefined;
    try {
      community = await createTestCommunity(page, 'Beschluss');
      // The budget of the previous year: applied after the meeting it starts with its last month and continues
      // (decision 105), so the house money is due whatever month the test runs in.
      const budgetYear = year - 1;
      const budgetId = await createDraftBudget(page, community.id, budgetYear);

      await page.goto(`/communities/${community.id}`);
      await expect(page.getByTestId('community-title')).toHaveText(community.name, {
        timeout: 30_000,
      });
      await page.getByRole('tab', { name: 'Meetings' }).click();
      await page.getByTestId('meeting-starts').fill(`${year + 1}-03-10T18:00`);
      await page.getByTestId('meeting-place').fill(`E2E Wirtschaftsplan ${Date.now()}`);
      await page.getByTestId('meeting-create').click();
      // The new meeting opens on a page of its own.
      await expect(page.getByTestId('meeting-status')).toContainText('Planned', {
        timeout: 30_000,
      });

      await page.getByTestId('item-add').click();
      const item = page.getByTestId('agenda-0');
      await item.getByTestId('item-title').fill('Wirtschaftsplan');
      await item
        .getByTestId('item-proposal')
        .fill(`Der Wirtschaftsplan ${budgetYear} wird beschlossen.`);
      await select(page, 'item-effect-0', 'Activate budget');
      await item.getByRole('combobox', { name: 'Budget' }).click();
      await page.getByRole('option', { name: `${budgetYear} · Draft` }).click();
      const saved = page.waitForResponse((r) => r.url().endsWith('/agenda'));
      await page.getByTestId('agenda-save').click();
      expect((await saved).status()).toBe(200);

      for (const unit of ['W1', 'W2', 'W3']) {
        await select(page, `mode-${unit}`, 'Present');
      }
      await page.getByTestId('attendance-save').click();
      await expect(page.getByTestId('meeting-represented')).toContainText('3 of 3 votes');
      for (const unit of ['W1', 'W2', 'W3']) {
        await select(page, `choice-1-${unit}`, 'Yes');
      }
      await page.getByTestId('votes-save-1').click();
      await expect(page.getByTestId('result-1')).toContainText(
        'Accepted: yes 3, no 0, abstentions 0',
      );
      await page.getByTestId('close-chair').fill('Mia Manager');
      const closed = page.waitForResponse((r) => r.url().endsWith('/closing'));
      await page.getByTestId('meeting-close').click();
      expect((await closed).status()).toBe(200);
      await expect(page.getByTestId('meeting-status')).toContainText('Held');

      // The register applies the resolution: the budget becomes active.
      await page.goto(`/communities/${community.id}`);
      await page.getByRole('tab', { name: 'Resolutions' }).click();
      await expect(page.getByTestId('resolution-1')).toContainText('Wirtschaftsplan');
      const applied = page.waitForResponse((r) => r.url().endsWith('/application'));
      await page.getByTestId('apply-1').click();
      expect((await applied).status()).toBe(200);

      await page.goto(`/budgets/${budgetId}`);
      await expect(page.getByTestId('budget-status')).toContainText('Active');
      await expect(page.getByTestId('monthly-W1')).toHaveText('€33.40');

      // House money from December of the budget year to the last month that is due: 33.40 a month for W1.
      const first = (await unitAccounts(page, community.id)).find((a) => a.unitName === 'W1')!;
      await page.goto(`/unit-accounts/${first.id}`);
      const houseMoney = page
        .getByTestId('unit-account-entries')
        .getByRole('row')
        .filter({ hasText: 'House money' });
      await expect(houseMoney).toHaveCount(1 + monthsDueThisYear());
      await expect(houseMoney.first()).toContainText('€33.40');
    } finally {
      if (community) {
        await archiveScenarioProperty(page, community.property.id);
      }
    }
  });

  test('reader sees the register without actions', async ({ page }) => {
    await login(page, USERS.readerA, '/properties');
    await page.getByTestId('property-view-list').click();
    await page.getByTestId('property-search').fill('Ahornweg');
    await page
      .getByTestId('property-table')
      .getByRole('row', { name: /Ahornweg 5/ })
      .click();
    await openTab(page, 'property-tab-weg');
    await page.getByTestId('community-open').click();
    await page.getByRole('tab', { name: 'Resolutions' }).click();
    await expect(page.getByTestId('resolution-1')).toBeVisible();
    await expect(page.getByTestId('written-create')).toHaveCount(0);
    await expect(page.getByRole('button', { name: 'Annotate' })).toHaveCount(0);
  });
});
