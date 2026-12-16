import { expect, test } from '@playwright/test';

import { USERS, login } from '../e2e/support/login';
import { forEachLanguage, settle, shoot } from './support/shoot';

/** Screenshot of the chapter "Documents" (requirement 157): the window after dropping a file on a property. */
forEachLanguage((language) => {
  test('documents-drop', async ({ page }) => {
    await login(page, USERS.managerA, '/properties/1');
    await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
    await page.evaluate(
      (name) => {
        const transfer = new DataTransfer();
        transfer.items.add(new File(['%PDF-1.4'], name, { type: 'application/pdf' }));
        for (const kind of ['dragenter', 'dragover', 'drop']) {
          document.body.dispatchEvent(
            new DragEvent(kind, { bubbles: true, cancelable: true, dataTransfer: transfer }),
          );
        }
      },
      language === 'de' ? 'Rechnung-Hausmeister.pdf' : 'Invoice-caretaker.pdf',
    );
    const dialog = page.locator('mat-dialog-container');
    await expect(dialog.getByTestId('drop-property')).toBeVisible();
    await settle(page);
    await shoot(page, language, 'documents', 'drop', { area: dialog });
  });
});
