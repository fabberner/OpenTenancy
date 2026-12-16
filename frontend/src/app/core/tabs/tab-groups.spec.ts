import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, Router, convertToParamMap } from '@angular/router';
import { BehaviorSubject } from 'rxjs';

import { translocoTesting } from '../../../testing/transloco-testing';
import { TabGroup, TabGroups, visibleGroups } from './tab-groups';
import { TabState } from './tab-state';

const GROUPS: readonly TabGroup[] = [
  {
    name: 'overview',
    icon: 'dashboard',
    label: 'tabGroups.overview',
    tabs: [{ name: 'overview', icon: 'dashboard', label: 'x' }],
  },
  {
    name: 'finances',
    icon: 'euro',
    label: 'tabGroups.finances',
    tabs: [
      { name: 'owners', icon: 'groups', label: 'x' },
      { name: 'financing', icon: 'account_balance', label: 'x' },
    ],
  },
  {
    name: 'file',
    icon: 'folder',
    label: 'tabGroups.file',
    tabs: [{ name: 'documents', icon: 'folder', label: 'x' }],
  },
];

@Component({
  imports: [TabGroups],
  template: `<ot-tab-groups [state]="tabs" [groups]="groups" prefix="property">
    <p class="content">{{ tabs.current() }}</p>
  </ot-tab-groups>`,
})
class Host {
  readonly names = signal(['overview', 'owners', 'financing', 'documents']);
  readonly tabs = new TabState(this.names);
  readonly groups = GROUPS;
}

describe('TabGroups (requirement 123)', () => {
  const params = new BehaviorSubject(convertToParamMap({ tab: 'financing' }));
  const navigate = vi.fn((_: unknown[], extras: { queryParams: { tab: string | null } }) => {
    params.next(convertToParamMap(extras.queryParams.tab ? { tab: extras.queryParams.tab } : {}));
    return Promise.resolve(true);
  });

  async function render() {
    await TestBed.configureTestingModule({
      imports: [Host, translocoTesting()],
      providers: [
        {
          provide: ActivatedRoute,
          useValue: { queryParamMap: params, snapshot: { queryParamMap: params.value } },
        },
        { provide: Router, useValue: { navigate } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(Host);
    await fixture.whenStable();
    return { fixture, element: fixture.nativeElement as HTMLElement };
  }

  it('leaves out hidden tabs and empty groups', () => {
    expect(visibleGroups(GROUPS, ['overview', 'documents']).map((g) => g.name)).toEqual([
      'overview',
      'file',
    ]);
    expect(visibleGroups(GROUPS, ['owners'])[0].tabs.map((t) => t.name)).toEqual(['owners']);
  });

  it('shows the groups, the tabs of the open group and the open tab from the URL', async () => {
    const { element } = await render();
    expect(element.querySelectorAll('.groups button')).toHaveLength(3);
    expect(element.querySelector('.property-group-finances')!.getAttribute('aria-selected')).toBe(
      'true',
    );
    expect(
      element.querySelector('.property-group-finances')!.getAttribute('data-tab-classes'),
    ).toBe('property-tab-owners property-tab-financing');
    expect(
      element.querySelector('button.property-tab-financing')!.getAttribute('aria-selected'),
    ).toBe('true');
    expect(element.querySelector('.content')!.textContent).toBe('financing');
  });

  it('opens the first tab of a group; a group with one tab shows no tab row', async () => {
    const { fixture, element } = await render();
    (element.querySelector('.property-group-file') as HTMLElement).click();
    await fixture.whenStable();
    expect(navigate).toHaveBeenLastCalledWith(
      [],
      expect.objectContaining({ queryParams: { tab: 'documents' } }),
    );
    expect(element.querySelector('.content')!.textContent).toBe('documents');
    expect(element.querySelector('nav.tabs')).toBeNull();
    expect(element.querySelector('.property-tab-documents')!.getAttribute('aria-selected')).toBe(
      'true',
    );
  });
});
