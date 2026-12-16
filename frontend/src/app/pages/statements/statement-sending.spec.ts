import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { provideRouter } from '@angular/router';

import {
  Api,
  StatementSummaryResponse,
  listStatementDeadlines,
  postStatement,
  sendStatement,
} from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { StatementDeadlinesPage } from './statement-deadlines-page';
import { StatementSendData, StatementSendDialog } from './statement-send-dialog';

const statement: StatementSummaryResponse = {
  id: 21,
  runId: 3,
  leaseId: 13,
  tenantNames: ['Gamma, Test'],
  periodFrom: '2025-01-01',
  periodTo: '2025-06-30',
  totalCosts: 625.9,
  totalPrepayments: 360,
  balance: 265.9,
  laborCost: 0,
  billed: true,
  status: 'DRAFT',
  statementVersion: 1,
  deadlineMissed: false,
  undelivered: false,
  version: 2,
};

describe('StatementSendDialog', () => {
  async function render(data: StatementSendData = { statement, deadline: '2026-12-31' }) {
    const dialogRef = { close: vi.fn() };
    const api = { invoke: vi.fn().mockResolvedValue({ ...statement, status: 'SENT' }) };
    await TestBed.configureTestingModule({
      imports: [StatementSendDialog, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: SaveFeedback, useValue: { saved: vi.fn(), failed: vi.fn() } },
        { provide: MatDialogRef, useValue: dialogRef },
        { provide: MAT_DIALOG_DATA, useValue: data },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(StatementSendDialog);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    const setDate = async (value: string) => {
      const input = byTestId('send-date') as HTMLInputElement;
      input.value = value;
      input.dispatchEvent(new Event('input'));
      await fixture.whenStable();
    };
    return { api, dialogRef, element, byTestId, setDate, fixture };
  }

  it('records the sending date with the version', async () => {
    const { api, dialogRef, byTestId, setDate, fixture } = await render();

    await setDate('2026-02-01');
    expect(byTestId('send-late')).toBeNull();
    byTestId('send-save')!.click();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(sendStatement, {
      id: 21,
      body: { sentDate: '2026-02-01', version: 2 },
    });
    expect(dialogRef.close).toHaveBeenCalledWith(expect.objectContaining({ status: 'SENT' }));
  });

  it('warns when the date is after the deadline', async () => {
    const { byTestId, setDate } = await render();

    // Example of requirement 016: deadline 31 December, sent on 2 January.
    await setDate('2027-01-02');

    expect(byTestId('send-late')?.textContent).toContain('can no longer be claimed');
  });

  it('records the post after the email failed (requirement 209)', async () => {
    const sent = { ...statement, status: 'SENT', sentDate: '2026-02-01', undelivered: true };
    const { api, element, byTestId, setDate, fixture } = await render({
      statement: sent,
      deadline: '2026-12-31',
      posting: true,
    });
    expect(element.textContent).toContain('The sending date, the charge');

    await setDate('2026-01-31');
    byTestId('send-save')!.click();
    await fixture.whenStable();
    expect(api.invoke).not.toHaveBeenCalled();

    await setDate('2026-02-03');
    byTestId('send-save')!.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(postStatement, {
      id: 21,
      body: { postedDate: '2026-02-03', version: 2 },
    });
  });
});

describe('StatementDeadlinesPage', () => {
  it('lists the due periods with state and progress', async () => {
    const api = {
      invoke: vi.fn((fn: unknown) =>
        fn === listStatementDeadlines
          ? Promise.resolve([
              {
                propertyId: 7,
                propertyName: 'Lindenhof',
                periodFrom: '2025-01-01',
                periodTo: '2025-12-31',
                deadline: '2026-12-31',
                runId: 3,
                runStatus: 'FINAL',
                statements: 3,
                sent: 1,
                undelivered: 1,
                state: 'DUE_SOON',
              },
              {
                propertyId: 8,
                propertyName: 'Birkenweg',
                periodFrom: '2024-01-01',
                periodTo: '2024-12-31',
                deadline: '2025-12-31',
                statements: 0,
                sent: 0,
                undelivered: 0,
                state: 'MISSED',
              },
            ])
          : Promise.resolve([]),
      ),
    };
    await TestBed.configureTestingModule({
      imports: [StatementDeadlinesPage, translocoTesting()],
      providers: [provideRouter([]), { provide: Api, useValue: api }],
    }).compileComponents();
    const fixture = TestBed.createComponent(StatementDeadlinesPage);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);

    expect(byTestId('deadline-7')?.textContent).toContain('1 of 3 sent');
    expect(byTestId('deadline-undelivered-7')?.textContent).toContain('Not delivered: 1');
    expect(byTestId('deadline-undelivered-8')).toBeNull();
    expect(byTestId('deadline-state-7')?.textContent).toContain('Due soon');
    expect(byTestId('deadline-8')?.textContent).toContain('No run yet');
    expect(byTestId('deadline-state-8')?.textContent).toContain('Deadline missed');
  });
});
