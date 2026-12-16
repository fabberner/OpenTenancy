import { Page, expect, test } from '@playwright/test';

import { Actor, openActor, registerPortalUser } from '../support/actors';
import { callApiJson } from '../support/api';
import { deleteKeycloakUsers } from '../support/keycloak-admin';
import { USERS } from '../support/login';
import { uniqueName } from '../support/names';
import {
  ScenarioProperty,
  accessCode,
  archiveScenarioProperty,
  createPerson,
  createScenarioProperty,
  endPortalAccess,
} from '../support/scenario-data';
import { today } from '../support/scenario-steps';

/**
 * Scenario S4 (requirement 162) – an owners' association: the manager invites to a meeting, the owner on the
 * advisory board sees the invitation in the portal, the meeting resolves by head principle and the owner sees the
 * resolution in the register; the accountant records a bill of the community, which the board member audits.
 *
 * Head principle with three owners of one unit each: yes 2, no 1, abstentions 0 – accepted.
 */
test.describe('S4 condominium', { tag: '@scenario' }, () => {
  test.describe.configure({ mode: 'serial' });

  const stamp = Date.now();
  const propertyName = `E2E-Szenario 4 ${stamp}`;
  const communityName = `WEG Szenario ${stamp}`;
  const owners = [
    { firstName: 'Bea', lastName: uniqueName('Beirat') },
    { firstName: 'Carl', lastName: uniqueName('Zwei') },
    { firstName: 'Dora', lastName: uniqueName('Drei') },
  ];
  const ownerUser = `e2e-s4-${stamp}`;
  const place = `E2E-Szenario Gemeinschaftsraum ${stamp}`;
  const item = `Fahrradstellplätze ${stamp}`;
  const invoiceNumber = `E2E-S4-${stamp}`;
  const year = new Date().getFullYear();
  const meetingDay = new Date(Date.now() + 60 * 86_400_000);
  const meetingStarts = `${meetingDay.getFullYear()}-${String(meetingDay.getMonth() + 1).padStart(2, '0')}-${String(meetingDay.getDate()).padStart(2, '0')}T18:00`;

  const byTestId = (page: Page, id: string) => page.getByTestId(id);

  let manager: Actor;
  let property: ScenarioProperty | undefined;
  const contacts: number[] = [];
  const others: Actor[] = [];

  test.afterAll(async () => {
    // Clean-up (requirement 162): portal access ends, the Keycloak user is deleted, the property is archived; the
    // held meeting, its resolution and the bill stay with it, as in real operation.
    if (manager) {
      await endPortalAccess(manager.page, contacts);
      if (property) {
        await archiveScenarioProperty(manager.page, property.id);
      }
    }
    await deleteKeycloakUsers([ownerUser]);
    for (const actor of [...others, manager]) {
      await actor?.close();
    }
  });

  test('from the invitation to the resolution and the audit of the board', async ({ browser }) => {
    manager = await openActor(browser, USERS.managerA, '/');
    const page = manager.page;
    property = await createScenarioProperty(page, propertyName, [
      { name: 'W1', areaSqm: 70 },
      { name: 'W2', areaSqm: 70 },
      { name: 'W3', areaSqm: 70 },
    ]);
    // The association with one owner per unit and its co-ownership share; the first owner chairs the board.
    const community = await callApiJson<{ id: number }>(
      page,
      'POST',
      `/api/v1/properties/${property.id}/community`,
      { name: communityName, totalShares: 1000, votingPrinciple: 'HEAD' },
    );
    for (const [index, unit] of property.units.entries()) {
      // Co-ownership shares 334/333/333 of 1,000.
      await callApiJson(page, 'POST', `/api/v1/properties/${property.id}/allocation-values`, {
        unitId: unit.id,
        value: index === 0 ? 334 : 333,
      });
      const id = await createPerson(page, owners[index]);
      contacts.push(id);
      await callApiJson(page, 'POST', `/api/v1/properties/${property.id}/ownerships`, {
        ownerContactId: id,
        unitId: unit.id,
        shareNumerator: 1,
        shareDenominator: 1,
      });
    }
    await callApiJson(page, 'POST', `/api/v1/communities/${community.id}/advisory-board`, {
      contactId: contacts[0],
      chair: true,
      validFrom: today(),
    });
    let meetingUrl = '';
    let owner: Actor;

    await test.step('manager plans the meeting with an agenda and invites', async () => {
      await page.goto(`/communities/${community.id}`);
      await expect(byTestId(page, 'community-title')).toHaveText(communityName);
      await page.getByRole('tab', { name: 'Meetings' }).click();
      await byTestId(page, 'meeting-starts').fill(meetingStarts);
      await byTestId(page, 'meeting-place').fill(place);
      await byTestId(page, 'meeting-create').click();
      await expect(byTestId(page, 'meeting-status')).toContainText('Planned');
      meetingUrl = page.url();

      await byTestId(page, 'item-add').click();
      await byTestId(page, 'agenda-0').getByTestId('item-title').fill(item);
      await byTestId(page, 'agenda-0')
        .getByTestId('item-proposal')
        .fill('Im Hof werden sechs Fahrradstellplätze geschaffen.');
      const saved = page.waitForResponse((r) => r.url().endsWith('/agenda'));
      await byTestId(page, 'agenda-save').click();
      expect((await saved).status()).toBe(200);

      await byTestId(page, 'meeting-invite').click();
      await expect(byTestId(page, 'meeting-status')).toContainText('Invited');
    });

    await test.step('the owner on the board sees the invitation in the portal', async () => {
      owner = await registerPortalUser(
        browser,
        { username: ownerUser, ...owners[0] },
        await accessCode(page, contacts[0]),
        'Demo Property Management A',
      );
      others.push(owner);
      await owner.page.goto(`/portal/communities/${community.id}`);
      await expect(byTestId(owner.page, 'portal-community-title')).toHaveText(communityName);
      const meeting = byTestId(owner.page, 'portal-meeting').filter({ hasText: place });
      await expect(meeting).toBeVisible();
      await expect(meeting.getByRole('button', { name: 'Invitation' })).toBeVisible();
      await expect(byTestId(owner.page, 'portal-board')).toContainText(
        `${owners[0].lastName}, ${owners[0].firstName} (chair)`,
      );
    });

    await test.step('the manager holds the meeting; the resolution is accepted', async () => {
      await page.goto(meetingUrl);
      for (const unit of ['W1', 'W2', 'W3']) {
        await byTestId(page, `mode-${unit}`).click();
        await page.getByRole('option', { name: 'Present', exact: true }).click();
      }
      await byTestId(page, 'attendance-save').click();
      await expect(byTestId(page, 'meeting-represented')).toContainText('3 of 3 votes');
      for (const [unit, choice] of [
        ['W1', 'Yes'],
        ['W2', 'Yes'],
        ['W3', 'No'],
      ]) {
        await byTestId(page, `choice-1-${unit}`).click();
        await page.getByRole('option', { name: choice, exact: true }).click();
      }
      await byTestId(page, 'votes-save-1').click();
      await expect(byTestId(page, 'result-1')).toContainText(
        'Accepted: yes 2, no 1, abstentions 0',
      );
      await byTestId(page, 'close-chair').fill('Mia Manager');
      await byTestId(page, 'meeting-close').click();
      await expect(byTestId(page, 'meeting-status')).toContainText('Held');
    });

    await test.step('the owner sees the resolution in the register', async () => {
      await owner.page.reload();
      await expect(byTestId(owner.page, 'portal-register')).toContainText(item);
    });

    await test.step('the accountant records a bill of the community', async () => {
      const accountant = await openActor(browser, USERS.accountantA, '/accounting/bills');
      others.push(accountant);
      const bills = accountant.page;
      await byTestId(bills, 'bill-add').click();
      await byTestId(bills, 'bill-property').click();
      await bills.getByRole('option', { name: propertyName }).click();
      await byTestId(bills, 'bill-vendor').fill('Hausmeister');
      await bills.getByRole('option', { name: 'Hausmeisterservice Schmidt GmbH' }).click();
      await byTestId(bills, 'bill-cost-type').click();
      await byTestId(bills, 'bill-cost-type-BETRKV_10_GARDEN').click();
      await byTestId(bills, 'bill-invoice-number').fill(invoiceNumber);
      await byTestId(bills, 'bill-invoice-date').fill(today());
      await byTestId(bills, 'bill-gross').fill('357');
      await bills.getByLabel('Paid on').fill(today());
      const created = bills.waitForResponse(
        (r) => r.url().endsWith('/api/v1/bills') && r.request().method() === 'POST',
      );
      await byTestId(bills, 'bill-save').click();
      expect((await created).status()).toBe(201);
    });

    await test.step('the board member audits the bill in the portal', async () => {
      await owner.page.reload();
      await owner.page.getByRole('button', { name: '›' }).click();
      await expect(
        owner.page.getByRole('heading', { name: `Bills and transactions ${year}` }),
      ).toBeVisible();
      const audit = byTestId(owner.page, 'portal-audit');
      await expect(audit).toContainText('Gartenpflege');
      await expect(audit).toContainText('357.00');
    });
  });
});
