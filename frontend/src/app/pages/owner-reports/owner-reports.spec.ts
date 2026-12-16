import { TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { MatSnackBar } from '@angular/material/snack-bar';
import { provideRouter } from '@angular/router';

import {
  Api,
  OwnerReportsResponse,
  listOwnerReports,
  setOwnerMonthlyReport,
  setOwnerReportsEnabled,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { OwnerReportsPage, previousMonth, shiftMonth } from './owner-reports-page';

const response: OwnerReportsResponse = {
  period: '2026-11',
  enabled: true,
  owners: [
    {
      contactId: 1,
      ownerName: 'Mustermann, Max',
      properties: ['Wohnanlage Lindenhof'],
      switchedOff: false,
      portalAccess: false,
      createdAt: '2026-12-05T05:30:00Z',
      delivery: 'EMAIL',
      documentId: 9,
    },
    {
      contactId: 2,
      ownerName: 'Beispiel, Kim',
      properties: ['Altbau Gartenstraße'],
      switchedOff: true,
      portalAccess: false,
    },
  ],
};

describe('owner report months', () => {
  it('starts with the previous month and moves over year ends', () => {
    expect(previousMonth(new Date(2026, 0, 7))).toBe('2025-12');
    expect(shiftMonth('2026-12', 1)).toBe('2027-01');
    expect(shiftMonth('2026-01', -1)).toBe('2025-12');
  });
});

describe('OwnerReportsPage (requirement 186)', () => {
  it('lists the owners with the state of their report and switches', async () => {
    const api = {
      invoke: vi.fn((...args: unknown[]) =>
        Promise.resolve(args[0] === listOwnerReports ? response : undefined),
      ),
    };
    await TestBed.configureTestingModule({
      imports: [OwnerReportsPage, translocoTesting()],
      providers: [
        provideRouter([]),
        { provide: Api, useValue: api },
        { provide: MatDialog, useValue: { open: vi.fn() } },
        { provide: MatSnackBar, useValue: { open: vi.fn() } },
        { provide: SaveFeedback, useValue: { failed: vi.fn() } },
        {
          provide: CurrentUserService,
          useValue: {
            canEditMasterData: () => true,
            canReadFinances: () => false,
            canExportDatev: () => false,
          },
        },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(OwnerReportsPage);
    await fixture.whenStable();
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    expect(api.invoke).toHaveBeenCalledWith(listOwnerReports, { period: previousMonth() });
    expect(byTestId('owner-report-state-1')?.textContent).toContain('Sent by email');
    expect(byTestId('owner-report-state-2')?.textContent).toContain('Switched off');
    expect(byTestId('owner-report-open-1')).not.toBeNull();
    expect(byTestId('owner-report-open-2')).toBeNull();

    byTestId('owner-report-switch-2')!.querySelector('button')!.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(setOwnerMonthlyReport, {
      contactId: 2,
      body: { enabled: true },
    });
    byTestId('owner-report-enabled')!.querySelector('button')!.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(setOwnerReportsEnabled, { body: { enabled: false } });

    byTestId('owner-report-next')!.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(listOwnerReports, {
      period: shiftMonth(previousMonth(), 1),
    });
  });
});
