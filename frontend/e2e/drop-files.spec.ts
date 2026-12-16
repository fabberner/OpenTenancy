import { Page, expect, test } from '@playwright/test';

import { USERS, login } from './support/login';

/** Drops files onto the page the way a browser does: dragenter, dragover and drop with a DataTransfer. */
async function dropFile(page: Page, name: string, content: string, type: string): Promise<void> {
  await page.evaluate(
    ([fileName, text, mime]) => {
      const transfer = new DataTransfer();
      transfer.items.add(new File([text], fileName, { type: mime }));
      for (const kind of ['dragenter', 'dragover', 'drop']) {
        document.body.dispatchEvent(
          new DragEvent(kind, { bubbles: true, cancelable: true, dataTransfer: transfer }),
        );
      }
    },
    [name, content, type] as const,
  );
}

/** Drop files onto the application (requirement 157). */
test.describe('drop files', () => {
  test('a PDF dropped on a property page is filed with that property', async ({ page }) => {
    const name = `E2E-Abgelegt-${Date.now()}.pdf`;
    // The first demo property.
    await login(page, USERS.managerA, '/properties/1');
    await expect(page.getByRole('heading', { level: 1 })).toBeVisible();

    await dropFile(
      page,
      name,
      '%PDF-1.4\n1 0 obj\n<<>>\nendobj\ntrailer\n<<>>\n%%EOF\n',
      'application/pdf',
    );
    const drop = page.locator('mat-dialog-container');
    await expect(drop.getByTestId('drop-files')).toContainText(name);
    await expect(drop.getByTestId('drop-target-property')).toBeVisible();
    await drop.getByTestId('drop-file').click();

    const upload = page.locator('mat-dialog-container');
    await expect(upload).toContainText(name);
    await upload.getByTestId('document-category').click();
    await page.getByTestId('document-category-PLAN').click();
    await upload.getByTestId('document-upload').click();
    await expect(page.locator('mat-dialog-container')).toHaveCount(0);
  });

  test('an invoice dropped on a property becomes a new bill with the file', async ({ page }) => {
    await login(page, USERS.managerA, '/properties/1');
    await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
    await dropFile(page, 'Rechnung.pdf', '%PDF-1.4', 'application/pdf');
    await page.getByTestId('drop-bill').click();
    const bill = page.locator('mat-dialog-container');
    await expect(bill.getByTestId('bill-property')).toContainText('Geschäftshaus am Markt');
    await expect(bill).toContainText('Rechnung.pdf');
  });

  test('a workbook dropped anywhere opens the property workbook import', async ({ page }) => {
    await login(page, USERS.managerA, '/tasks');
    await dropFile(page, 'Liegenschaft.xlsx', 'not really excel', 'application/octet-stream');
    await page.getByTestId('drop-workbook').click();
    await expect(page.getByTestId('workbook-error')).toBeVisible();
  });
});
