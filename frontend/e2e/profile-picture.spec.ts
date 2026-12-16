import { deflateSync } from 'node:zlib';

import { Page, expect, test } from '@playwright/test';

import { USERS, login } from './support/login';

/** A 300 × 200 PNG in one color, made here so the test needs no file. */
function png(): Buffer {
  const width = 300;
  const height = 200;
  const crc = (bytes: Buffer) => {
    let c = ~0;
    for (const byte of bytes) {
      c ^= byte;
      for (let k = 0; k < 8; k++) {
        c = c & 1 ? (c >>> 1) ^ 0xedb88320 : c >>> 1;
      }
    }
    return ~c >>> 0;
  };
  const chunk = (type: string, data: Buffer) => {
    const length = Buffer.alloc(4);
    length.writeUInt32BE(data.length);
    const body = Buffer.concat([Buffer.from(type), data]);
    const sum = Buffer.alloc(4);
    sum.writeUInt32BE(crc(body));
    return Buffer.concat([length, body, sum]);
  };
  const header = Buffer.alloc(13);
  header.writeUInt32BE(width, 0);
  header.writeUInt32BE(height, 4);
  header.set([8, 2, 0, 0, 0], 8);
  const row = Buffer.concat([Buffer.from([0]), Buffer.alloc(width * 3, 0x4a)]);
  const pixels = deflateSync(Buffer.concat(Array.from({ length: height }, () => row)));
  return Buffer.concat([
    Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]),
    chunk('IHDR', header),
    chunk('IDAT', pixels),
    chunk('IEND', Buffer.alloc(0)),
  ]);
}

async function setPicture(page: Page): Promise<void> {
  await page.getByTestId('user-menu').click();
  await page.getByTestId('profile-picture').click();
  await page.getByTestId('profile-picture-file').setInputFiles({
    name: 'me.png',
    mimeType: 'image/png',
    buffer: png(),
  });
  await expect(page.getByTestId('profile-picture-crop')).toBeVisible();
  await page.getByTestId('profile-picture-crop').press('ArrowLeft');
  const saved = page.waitForResponse(
    (r) => r.url().includes('/picture') && r.request().method() === 'PUT',
  );
  await page.getByTestId('profile-picture-save').click();
  expect((await saved).status()).toBe(200);
}

async function removePicture(page: Page): Promise<void> {
  await page.getByTestId('user-menu').click();
  await page.getByTestId('profile-picture').click();
  const removed = page.waitForResponse((r) => r.request().method() === 'DELETE');
  await page.getByTestId('profile-picture-remove').click();
  expect((await removed).status()).toBe(204);
}

/** Requirement 112: profile pictures of staff and portal users. */
test.describe('profile pictures', () => {
  test('staff set a picture, see it in the toolbar and the user list, and remove it', async ({
    page,
  }) => {
    await login(page, USERS.adminA);
    await setPicture(page);
    await expect(page.getByTestId('user-menu').getByTestId('avatar-picture')).toBeVisible();

    await page.goto('/settings/users');
    const row = page.getByRole('row', { name: /Alice Admin/ });
    await expect(row.getByTestId('avatar-picture')).toBeVisible();

    await removePicture(page);
    await expect(page.getByTestId('user-menu').getByTestId('avatar-initials')).toHaveAttribute(
      'data-initials',
      'AA',
    );
  });

  test('a tenant sets a picture in the portal', async ({ page }) => {
    await login(page, USERS.tenantA, '/portal');
    await setPicture(page);
    await expect(page.getByTestId('user-menu').getByTestId('avatar-picture')).toBeVisible();
    await removePicture(page);
    await expect(page.getByTestId('user-menu').getByTestId('avatar-initials')).toBeVisible();
  });
});
