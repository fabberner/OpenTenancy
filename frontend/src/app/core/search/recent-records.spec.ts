import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';

import { CurrentUserService } from '../auth/current-user.service';
import { RecentRecords } from './recent-records';
import { recordOfUrl, searchLink } from './search-links';

describe('RecentRecords', () => {
  const userId = signal<number | null>(7);

  beforeEach(() => {
    localStorage.clear();
    userId.set(7);
    TestBed.configureTestingModule({
      providers: [{ provide: CurrentUserService, useValue: { userId } }],
    });
  });

  it('keeps the last eight records of detail pages per user, newest first, without duplicates', () => {
    const recent = TestBed.inject(RecentRecords);
    for (let id = 1; id <= 9; id++) {
      recent.visitedPage(`/properties/${id}`, ` Property ${id} `);
    }
    recent.visitedPage('/properties/5?tab=units', 'Property 5');
    recent.visitedPage('/properties', 'Properties');
    recent.visitedPage('/contacts/3', '');

    expect(recent.list().map((r) => r.label)).toEqual([
      'Property 5',
      'Property 9',
      'Property 8',
      'Property 7',
      'Property 6',
      'Property 4',
      'Property 3',
      'Property 2',
    ]);
    expect(JSON.parse(localStorage.getItem('ot.search.recent.7')!)).toHaveLength(8);

    userId.set(8);
    expect(recent.list()).toEqual([]);
  });

  it('remembers nothing without a user', () => {
    userId.set(null);
    const recent = TestBed.inject(RecentRecords);
    recent.visitedPage('/leases/1', 'M-000001');
    expect(localStorage).toHaveLength(0);
  });
});

describe('search links', () => {
  it('lead to the record, documents to the record that holds them', () => {
    expect(searchLink({ kind: 'UNIT', id: 4 })).toBe('/units/4');
    expect(searchLink({ kind: 'DOCUMENT', id: 4, ownerKind: 'LEASE', ownerId: 2 })).toBe(
      '/leases/2',
    );
    expect(recordOfUrl('/tickets/12#history')).toEqual({ kind: 'TICKET', id: 12 });
    expect(recordOfUrl('/accounting/statements/3')).toBeNull();
  });
});
