import { Component, Injector, runInInjectionContext } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';

import { translocoTesting } from '../../../testing/transloco-testing';
import { FilterOption, LIST_TOOLBAR, quickPeriods } from './list-toolbar';
import { PagedList } from './paged-list';

@Component({
  imports: [LIST_TOOLBAR],
  template: `
    <ot-list-toolbar [list]="list" searchLabel="Search contacts" searchTestId="search">
      <ot-filter-chip
        [list]="list"
        name="status"
        label="Status"
        [options]="statuses"
        testId="status"
      />
      <ot-filter-chip
        [list]="list"
        name="type"
        label="Type"
        [options]="types"
        [multiple]="true"
        testId="type"
      />
      <ot-toggle-chip [list]="list" name="mine" label="Only mine" testId="mine" />
      <ot-period-chip [list]="list" label="Booked" testId="period" />
    </ot-list-toolbar>
  `,
})
class Host {
  readonly list = runInInjectionContext(
    TestBed.inject(Injector),
    () =>
      new PagedList<string>(
        () => Promise.resolve({ items: [], page: 0, size: 20, totalItems: 0 }),
        undefined,
        { filters: ['status', 'type', 'mine', 'from', 'to'] },
      ),
  );
  readonly statuses: readonly FilterOption[] = [
    { value: 'OPEN', label: 'Open' },
    { value: 'DONE', label: 'Done' },
  ];
  readonly types: readonly FilterOption[] = [
    { value: 'A', label: 'Type A' },
    { value: 'B', label: 'Type B' },
  ];
}

describe('list toolbar', () => {
  async function render() {
    await TestBed.configureTestingModule({
      imports: [Host, translocoTesting()],
      providers: [{ provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } }],
    }).compileComponents();
    const fixture = TestBed.createComponent(Host);
    await fixture.whenStable();
    const byTestId = (id: string) => document.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    const click = async (id: string) => {
      byTestId(id)!.click();
      await fixture.whenStable();
    };
    return { fixture, list: fixture.componentInstance.list, byTestId, click };
  }

  it('chooses one value, shows it on the chip and removes it', async () => {
    const { list, byTestId, click } = await render();

    await click('status');
    await click('status-DONE');

    expect(list.filter('status')).toEqual(['DONE']);
    expect(byTestId('status')!.textContent).toContain('Status: Done');
    expect(byTestId('list-reset-filters')).not.toBeNull();

    await click('status-remove');
    expect(list.filter('status')).toEqual([]);
    expect(byTestId('list-reset-filters')).toBeNull();
  });

  it('toggles several values of a multiple choice chip', async () => {
    const { list, click } = await render();

    await click('type');
    await click('type-A');
    await click('type-B');
    expect(list.filter('type')).toEqual(['A', 'B']);

    await click('type-A');
    expect(list.filter('type')).toEqual(['B']);
  });

  it('switches a toggle chip and a period, and resets all filters', async () => {
    const { list, byTestId, click } = await render();

    await click('mine');
    expect(list.filter('mine')).toEqual(['true']);
    expect(byTestId('mine')!.getAttribute('aria-checked')).toBe('true');

    await click('period');
    await click('period-thisYear');
    const year = new Date().getFullYear();
    expect(list.filter('from')).toEqual([`${year}-01-01`]);
    expect(list.filter('to')).toEqual([`${year}-12-31`]);

    list.search('Linden');
    await click('list-reset-filters');
    expect(list.filter('mine')).toEqual([]);
    expect(list.filter('from')).toEqual([]);
    expect(list.searchValue()).toBe('');
  });

  it('searches with the compact search field', async () => {
    const { list, byTestId } = await render();
    const input = byTestId('search') as HTMLInputElement;

    input.value = 'Linden';
    input.dispatchEvent(new Event('input'));

    expect(list.searchValue()).toBe('Linden');
    expect(input.placeholder).toBe('Search contacts');
  });
});

describe('quickPeriods', () => {
  it('computes months and years relative to the day, also across the turn of the year', () => {
    expect(quickPeriods(new Date(2027, 0, 15))).toEqual({
      thisMonth: { from: '2027-01-01', to: '2027-01-31' },
      lastMonth: { from: '2026-12-01', to: '2026-12-31' },
      thisYear: { from: '2027-01-01', to: '2027-12-31' },
      lastYear: { from: '2026-01-01', to: '2026-12-31' },
    });
    expect(quickPeriods(new Date(2028, 2, 1)).lastMonth).toEqual({
      from: '2028-02-01',
      to: '2028-02-29',
    });
  });
});
