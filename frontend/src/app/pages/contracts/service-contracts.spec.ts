import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';

import { Api } from '../../api/api';
import { createServiceContract } from '../../api/fn/service-contracts/create-service-contract';
import { listCostTypes } from '../../api/fn/cost-types/list-cost-types';
import { listProperties } from '../../api/fn/properties/list-properties';
import { listUnits } from '../../api/fn/units/list-units';
import { updateServiceContract } from '../../api/fn/service-contracts/update-service-contract';
import type { ServiceContractResponse } from '../../api/models/service-contract-response';
import { listContacts } from '../../api/fn/contacts/list-contacts';
import { listServiceContracts } from '../../api/fn/service-contracts/list-service-contracts';
import { MatDialog } from '@angular/material/dialog';
import { provideRouter } from '@angular/router';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { ServiceContractDialog } from './service-contract-dialog';
import { ServiceContractList } from './service-contract-list';
import { noticeSoon, statusIcon } from './service-contracts';

const CONTRACT = {
  id: 3,
  propertyId: 7,
  propertyName: 'Lindenhof',
  contactId: 11,
  contactName: 'Hausservice Kramer GmbH',
  subject: 'Hausmeisterdienst',
  trade: 'Hausmeister',
  apportionable: true,
  startDate: '2026-01-01',
  minimumTermMonths: 24,
  renewalMonths: 12,
  noticeAmount: 3,
  noticeUnit: 'MONTHS',
  noticeTo: 'TERM',
  scope: [{ buildingId: 2, name: 'Haus A' }],
  amounts: [],
  status: 'RUNNING',
  nextEnd: '2027-12-31',
  lastNoticeDay: '2027-09-30',
  documents: [],
  version: 4,
} as ServiceContractResponse;

describe('service contracts (requirement 174)', () => {
  it('highlights a last day of notice within 30 days', () => {
    expect(noticeSoon(CONTRACT, '2027-09-01')).toBe(true);
    expect(noticeSoon(CONTRACT, '2027-08-30')).toBe(false);
    expect(noticeSoon(CONTRACT, '2027-10-01')).toBe(false);
    expect(noticeSoon({ ...CONTRACT, lastNoticeDay: undefined }, '2027-09-01')).toBe(false);
  });

  it('shows the status with an icon, not by color alone', () => {
    expect(statusIcon('RUNNING')).toBe('autorenew');
    expect(statusIcon('NOTICE_GIVEN')).toBe('event_busy');
    expect(statusIcon('ENDED')).toBe('block');
  });

  async function render(data: { propertyId?: number; contract?: ServiceContractResponse }) {
    const api = {
      invoke: vi.fn((...args: unknown[]) => {
        const fn = args[0];
        if (fn === listProperties) {
          return Promise.resolve({ items: [{ id: 7, name: 'Lindenhof' }] });
        }
        if (fn === listCostTypes) {
          return Promise.resolve([{ id: 9, name: 'Hauswart', active: true }]);
        }
        if (fn === createServiceContract || fn === updateServiceContract) {
          return Promise.resolve(CONTRACT);
        }
        if (fn === listUnits) {
          return Promise.resolve([]);
        }
        return Promise.resolve({ buildings: [], items: [] });
      }),
    };
    const close = vi.fn();
    TestBed.configureTestingModule({
      imports: [ServiceContractDialog, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: MatDialogRef, useValue: { close } },
        { provide: MAT_DIALOG_DATA, useValue: data },
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ],
    });
    const fixture = TestBed.createComponent(ServiceContractDialog);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    return { api, close, fixture, element };
  }

  it('records a contract with its first amount and scope', async () => {
    const { api, close, fixture } = await render({ propertyId: 7 });
    const form = (
      fixture.componentInstance as unknown as { form: { patchValue: (v: object) => void } }
    ).form;
    form.patchValue({
      provider: { id: 11, displayName: 'Hausservice Kramer GmbH', trades: ['Hausmeister'] },
      subject: ' Hausmeisterdienst ',
      trade: 'Hausmeister',
      scope: ['b2', 'u5'],
      costTypeId: 9,
      startDate: '2026-01-01',
      minimumTermMonths: 24,
      renewalMonths: 12,
      amount: 250,
      amountPeriod: 'MONTH',
    });
    (fixture.nativeElement as HTMLElement)
      .querySelector('form')!
      .dispatchEvent(new Event('submit'));
    await fixture.whenStable();

    const call = api.invoke.mock.calls.find((c) => c[0] === createServiceContract)!;
    expect(call[1]).toEqual({
      body: expect.objectContaining({
        propertyId: 7,
        contactId: 11,
        subject: 'Hausmeisterdienst',
        trade: 'Hausmeister',
        costTypeId: 9,
        buildingIds: [2],
        unitIds: [5],
        minimumTermMonths: 24,
        renewalMonths: 12,
        noticeAmount: 3,
        noticeUnit: 'MONTHS',
        noticeTo: 'TERM',
        amount: 250,
        amountPeriod: 'MONTH',
      }),
    });
    expect(close).toHaveBeenCalledWith(CONTRACT);
  });

  it('changes a contract with its version and without a new amount', async () => {
    const { api, fixture } = await render({ contract: CONTRACT });
    (fixture.nativeElement as HTMLElement)
      .querySelector('form')!
      .dispatchEvent(new Event('submit'));
    await fixture.whenStable();

    const call = api.invoke.mock.calls.find((c) => c[0] === updateServiceContract)!;
    const body = (call[1] as unknown as { id: number; body: Record<string, unknown> }).body;
    expect(call[1]).toMatchObject({ id: 3, body: { version: 4, buildingIds: [2], contactId: 11 } });
    expect(body).not.toHaveProperty('amount');
  });
});

