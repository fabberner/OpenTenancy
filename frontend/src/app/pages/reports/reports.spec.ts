import { Type } from '@angular/core';
import { TestBed } from '@angular/core/testing';

import {
  Api,
  getFinanceReport,
  getReceivedReport,
  getTurnoverReport,
  getVacancyReport,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';

import { translocoTesting } from '../../../testing/transloco-testing';
import { OtChart, formatChartValue, hasData } from '../../core/charts/chart';
import { costSeries, perUnitRows } from './costs-report';
import { FinancesReport, financePeriods } from './finances-report';
import { LettingReport } from './letting-report';
import {
  byYear,
  completeYears,
  alignedValues,
  filterFromQuery,
  foldSeries,
  periodYears,
  shiftedPeriod,
  monthLabel,
  quickPeriod,
  reportParams,
  yearChange,
} from './reports';
import { RentsReport, rentRollGroups } from './rents-report';

describe('reports (requirement 068)', () => {
  it('reads the filter from the URL and leaves out empty values', () => {
    const filter = filterFromQuery({ propertyId: '7', ownerId: 'x', from: '2026-01', to: '2026-13x' });

    expect(filter).toEqual({ propertyId: 7, ownerId: null, from: '2026-01', to: null, compare: null });
    expect(reportParams(filter)).toEqual({ propertyId: 7, from: '2026-01' });
  });

  it('reads the comparison from the URL and does not send it to the backend (decision 609)', () => {
    expect(filterFromQuery({ compare: '2' }).compare).toBe(2);
    expect(filterFromQuery({ compare: '4' }).compare).toBeNull();
    expect(filterFromQuery({ compare: 'x' }).compare).toBeNull();
    expect(reportParams(filterFromQuery({ compare: '1', propertyId: '3' }))).toEqual({ propertyId: 3 });
  });

  it('shifts the months of the first answer, so the default period works too', () => {
    // The default period of the letting report: the last twelve months, e.g. Dec. 2025 to Nov. 2026.
    const months = Array.from({ length: 12 }, (_, i) =>
      i === 0 ? '2025-12' : `2026-${String(i).padStart(2, '0')}`,
    );

    expect(shiftedPeriod(months, 1)).toEqual({ from: '2024-12', to: '2025-11' });
    expect(shiftedPeriod(months, 3)).toEqual({ from: '2022-12', to: '2023-11' });
    expect(shiftedPeriod([], 1)).toBeNull();
    expect(periodYears({ from: '2025-01', to: '2025-12' })).toBe('2025');
    expect(periodYears({ from: '2024-12', to: '2025-11' })).toBe('2024–2025');
  });

  it('puts the earlier values into the months of the current period', () => {
    const earlier = [
      { month: '2025-01', rate: 4.2 },
      { month: '2025-03', rate: 8 },
    ];

    expect(alignedValues(['2026-01', '2026-02', '2026-03'], earlier, 1, (m) => m.rate)).toEqual([
      4.2,
      null,
      8,
    ]);
  });

  it('labels months and fills missing years with 0', () => {
    expect(monthLabel('2026-11', 'en')).toMatch(/^Nov .?26$/);
    expect(byYear({ '2025': 100 }, [2024, 2025])).toEqual([0, 100]);
  });

  it('sums the rent roll per property', () => {
    const groups = rentRollGroups([
      { propertyName: 'Lindenhof', baseRent: 700, utilityPrepayment: 150, heatingPrepayment: 90, otherRent: 0, total: 940 },
      { propertyName: 'Lindenhof', baseRent: 520.5, utilityPrepayment: 120, heatingPrepayment: 0, otherRent: 30, total: 670.5 },
      { propertyName: 'Gartenstraße', baseRent: 0, total: 0, vacant: true },
    ]);

    expect(groups.map((g) => g.propertyName)).toEqual(['Lindenhof', 'Gartenstraße']);
    expect(groups[0]).toMatchObject({ baseRent: 1220.5, prepayments: 360, other: 30, total: 1610.5 });
  });

  it('shows the largest cost types and sums the rest', () => {
    const types = Array.from({ length: 9 }, (_, i) => ({
      costTypeId: i,
      name: `K${i}`,
      years: { '2026': (i + 1) * 100 },
    }));

    const series = costSeries(types, [2026], 'Other');

    expect(series).toHaveLength(8);
    expect(series[0]).toMatchObject({ label: 'K8', data: [900] });
    // K0 + K1 = 100 + 200.
    expect(series[7]).toMatchObject({ label: 'Other', data: [300], color: 'neutral' });
    // Colours in fixed order, never repeated (requirement 088).
    expect(series.map((s) => s.color)).toEqual([1, 2, 3, 4, 5, 6, 7, 'neutral']);
  });

  it('folds expenses below the axis by their size (requirement 088)', () => {
    const series = foldSeries(
      [
        { label: 'small', data: [-10] },
        { label: 'large', data: [-500] },
        { label: 'middle', data: [-100] },
      ],
      'Other',
      'out',
      2,
    );
    expect(series.map((s) => s.label)).toEqual(['large', 'middle', 'Other']);
    expect(series[2]).toMatchObject({ data: [-10], color: 'neutral' });
  });

  it('describes the change against the year before for key figures', () => {
    const translate = (key: string, params: Record<string, unknown>) => `${params['change']} ${params['year']}`;
    expect(yearChange(110, 100, 2025, 'de', translate)).toEqual({ detail: '+10 % 2025', trend: 'up' });
    expect(yearChange(75, 100, 2025, 'en', translate)).toEqual({ detail: '−25 % 2025', trend: 'down' });
    expect(yearChange(100, 0, 2025, 'de', translate)).toEqual({ detail: '', trend: null });
  });

  it('uses the last complete year for key figures', () => {
    const today = new Date(2026, 10, 29);
    expect(completeYears([2024, 2025, 2026], today)).toEqual([2024, 2025]);
    expect(completeYears([2026], today)).toEqual([2026]);
  });

  it('offers quick periods of whole months', () => {
    const today = new Date(2026, 10, 29);
    expect(quickPeriod('thisYear', today)).toEqual({ from: '2026-01', to: '2026-11' });
    expect(quickPeriod('lastYear', today)).toEqual({ from: '2025-01', to: '2025-12' });
    expect(quickPeriod('last24Months', today)).toEqual({ from: '2024-12', to: '2026-11' });
  });

  it('puts the costs per unit into one row per unit', () => {
    const rows = perUnitRows([
      { unitId: 1, unitName: 'W1', propertyName: 'Lindenhof', year: 2024, perSqmMonth: 2.5 },
      { unitId: 1, unitName: 'W1', propertyName: 'Lindenhof', year: 2025, perSqmMonth: 2.6 },
    ]);

    expect(rows).toHaveLength(1);
    expect(rows[0].years.get(2025)?.perSqmMonth).toBe(2.6);
  });

  it('sums the finance months per year', () => {
    const periods = financePeriods(
      [
        { month: '2025-12', baseRent: 700, result: 600, expenses: { MAINTENANCE: 100 } },
        { month: '2026-01', baseRent: 700, result: 500, expenses: { MAINTENANCE: 150, MANAGEMENT: 50 } },
        { month: '2026-02', baseRent: 700, result: 700, expenses: {} },
      ],
      true,
      (m) => m,
    );

    expect(periods.map((p) => p.label)).toEqual(['2025', '2026']);
    expect(periods[1]).toMatchObject({ baseRent: 1400, result: 1200 });
    expect(periods[1].expenses).toEqual({ MAINTENANCE: 150, MANAGEMENT: 50 });
  });
});

describe('OtChart', () => {
  async function render(series: { label: string; data: number[]; color: number }[]) {
    await TestBed.configureTestingModule({ imports: [OtChart, translocoTesting()] }).compileComponents();
    const fixture = TestBed.createComponent(OtChart);
    fixture.componentRef.setInput('title', 'Vacancy');
    fixture.componentRef.setInput('labels', ['Oct 26', 'Nov 26']);
    fixture.componentRef.setInput('series', series);
    fixture.componentRef.setInput('format', 'percent');
    fixture.componentRef.setInput('empty', 'Nothing to show');
    fixture.componentRef.setInput('testId', 'chart');
    await fixture.whenStable();
    return { fixture, element: fixture.nativeElement as HTMLElement };
  }

  it('shows the same numbers as a table', async () => {
    const { fixture, element } = await render([{ label: 'Rate', data: [10, 12.5], color: 1 }]);

    (element.querySelector('[data-testid="chart-table-toggle"]') as HTMLElement).click();
    fixture.detectChanges();
    await fixture.whenStable();

    const table = element.querySelector('[data-testid="chart-table"]');
    expect(table?.textContent).toContain('Nov 26');
    expect(table?.textContent).toContain('12.5 %');
  });

  it('shows the empty text without data', async () => {
    const { element } = await render([{ label: 'Rate', data: [0, 0], color: 1 }]);

    expect(element.querySelector('[data-testid="chart-empty"]')?.textContent).toContain('Nothing to show');
    expect(hasData([{ label: 'x', data: [null, 3], color: 1 }])).toBe(true);
    expect(formatChartValue(1234.5, 'money', 'de').replace(/\s/g, ' ')).toBe('1.234,50 €');
  });
});

describe('report comparison (decision 609)', () => {
  /** A report per period: the months of the period (default 2026-01 to 2026-03), a value per month from the year. */
  function monthsOf(params: { from?: string; to?: string }): string[] {
    const from = params.from ?? '2026-01';
    const year = from.slice(0, 4);
    return ['01', '02', '03'].map((m) => `${year}-${m}`);
  }
  const valueOf = (month: string) => 2030 - Number(month.slice(0, 4));

  async function render<T>(component: Type<T>, compare: number | null) {
    const api = {
      invoke: vi.fn((fn: unknown, params: { from?: string; to?: string }) => {
        const months = monthsOf(params);
        switch (fn) {
          case getVacancyReport:
            return Promise.resolve({
              months: months.map((month) => ({ month, rate: valueOf(month), lostBaseRent: 100, vacantUnits: 1 })),
            });
          case getTurnoverReport:
            return Promise.resolve({ years: [] });
          case getReceivedReport:
            return Promise.resolve({
              months: months.map((month) => ({ month, inTime: valueOf(month) * 100, late: 50, missing: 0 })),
              leases: [],
            });
          case getFinanceReport:
            return Promise.resolve({
              months: months.map((month) => ({ month, income: 1000, expenseTotal: 200, result: valueOf(month) })),
              openBills: [],
            });
          default:
            return Promise.resolve([]);
        }
      }),
    };
    await TestBed.configureTestingModule({
      imports: [component, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        {
          provide: CurrentUserService,
          useValue: { canExportReports: () => false, canReadFinances: () => true },
        },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(component);
    fixture.componentRef.setInput('filter', {
      propertyId: null,
      ownerId: null,
      from: null,
      to: null,
      compare,
    });
    for (let i = 0; i < 5; i++) {
      await fixture.whenStable();
    }
    const element = fixture.nativeElement as HTMLElement;
    return { api, fixture, element };
  }

  async function tableOf(
    fixture: { detectChanges(): void; whenStable(): Promise<unknown> },
    element: HTMLElement,
    chart: string,
  ): Promise<HTMLTableElement> {
    element.querySelector<HTMLElement>(`[data-testid="${chart}-table-toggle"]`)!.click();
    fixture.detectChanges();
    await fixture.whenStable();
    return element.querySelector<HTMLTableElement>(`[data-testid="${chart}-table"]`)!;
  }
  const headers = (table: HTMLTableElement) =>
    [...table.querySelectorAll('thead th')].map((th) => th.textContent?.trim());

  it('requests the vacancy of the same months 1 and 2 years earlier and shows them as lines', async () => {
    const { api, fixture, element } = await render(LettingReport, 2);

    expect(api.invoke).toHaveBeenCalledWith(getVacancyReport, { from: '2025-01', to: '2025-03' });
    expect(api.invoke).toHaveBeenCalledWith(getVacancyReport, { from: '2024-01', to: '2024-03' });
    const table = await tableOf(fixture, element, 'chart-vacancy-rate');
    expect(headers(table).slice(2)).toEqual(['2025', '2024']);
    // January 2026: 4 %, January 2025: 5 %, January 2024: 6 %.
    expect(table.querySelector('tbody tr')?.textContent).toMatch(/4 %.*5 %.*6 %/);
    expect(element.querySelector('[data-testid="kpi-vacancy-comparison"]')?.textContent).toContain(
      '2025: 5 %',
    );
  });

  it('requests nothing more without comparison', async () => {
    const { api, element } = await render(LettingReport, null);

    expect(api.invoke).not.toHaveBeenCalledWith(getVacancyReport, expect.objectContaining({ from: '2025-01' }));
    expect(element.querySelector('[data-testid="kpi-vacancy-comparison"]')).toBeNull();
  });

  it('compares the received rent with a dashed line per earlier year', async () => {
    const { fixture, element } = await render(RentsReport, 1);

    const table = await tableOf(fixture, element, 'chart-received');
    expect(headers(table).at(-1)).toBe('2025');
    // January 2025: 500.00 in time + 50.00 late.
    expect(table.querySelector('tbody tr td:last-child')?.textContent).toContain('550.00');
  });

  it('compares the monthly result of the finances', async () => {
    const { fixture, element } = await render(FinancesReport, 3);

    const table = await tableOf(fixture, element, 'chart-finances');
    expect(headers(table).slice(-3)).toEqual(['2025', '2024', '2023']);
    expect(element.querySelector('[data-testid="finances-result-comparison"]')?.textContent).toContain(
      '2025',
    );
  });
});
