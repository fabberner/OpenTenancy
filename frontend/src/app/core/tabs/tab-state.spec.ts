import { Injector, runInInjectionContext, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, Router, convertToParamMap } from '@angular/router';
import { BehaviorSubject } from 'rxjs';

import { TabState } from './tab-state';

describe('TabState', () => {
  function create(tab: string | null, names = signal(['overview', 'parties', 'account'])) {
    const params = new BehaviorSubject(convertToParamMap(tab ? { tab } : {}));
    const navigate = vi.fn(() => Promise.resolve(true));
    TestBed.configureTestingModule({
      providers: [
        {
          provide: ActivatedRoute,
          useValue: { queryParamMap: params, snapshot: { queryParamMap: params.value } },
        },
        { provide: Router, useValue: { navigate } },
      ],
    });
    const state = runInInjectionContext(TestBed.inject(Injector), () => new TabState(names));
    return { state, navigate, params, names };
  }

  it('opens the tab of the URL and the first tab for unknown names', () => {
    expect(create('account').state.index()).toBe(2);
    TestBed.resetTestingModule();
    expect(create('secret').state.current()).toBe('overview');
  });

  it('writes the chosen tab to the URL, the first tab without parameter', () => {
    const { state, navigate } = create(null);
    state.select(1);
    expect(navigate).toHaveBeenLastCalledWith(
      [],
      expect.objectContaining({ queryParams: { tab: 'parties' }, replaceUrl: true }),
    );
    state.select(0);
    expect(navigate).toHaveBeenCalledTimes(1);
  });

  it('follows hidden tabs and changes of the URL', () => {
    const { state, params, names } = create('account');
    names.set(['overview', 'account']);
    expect(state.index()).toBe(1);
    params.next(convertToParamMap({ tab: 'overview' }));
    expect(state.index()).toBe(0);
  });
});
