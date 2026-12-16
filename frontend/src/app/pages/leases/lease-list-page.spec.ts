import { TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { Router, provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { signal } from '@angular/core';

import { Api, LeaseSummaryResponse, listLeases, listSubsidyWarnings } from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { LeaseFormDialog } from './lease-form-dialog';
import { LeaseListPage } from './lease-list-page';

describe('LeaseListPage', () => {
  const dialog = { open: vi.fn() };
  const canEditMasterData = signal(true);
  const lease: LeaseSummaryResponse = {
    id: 1,
    reference: 'M-000001',
    propertyId: 7,
    propertyName: 'Wohnanlage Lindenhof',
    unitNames: ['TG 01', 'WE 01'],
    tenantNames: ['Schulz, Jonas', 'Schulz, Mia'],
    startDate: '2019-04-01',
    status: 'ACTIVE',
    currentRent: 1155,
  };
  let api: { invoke: ReturnType<typeof vi.fn> };

  beforeEach(async () => {
    dialog.open.mockReset();
    canEditMasterData.set(true);
    api = {
      invoke: vi.fn((fn: unknown) =>
        Promise.resolve(
          fn === listSubsidyWarnings ? [] : { items: [lease], page: 0, size: 20, totalItems: 1 },
        ),
      ),
    };
    await TestBed.configureTestingModule({
      imports: [LeaseListPage, translocoTesting()],
      providers: [
        provideRouter([]),
        { provide: Api, useValue: api },
        { provide: MatDialog, useValue: dialog },
        {
          provide: CurrentUserService,
          useValue: { canEditMasterData, canExportReports: canEditMasterData },
        },
      ],
    }).compileComponents();
  });

  async function render() {
    const fixture = TestBed.createComponent(LeaseListPage);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    return { fixture, byTestId };
  }

  it('lists leases with tenants, units, period, status and current rent', async () => {
    const { byTestId } = await render();

    expect(api.invoke).toHaveBeenCalledWith(listLeases, { page: 0, size: 20 });
    const row = byTestId('lease-row-1')!.textContent!;
    expect(row).toContain('Schulz, Jonas; Schulz, Mia');
    expect(row).toContain('M-000001');
    expect(row).toContain('TG 01, WE 01');
    expect(row).toContain('01/04/2019 – …');
    expect(row).toContain('Active');
    expect(row).toContain('€1,155.00');
  });

  it('opens a lease with a click anywhere in its row (requirement 134)', async () => {
    const { byTestId } = await render();
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
    const row = byTestId('lease-row-1')!;

    expect(row.classList).toContain('ot-row-link');
    expect(byTestId('lease-link-1')?.getAttribute('href')).toBe('/leases/1');
    row.querySelector<HTMLElement>('td:last-child')!.click();

    expect(String(navigate.mock.calls[0][0])).toBe('/leases/1');
  });

  it('filters by status', async () => {
    const { fixture, byTestId } = await render();

    byTestId('lease-status-filter')!.click();
    await fixture.whenStable();
    document.querySelector<HTMLElement>('[data-testid="lease-status-filter-DRAFT"]')!.click();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenLastCalledWith(
      listLeases,
      expect.objectContaining({ page: 0, size: 20, status: ['DRAFT'] }),
    );
  });

  it('opens a new lease after creating it', async () => {
    dialog.open.mockReturnValue({ afterClosed: () => of({ id: 9 }) });
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    const { fixture, byTestId } = await render();

    byTestId('lease-create')!.click();
    await fixture.whenStable();

    expect(dialog.open).toHaveBeenCalledWith(LeaseFormDialog, { data: {} });
    expect(navigate).toHaveBeenCalledWith(['/leases', 9]);
  });

  it('offers no creation to read-only roles', async () => {
    canEditMasterData.set(false);
    const { byTestId } = await render();

    expect(byTestId('lease-create')).toBeNull();
  });
});
