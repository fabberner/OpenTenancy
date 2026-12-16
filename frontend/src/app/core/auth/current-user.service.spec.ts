import { ApplicationRef } from '@angular/core';
import { TestBed } from '@angular/core/testing';

import { Api, MeResponse } from '../../api';
import { CurrentUserService } from './current-user.service';

describe('CurrentUserService', () => {
  async function serviceFor(me: () => Promise<MeResponse>) {
    TestBed.configureTestingModule({
      providers: [{ provide: Api, useValue: { invoke: vi.fn(me) } }],
    });
    const service = TestBed.inject(CurrentUserService);
    await TestBed.inject(ApplicationRef).whenStable();
    return service;
  }

  it('shows actions by the permissions from the backend, not by roles', async () => {
    const service = await serviceFor(() =>
      Promise.resolve({
        userId: 5,
        organizationId: 1,
        tour: 'SEEN',
        organizationLanguage: 'de',
        sessionTimeoutMinutes: 30,
        colourScheme: 'BLUE',
        setupPending: false,
        roles: ['CLERK'],
        permissions: ['MASTER_DATA_WRITE', 'STATEMENT_PREPARE', 'PERSONAL_DATA_READ'],
      }),
    );

    expect(service.userId()).toBe(5);
    expect(service.roles()).toEqual(['CLERK']);
    expect(service.canEditMasterData()).toBe(true);
    expect(service.canPrepareStatements()).toBe(true);
    expect(service.canSeePersonalData()).toBe(true);
    expect(service.canApproveLeases()).toBe(false);
    expect(service.canApproveAccounting()).toBe(false);
    expect(service.canEditTemplates()).toBe(false);
    expect(service.isAdmin()).toBe(false);
    expect(service.canAdministerUsers()).toBe(false);
  });

  it('recognizes administrators', async () => {
    const service = await serviceFor(() =>
      Promise.resolve({
        userId: 1,
        organizationId: 1,
        tour: 'SEEN',
        organizationLanguage: 'de',
        sessionTimeoutMinutes: 30,
        colourScheme: 'BLUE',
        setupPending: false,
        roles: ['ADMIN'],
        permissions: ['ORGANIZATION_ADMIN', 'USER_ADMIN', 'MASTER_DATA_WRITE'],
      }),
    );

    expect(service.isAdmin()).toBe(true);
    expect(service.canAdministerUsers()).toBe(true);
  });

  it('has no permissions if the user cannot be loaded', async () => {
    const service = await serviceFor(() => Promise.reject(new Error('403')));

    expect(service.userId()).toBeNull();
    expect(service.roles()).toEqual([]);
    expect(service.isAdmin()).toBe(false);
    expect(service.canEditMasterData()).toBe(false);
  });
});
