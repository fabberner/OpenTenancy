import { DevelopmentPeriod, DevelopmentUnitYear } from '../../api';
import { developmentSeries, unitSeries } from './portal-development-page';

describe('owner portal development (requirement 073)', () => {
  const periods: DevelopmentPeriod[] = [
    {
      period: '2025',
      income: 0,
      expenses: {},
      managementFee: 0,
      result: 0,
      beforeOwnership: true,
    },
    {
      period: '2026',
      income: 850,
      expenses: { MAINTENANCE: 120 },
      managementFee: 35.7,
      result: 694.3,
      beforeOwnership: false,
    },
  ];

  it('shows income up, expenses and fee down and the result as a line', () => {
    const series = developmentSeries(periods, (key) => key);

    // Fixed palette order (requirement 088): income, fee, the expense groups, the result in the text colour.
    expect(series.map((s) => s.label)).toEqual([
      'income',
      'managementFee',
      'MAINTENANCE',
      'result',
    ]);
    expect(series.map((s) => s.color)).toEqual([1, 2, 3, 'ink']);
    expect(series[0].data).toEqual([0, 850]);
    expect(series[1].data).toEqual([-0, -35.7]);
    expect(series[2].data).toEqual([-0, -120]);
    expect(series[3].data).toEqual([0, 694.3]);
    expect(series[3].type).toBe('line');
  });

  it('has one series per unit, named by property and unit', () => {
    const rows: DevelopmentUnitYear[] = [
      {
        unitId: 1,
        unitName: 'W1',
        propertyName: 'Ahornweg 5',
        year: 2025,
        vacantDays: 0,
        lostBaseRent: 0,
      },
      {
        unitId: 1,
        unitName: 'W1',
        propertyName: 'Ahornweg 5',
        year: 2026,
        vacantDays: 31,
        lostBaseRent: 790,
      },
    ];

    const series = unitSeries(rows, [2025, 2026], (r) => r?.vacantDays);

    expect(series).toHaveLength(1);
    expect(series[0].label).toBe('Ahornweg 5 · W1');
    expect(series[0].data).toEqual([0, 31]);
  });
});
