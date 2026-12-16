import { Page, expect } from '@playwright/test';

/**
 * Opens a tab of a detail page by its class, e.g. `lease-tab-rent` (requirement 044). Tabs sit in groups (requirement
 * 123): a tab of another group is reached through its group link, which lists the classes of its tabs in
 * `data-tab-classes`; a group with a single tab opens it directly. Clicks are dispatched, because on narrow screens a
 * link can sit behind the scroll buttons of the tab bar.
 */
export async function openTab(page: Page, labelClass: string): Promise<void> {
  const label = page.locator(`.${labelClass}`);
  const group = page.locator(`[data-tab-classes~="${labelClass}"]`);
  // The page may still be loading after a navigation: wait as long as a click would.
  await group.waitFor({ state: 'attached' });
  if ((await group.getAttribute('aria-selected')) !== 'true') {
    await group.dispatchEvent('click');
    await expect(group).toHaveAttribute('aria-selected', 'true');
  }
  if ((await label.getAttribute('aria-selected')) !== 'true') {
    await label.dispatchEvent('click');
  }
  await expect(label).toHaveAttribute('aria-selected', 'true');
}
