import { ComponentFixture } from '@angular/core/testing';

/**
 * Opens a tab of a detail page by its class, e.g. `lease-tab-rent` (requirement 044). Tabs sit in groups (requirement
 * 123): a tab of another group is reached through its group, whose link lists the classes of its tabs.
 */
export async function openTab(
  fixture: ComponentFixture<unknown>,
  labelClass: string,
): Promise<void> {
  const root = fixture.nativeElement as HTMLElement;
  let label = root.querySelector<HTMLElement>(`button.${labelClass}`);
  if (!label) {
    const group = root.querySelector<HTMLElement>(`[data-tab-classes~="${labelClass}"]`);
    if (!group) {
      throw new Error(`No tab ${labelClass}`);
    }
    group.click();
    await fixture.whenStable();
    label = root.querySelector<HTMLElement>(`button.${labelClass}`);
  }
  label?.click();
  await fixture.whenStable();
}
