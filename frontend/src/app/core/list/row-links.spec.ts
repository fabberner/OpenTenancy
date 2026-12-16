import { Type } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MatDialog } from '@angular/material/dialog';
import { Router, provideRouter } from '@angular/router';

import { Api, listBulkRuns, listOwnerStatements, listStatementRuns } from '../../api';
import { CurrentUserService } from '../auth/current-user.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { BulkRunsPage } from '../../pages/bulk/bulk-runs-page';
import { OwnerStatementsPage } from '../../pages/owner-statements/owner-statements-page';
import { StatementRunsPage } from '../../pages/statements/statement-runs-page';

/**
 * Lists without a spec of their own open their records through the link of the row (requirement 134, otRowLink):
 * a click anywhere in the row follows the link.
 */
describe('row links of lists (requirement 134)', () => {
  const BULK_RUN = {
    id: 4,
    kind: 'STATEMENT_RUNS',
    status: 'DONE',
    startedAt: '2026-12-01T08:00:00Z',
    startedByName: 'Anna Admin',
    counts: { total: 1, succeeded: 1, failed: 0, skipped: 0 },
  };
  const OWNER_STATEMENT = {
    id: 5,
    propertyId: 1,
    propertyName: 'Lindenhof',
    periodFrom: '2025-01-01',
    periodTo: '2025-12-31',
    status: 'DRAFT',
    warnings: [],
  };
  const RUN = {
    id: 6,
    propertyId: 1,
    propertyName: 'Lindenhof',
    periodFrom: '2025-01-01',
    periodTo: '2025-12-31',
    status: 'FINAL',
    currentStep: 6,
    statementCount: 3,
    deadline: '2026-12-31',
  };

  async function render(page: Type<unknown>, testId: string) {
    const page1 = (item: unknown) => ({ items: [item], page: 0, size: 20, totalItems: 1 });
    const api = {
      invoke: vi.fn((fn: unknown) =>
        Promise.resolve(
          fn === listBulkRuns
            ? page1(BULK_RUN)
            : fn === listOwnerStatements
              ? [OWNER_STATEMENT]
              : fn === listStatementRuns
                ? page1(RUN)
                : { items: [], page: 0, size: 100, totalItems: 0 },
        ),
      ),
    };
    TestBed.configureTestingModule({
      imports: [page, translocoTesting()],
      providers: [
        provideRouter([]),
        { provide: Api, useValue: api },
        { provide: MatDialog, useValue: { open: vi.fn() } },
        // Every permission flag of the pages is false: only the list is shown.
        { provide: CurrentUserService, useValue: new Proxy({}, { get: () => () => false }) },
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ],
    });
    const fixture = TestBed.createComponent(page);
    await fixture.whenStable();
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(fixture.nativeElement.querySelector(`[data-testid="${testId}"]`)).not.toBeNull();
    });
    return fixture.nativeElement.querySelector(`[data-testid="${testId}"]`) as HTMLElement;
  }

  async function expectRowLink(page: Type<unknown>, testId: string, href: string) {
    const row = await render(page, testId);
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);

    expect(row.classList).toContain('ot-row-link');
    expect(row.querySelector('a')?.getAttribute('href')).toBe(href);
    row.querySelector<HTMLElement>('td:last-child')!.click();
    expect(String(navigate.mock.calls[0][0])).toBe(href);
  }

  it('opens a bulk run', async () => {
    await expectRowLink(BulkRunsPage, 'bulk-run-4', '/bulk-runs/4');
  });

  it('opens an owner statement', async () => {
    await expectRowLink(OwnerStatementsPage, 'owner-statement-5', '/accounting/owner-statements/5');
  });

  it('opens a statement run', async () => {
    await expectRowLink(StatementRunsPage, 'run-6', '/accounting/statements/6');
  });
});
