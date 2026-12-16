import { StatementWarningResponse } from '../../api';
import { plausibilityParams, warningGroups } from './plausibility';

const warning = (overrides: Partial<StatementWarningResponse>): StatementWarningResponse => ({
  code: 'PLAUSIBILITY_COST_CHANGE',
  params: {},
  billIds: [],
  ...overrides,
});

describe('plausibility warnings (requirement 076)', () => {
  it('separates completeness and plausibility warnings', () => {
    const groups = warningGroups([
      warning({ code: 'MISSING_AREA' }),
      warning({ group: 'PLAUSIBILITY' }),
    ]);
    expect(groups.completeness.map((w) => w.code)).toEqual(['MISSING_AREA']);
    expect(groups.plausibility).toHaveLength(1);
  });

  it('formats amounts as money and the change with its sign', () => {
    const params = plausibilityParams(
      warning({
        costTypeName: 'Wasserversorgung',
        params: { amount: '2410.00', previous: '1825.00', percent: '32.1' },
      }),
      'de',
      (t) => t,
    );
    expect(params['costType']).toBe('Wasserversorgung');
    expect(params['amount']).toMatch(/^2\.410,00\s€$/);
    expect(params['previous']).toMatch(/^1\.825,00\s€$/);
    expect(params['percent']).toBe('+ 32,1 %');
  });

  it('shows the coverage without sign and names the meter type', () => {
    expect(
      plausibilityParams(
        warning({ code: 'PLAUSIBILITY_PREPAYMENT_COVERAGE', params: { percent: '69.9' } }),
        'en',
        (t) => t,
      )['percent'],
    ).toBe('69.9 %');
    expect(
      plausibilityParams(
        warning({
          code: 'PLAUSIBILITY_CONSUMPTION',
          params: { meterType: 'COLD_WATER', factor: '2.5' },
        }),
        'en',
        (t) => `type ${t}`,
      ),
    ).toMatchObject({ meterType: 'type COLD_WATER' });
  });
});
