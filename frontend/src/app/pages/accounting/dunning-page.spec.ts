import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MatDialog } from '@angular/material/dialog';
import { provideRouter } from '@angular/router';

import {
  Api,
  DunningNoticeResponse,
  approveDunningNotice,
  getDunningSettings,
  listDunningNotices,
  listOpenItemTotals,
  listOpenItems,
  OpenItemResponse,
  proposeDunningNotices,
  updateDunningSettings,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { Notify } from '../../core/notify';
import { translocoTesting } from '../../../testing/transloco-testing';
import { DunningPage } from './dunning-page';

describe('DunningPage', () => {
  const dialog = { open: vi.fn() };
  const feedback = { saved: vi.fn(), failed: vi.fn() };
  const canEditAccounting = signal(true);
  const draft: DunningNoticeResponse = {
    id: 7,
    leaseId: 4,
    leaseReference: 'M-000004',
    tenantNames: ['Café Linde GmbH'],
    propertyName: 'Wohnanlage Lindenhof',
    level: 1,
    status: 'DRAFT',
    fee: 0,
    totalOverdue: 3500,
    ownerAddressMissing: false,
    version: 0,
  };
  const settings = {
    minimumAmount: 10,
    graceDays: 5,
    levels: [
      { level: 1, name: 'Zahlungserinnerung', fee: 0, deadlineDays: 14 },
      { level: 2, name: '1. Mahnung', fee: 0, deadlineDays: 14 },
      { level: 3, name: 'Letzte Mahnung', fee: 0, deadlineDays: 14 },
    ],
    version: -1,
  };
  let api: { invoke: ReturnType<typeof vi.fn> };

  beforeEach(async () => {
    canEditAccounting.set(true);
    api = {
      invoke: vi.fn((fn: unknown, params?: { status?: string; ageBand?: string }) => {
        if (fn === listOpenItemTotals) {
          return Promise.resolve({
            properties: [
              {
                propertyId: 2,
                propertyName: 'Gartenstraße',
                leases: 1,
                totalOverdue: 95,
              },
              {
                propertyId: 1,
                propertyName: 'Wohnanlage Lindenhof',
                leases: 2,
                totalOverdue: 1660.5,
              },
            ],
            leases: 3,
            totalOverdue: 1755.5,
          });
        }
        if (fn === listOpenItems) {
          const all: OpenItemResponse[] = [
            {
              leaseId: 4,
              reference: 'M-000004',
              propertyId: 1,
              propertyName: 'Wohnanlage Lindenhof',
              unitNames: ['Laden 1'],
              tenantNames: ['Café Linde GmbH'],
              totalOverdue: 3500,
              oldestDueDate: '2026-10-05',
              overdueCharges: 4,
              daysOverdue: 54,
              ageBand: 'DAYS_31_TO_60',
              lastLevel: 0,
              terminationHint: true,
            },
            {
              leaseId: 5,
              reference: 'M-000005',
              propertyId: 1,
              propertyName: 'Wohnanlage Lindenhof',
              unitNames: ['WE 02'],
              tenantNames: ['Schulz, Jonas'],
              totalOverdue: 850,
              oldestDueDate: '2026-11-03',
              overdueCharges: 1,
              daysOverdue: 25,
              ageBand: 'UP_TO_30',
              lastLevel: 0,
              terminationHint: false,
            },
          ];
          const items = all.filter((i) => !params?.ageBand || i.ageBand === params.ageBand);
          return Promise.resolve({ items, page: 0, size: 20, totalItems: items.length });
        }
        if (fn === listDunningNotices) {
          const items = params?.status === 'DRAFT' ? [draft] : [];
          return Promise.resolve({ items, page: 0, size: 20, totalItems: items.length });
        }
        if (fn === getDunningSettings) {
          return Promise.resolve(settings);
        }
        if (fn === proposeDunningNotices) {
          return Promise.resolve({ drafts: 1 });
        }
        if (fn === updateDunningSettings) {
          return Promise.resolve({ ...settings, version: 0 });
        }
        if (fn === approveDunningNotice) {
          return Promise.resolve({ ...draft, status: 'APPROVED', letterLanguage: 'en' });
        }
        return Promise.resolve({ ...draft, status: 'APPROVED' });
      }),
    };
    await TestBed.configureTestingModule({
      imports: [DunningPage, translocoTesting()],
      providers: [
        provideRouter([]),
        // Tabs switch their content after an animation; without animations right away.
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
        { provide: Api, useValue: api },
        { provide: MatDialog, useValue: dialog },
        { provide: SaveFeedback, useValue: feedback },
        {
          provide: CurrentUserService,
          useValue: {
            canEditAccounting,
            canReadFinances: () => false,
            canEditMasterData: () => false,
            canExportDatev: () => false,
            canApproveAccounting: canEditAccounting,
            canEditAccountingSettings: canEditAccounting,
            canExportReports: canEditAccounting,
          },
        },
      ],
    }).compileComponents();
  });

  async function render() {
    const fixture = TestBed.createComponent(DunningPage);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    const tab = async (index: number) => {
      element.querySelectorAll<HTMLElement>('mat-tab-group [role="tab"]')[index].click();
      await fixture.whenStable();
    };
    return { fixture, byTestId, tab };
  }

  it('shows the open items with the termination hint', async () => {
    const { byTestId } = await render();

    expect(byTestId('open-item-4')?.textContent).toContain('Café Linde GmbH');
    expect(byTestId('open-item-4')?.textContent).toContain('€3,500.00');
    expect(byTestId('termination-hint-4')?.textContent).toContain('Check termination');
  });

  it('shows the age of the arrears and filters by age band', async () => {
    // Requirement 066, decision 231.
    const { fixture, byTestId } = await render();

    expect(byTestId('open-item-age-4')?.textContent).toContain('54 days');
    expect(byTestId('open-item-age-4')?.textContent).toContain('31–60 days');
    // Requirement 193: the age is a filter chip; its options open in a menu.
    byTestId('open-items-age-filter')!.click();
    fixture.detectChanges();
    await fixture.whenStable();
    document.querySelector<HTMLElement>('[data-testid="open-items-age-filter-UP_TO_30"]')!.click();
    fixture.detectChanges();
    await fixture.whenStable();

    expect(byTestId('open-item-4')).toBeNull();
    expect(byTestId('open-item-5')).not.toBeNull();
    // Requirement 214 (L8): the server filters; the totals follow the filters.
    expect(api.invoke).toHaveBeenCalledWith(
      listOpenItems,
      expect.objectContaining({ ageBand: 'UP_TO_30' }),
    );
    expect(api.invoke).toHaveBeenCalledWith(
      listOpenItemTotals,
      expect.objectContaining({ ageBand: 'UP_TO_30' }),
    );
  });

  it('filters by dunning level with the names of the settings', async () => {
    const { fixture, byTestId } = await render();

    byTestId('open-items-level-filter')!.click();
    fixture.detectChanges();
    await fixture.whenStable();
    expect(
      document.querySelector('[data-testid="open-items-level-filter-0"]')?.textContent,
    ).toContain('No notice');
    const first = document.querySelector<HTMLElement>('[data-testid="open-items-level-filter-1"]')!;
    expect(first.textContent).toContain('Zahlungserinnerung');
    first.click();
    fixture.detectChanges();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(listOpenItems, expect.objectContaining({ level: 1 }));
  });

  it('sorts by age on the server', async () => {
    const { fixture, byTestId } = await render();

    byTestId('open-items')!
      .querySelector<HTMLElement>('th.mat-column-age .mat-sort-header-container')!
      .click();
    fixture.detectChanges();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(
      listOpenItems,
      expect.objectContaining({ sort: 'daysOverdue,asc' }),
    );
  });

  it('shows the total per property below the list', async () => {
    const { byTestId } = await render();

    expect(byTestId('open-items-total-1')?.textContent).toContain('Wohnanlage Lindenhof');
    expect(byTestId('open-items-total-1')?.textContent).toContain('€1,660.50');
    expect(byTestId('open-items-total-2')?.textContent).toContain('€95.00');
    expect(byTestId('open-items-total')?.textContent).toContain('€1,755.50');
    expect(byTestId('open-items-total')?.textContent).toContain('3');
    // Only the name of the row is a header; the numbers are data.
    expect(byTestId('open-items-total')?.querySelectorAll('th[scope="row"]')).toHaveLength(1);
    expect(byTestId('open-items-total')?.querySelectorAll('td')).toHaveLength(2);
  });

  it('creates proposals and approves the selected drafts', async () => {
    const { fixture, byTestId, tab } = await render();
    await tab(1);

    byTestId('dunning-propose')!.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(proposeDunningNotices);

    byTestId('draft-select-7')!.querySelector('input')!.click();
    await fixture.whenStable();
    const confirm = vi.spyOn(TestBed.inject(Notify), 'confirm');
    byTestId('dunning-approve-selected')!.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(approveDunningNotice, { id: 7, body: { version: 0 } });
    // Requirement 217: approving several ends with the letters per language.
    expect(confirm).toHaveBeenCalledWith('1 dunning letters approved: 0 in German, 1 in English.');
  });

  it('saves the settings with fees per level', async () => {
    const { fixture, byTestId, tab } = await render();
    await tab(3);

    const fee = byTestId('dunning-fee-2') as HTMLInputElement;
    fee.value = '2.5';
    fee.dispatchEvent(new Event('input'));
    await fixture.whenStable();
    byTestId('dunning-settings-save')!.click();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(updateDunningSettings, {
      body: {
        minimumAmount: 10,
        graceDays: 5,
        rentMissingAfterDays: 3,
        levels: [
          { level: 1, name: 'Zahlungserinnerung', fee: 0, deadlineDays: 14 },
          { level: 2, name: '1. Mahnung', fee: 2.5, deadlineDays: 14 },
          { level: 3, name: 'Letzte Mahnung', fee: 0, deadlineDays: 14 },
        ],
        version: -1,
      },
    });
  });

  it('offers no actions to readers', async () => {
    canEditAccounting.set(false);
    const { byTestId, tab } = await render();
    await tab(1);

    expect(byTestId('dunning-propose')).toBeNull();
    expect(byTestId('draft-approve-7')).toBeNull();
  });
});
