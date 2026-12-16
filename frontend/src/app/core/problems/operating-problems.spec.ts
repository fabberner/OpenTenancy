import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { Api } from '../../api/api';
import { listMailboxes } from '../../api/fn/mailboxes/list-mailboxes';
import type { OperatingProblemResponse } from '../../api/models/operating-problem-response';
import { translocoTesting } from '../../../testing/transloco-testing';
import { SessionService } from '../auth/session.service';
import { OperatingProblems, problemLink } from './operating-problems';

describe('OperatingProblems (requirement 208)', () => {
  async function render(answer: Promise<OperatingProblemResponse[]>) {
    await TestBed.configureTestingModule({
      imports: [OperatingProblems, translocoTesting()],
      providers: [
        provideRouter([]),
        {
          provide: Api,
          useValue: {
            invoke: (fn: unknown) =>
              fn === listMailboxes
                ? Promise.resolve([{ id: 4, address: 'info@hausverwaltung.example', shared: true }])
                : answer,
          },
        },
        { provide: SessionService, useValue: { kind: () => 'staff' } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(OperatingProblems);
    await fixture.whenStable();
    return (id: string) =>
      (fixture.nativeElement as HTMLElement).querySelector<HTMLElement>(`[data-testid="${id}"]`);
  }

  it('shows what does not work, since when, and links the failed record', async () => {
    const byTestId = await render(
      Promise.resolve([
        { problem: 'CHARGES', since: '2026-12-14T01:10:00Z', failed: 2, recordId: 17 },
        { problem: 'TASKS', since: '2026-12-13T02:00:00Z', failed: 0 },
      ]),
    );

    const charges = byTestId('problem-CHARGES');
    expect(charges?.textContent).toContain('Rents and prepayments are not charged completely.');
    expect(charges?.textContent).toContain('2 records are affected.');
    expect(charges?.textContent).toContain('02:10');
    expect(charges?.querySelector('a')?.getAttribute('href')).toBe('/leases/17');
    const tasks = byTestId('problem-TASKS');
    expect(tasks?.textContent).not.toContain('affected');
    expect(tasks?.querySelector('a')).toBeNull();
  });

  it('shows nothing while everything works or the list cannot be loaded', async () => {
    expect((await render(Promise.resolve([])))('operating-problems')).toBeNull();
    TestBed.resetTestingModule();
    const failed = Promise.reject(new Error('offline'));
    failed.catch(() => undefined);
    expect((await render(failed))('operating-problems')).toBeNull();
  });

  it('names the shared mailbox that sends the emails (requirement 218)', async () => {
    const byTestId = await render(
      Promise.resolve([
        { problem: 'EMAIL', since: '2026-12-14T01:10:00Z', failed: 0, recordId: 4 },
      ]),
    );

    await vi.waitFor(() =>
      expect(byTestId('problem-EMAIL')?.textContent).toContain(
        'The shared mailbox info@hausverwaltung.example takes no emails of the application.',
      ),
    );
    expect(byTestId('problem-EMAIL')?.querySelector('a')?.getAttribute('href')).toBe('/settings');
  });

  it('leads to the page where the problem can be solved', () => {
    expect(problemLink({ problem: 'DUNNING', recordId: undefined })).toBeNull();
    expect(problemLink({ problem: 'HOUSE_MONEY', recordId: 3 })).toBe('/communities/3');
    expect(problemLink({ problem: 'PROCESSES' })).toBe('/processes');
    expect(problemLink({ problem: 'EMAIL' })).toBe('/correspondence?tab=emails');
    expect(problemLink({ problem: 'OWNER_REPORTS', recordId: 5 })).toBe(
      '/accounting/owner-reports',
    );
  });
});