describe('service contract list filters (requirement 221)', () => {
  it('filters by provider and trade, also on the tab of a property', async () => {
    const api = {
      invoke: vi.fn((fn: unknown) =>
        Promise.resolve(
          fn === listContacts
            ? { items: [{ id: 11, displayName: 'Hausservice Kramer GmbH' }] }
            : fn === listServiceContracts
              ? { items: [CONTRACT], page: 0, size: 20, totalItems: 1 }
              : { items: [] },
        ),
      ),
    };
    TestBed.configureTestingModule({
      imports: [ServiceContractList, translocoTesting()],
      providers: [
        provideRouter([]),
        { provide: Api, useValue: api },
        { provide: MatDialog, useValue: { open: vi.fn() } },
        { provide: CurrentUserService, useValue: { canEditMasterData: () => false } },
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ],
    });
    const fixture = TestBed.createComponent(ServiceContractList);
    fixture.componentRef.setInput('propertyId', 7);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    expect(element.querySelector('[data-testid="contract-provider-filter"]')).not.toBeNull();
    expect(element.querySelector('[data-testid="contract-trade-filter"]')).not.toBeNull();
    // Requirement 134: the row opens the contract through the link in it.
    const row = element.querySelector(`[data-testid="contract-${CONTRACT.id}"]`)!;
    expect(row.classList).toContain('ot-row-link');
    expect(row.querySelector('a')?.getAttribute('href')).toBe(`/service-contracts/${CONTRACT.id}`);
    expect(api.invoke).toHaveBeenCalledWith(listContacts, {
      types: ['SERVICE_PROVIDER'],
      size: 100,
      sort: 'name',
    });

    const page = fixture.componentInstance as unknown as {
      contracts: { setFilter(name: string, values: string[]): void };
      providerOptions: { options(): { value: string; label: string }[] };
    };
    expect(page.providerOptions.options()).toEqual([
      { value: '11', label: 'Hausservice Kramer GmbH' },
    ]);
    page.contracts.setFilter('contactId', ['11']);
    page.contracts.setFilter('trade', ['Hausmeister']);
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenLastCalledWith(
      listServiceContracts,
      expect.objectContaining({ propertyId: 7, contactId: 11, trade: 'Hausmeister' }),
    );
  });
});
