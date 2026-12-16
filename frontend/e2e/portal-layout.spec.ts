import { expect, test } from '@playwright/test';

import { USERS, login } from './support/login';
import { callApi, callApiJson } from './support/api';
import { demoPhoto } from './support/photos';

/** The portal on a computer and on a phone; the menu entries depend on the user (tenant, owner). */
test.describe('portal layout', () => {
  test('a tenant sees the lease and the documents side by side on a computer', async ({ page }) => {
    await page.setViewportSize({ width: 1280, height: 800 });
    await login(page, USERS.tenantA, '/portal');

    const lease = page.getByTestId('portal-lease');
    const documents = page.getByRole('heading', { name: 'Latest documents' });
    await expect(lease).toBeVisible();
    const leaseBox = (await lease.boundingBox())!;
    const documentsBox = (await documents.boundingBox())!;
    expect(documentsBox.x).toBeGreaterThan(leaseBox.x + leaseBox.width);
    await expect(page.getByTestId('portal-title')).toHaveText('Tenant portal');
    // A tenant owns nothing: no "My properties".
    await expect(page.getByTestId('portal-nav-ownership')).toHaveCount(0);
    await expect(page.getByTestId('portal-greeting')).toHaveText('Hello, Jonas Schulz');
  });

  test('a tenant logs out straight to the login (requirement 149)', async ({ page }) => {
    await login(page, USERS.tenantA, '/portal');
    await expect(page.getByTestId('portal-lease')).toBeVisible();

    // Every page the browser shows after the click belongs to the login server: no page of the app in between.
    // "/signed-out" is only the return address of Keycloak; it shows no page and leads on to the login (decision 395).
    const shown: string[] = [];
    page.on('framenavigated', (frame) => {
      if (frame === page.mainFrame()) {
        shown.push(frame.url());
      }
    });
    await page.getByTestId('logout').click();
    await expect(page).toHaveURL(/\/realms\/opentenancy\/protocol\/openid-connect\/auth/);
    await expect(page.locator('#username')).toBeVisible();
    expect(
      shown.filter((url) => !url.includes('/realms/opentenancy/') && !url.endsWith('/signed-out')),
    ).toEqual([]);
  });

  test(
    'a tenant sees the documents below the lease on a phone',
    { tag: '@mobile' },
    async ({ page }) => {
      await page.setViewportSize({ width: 390, height: 844 });
      await login(page, USERS.tenantA, '/portal');

      const lease = page.getByTestId('portal-lease');
      await expect(lease).toBeVisible();
      const leaseBox = (await lease.boundingBox())!;
      const documentsBox = (await page
        .getByRole('heading', { name: 'Latest documents' })
        .boundingBox())!;
      expect(documentsBox.y).toBeGreaterThan(leaseBox.y + leaseBox.height);
    },
  );

  test(
    'an owner finds "My properties" in the menu and the community on the overview',
    { tag: '@mobile' },
    async ({ page }) => {
      await page.setViewportSize({ width: 1280, height: 800 });
      await login(page, USERS.ownerA, '/portal');

      await expect(page.getByTestId('portal-title')).toHaveText('Owner portal');
      // Requirement 215 (L53): the WEG of owner.a with the balance of W1 and the next meeting.
      const community = page.locator('[data-testid^="portal-home-community-"]').first();
      await expect(community).toContainText('WEG Ahornweg 5');
      await expect(
        community.locator('[data-testid^="portal-home-balance-"]').first(),
      ).toContainText(/Due|Credit|Settled/);
      await expect(community.getByTestId('portal-home-meeting')).toBeVisible();
      await page.getByTestId('portal-nav-ownership').click();
      await expect(page).toHaveURL(/\/portal\/ownership$/);
    },
  );

  test(
    'a tenant opens the rent account of the lease (requirement 090: route without test)',
    { tag: '@mobile' },
    async ({ page }) => {
      await login(page, USERS.tenantA, '/portal');
      await page.getByTestId('portal-account-link').first().click();
      await expect(page).toHaveURL(/\/portal\/leases\/\d+\/account$/);
      await expect(page.getByTestId('portal-account-balance')).toContainText('€');
      await expect(page.getByTestId('portal-account-row').first()).toBeVisible();
    },
  );

  // Requirement 195, decision 569: the side menu of the staff app – beside the page on computers, behind the menu
  // button on phones; every entry is reachable and nothing scrolls sideways.
  for (const { width, height, phone } of [
    { width: 1440, height: 900, phone: false },
    { width: 390, height: 844, phone: true },
  ]) {
    test(`every portal entry is reachable at ${width} px`, { tag: '@mobile' }, async ({ page }) => {
      await page.setViewportSize({ width, height });
      await login(page, USERS.tenantA, '/portal');
      await expect(page.getByTestId('portal-lease')).toBeVisible();

      const menu = page.getByTestId('portal-navigation');
      if (phone) {
        await expect(menu).toBeHidden();
        await page.getByTestId('portal-menu').click();
      }
      await expect(menu).toBeVisible();
      const entries = menu.locator('a[data-testid^="portal-nav-"]');
      const keys = await entries.evaluateAll((links) =>
        links.map((link) => link.getAttribute('data-testid')),
      );
      expect(keys).toEqual([
        'portal-nav-home',
        'portal-nav-documents',
        'portal-nav-confirmations',
        'portal-nav-tickets',
        'portal-nav-requests',
        'portal-nav-appointments',
        'portal-nav-notices',
        'portal-nav-meterReadings',
        'portal-nav-consumption',
        'portal-nav-profile',
        'portal-nav-help',
      ]);
      for (const entry of await entries.all()) {
        await entry.scrollIntoViewIfNeeded();
        await expect(entry).toBeInViewport();
      }

      // An entry leads to its page; on phones the menu closes again.
      await page.getByTestId('portal-nav-documents').click();
      await expect(page).toHaveURL(/\/portal\/documents$/);
      if (phone) {
        await expect(menu).toBeHidden();
      }
      const sideways = await page.evaluate(
        () => document.documentElement.scrollWidth > document.documentElement.clientWidth,
      );
      expect(sideways).toBe(false);

      // Profile and help are in the user menu as well.
      await page.getByTestId('user-menu').click();
      await expect(page.getByTestId('user-menu-profile')).toBeVisible();
      await expect(page.getByTestId('user-menu-help')).toBeVisible();
      await page.keyboard.press('Escape');
    });
  }

  // Requirement 090 (gap L83 of requirement 225): the camera upload of the portal on a phone – the photo input of a
  // damage report and the camera input of a meter reading, with a photo drawn in the browser as a fake camera file.
  test(
    'a tenant adds a photo with the camera of the phone',
    { tag: '@mobile' },
    async ({ page, browser, baseURL }) => {
      const size = page.viewportSize();
      if (!size || size.width >= 600) {
        await page.setViewportSize({ width: 390, height: 844 });
      }
      await login(page, USERS.tenantA, '/portal/tickets/new');
      const title = `Fenster klemmt ${Date.now()}`;
      await page.getByTestId('portal-report-title').fill(title);
      await page
        .getByTestId('portal-report-description')
        .fill('Das Küchenfenster lässt sich nicht schließen.');
      const photos = page.getByTestId('portal-report-photos');
      await expect(photos).toHaveAttribute('accept', /image\//);
      await photos.setInputFiles(await demoPhoto(page, 'schaden.jpg', 'damage'));
      await page.getByTestId('portal-report-submit').click();
      // The photo is cleaned of its location data before the ticket opens.
      await expect(page.getByTestId('portal-ticket-title')).toHaveText(title, { timeout: 15_000 });
      await expect(page.locator('img.photo')).toHaveCount(1);
      const ticketId = Number(/\/portal\/tickets\/(\d+)/.exec(page.url())?.[1]);

      // The meter reading takes its photo with the rear camera; the reading suite owns sending it.
      await page.goto('/portal/meter-readings');
      const camera = page
        .locator('input[type="file"][data-testid^="portal-reading-photo-"]')
        .first();
      await expect(camera).toHaveAttribute('capture', 'environment');
      await expect(camera).toHaveAttribute('accept', /image\//);
      await camera.setInputFiles(await demoPhoto(page, 'zaehler.jpg', 'room'));
      await expect(page.getByRole('button', { name: 'Take another photo' }).first()).toBeVisible();
      await expect(page.getByText('zaehler.jpg')).toBeVisible();

      // Clean-up: the management closes the ticket.
      const staff = await (await browser.newContext({ baseURL })).newPage();
      await login(staff, USERS.managerA, '/tickets');
      const { version } = await callApiJson<{ version: number }>(
        staff,
        'GET',
        `/api/v1/tickets/${ticketId}`,
      );
      expect(
        await callApi(staff, 'POST', `/api/v1/tickets/${ticketId}/status`, {
          status: 'CANCELLED',
          version,
        }),
      ).toBe(200);
      await staff.context().close();
    },
  );
});
