import { StatementWarningResponse } from '../../api';
import { formatDecimal, formatMoney } from '../../core/format';

/** The warnings of the completeness checks (requirement 015) and the plausibility checks (requirement 076). */
export function warningGroups(warnings: readonly StatementWarningResponse[]): {
  completeness: StatementWarningResponse[];
  plausibility: StatementWarningResponse[];
} {
  return {
    completeness: warnings.filter((w) => w.group !== 'PLAUSIBILITY'),
    plausibility: warnings.filter((w) => w.group === 'PLAUSIBILITY'),
  };
}

/** The parameters of a plausibility message: amounts as money, percentages with sign, factors as numbers. */
export function plausibilityParams(
  w: StatementWarningResponse,
  lang: string,
  meterType: (type: string) => string,
): Record<string, string> {
  const p = w.params ?? {};
  const number = (key: string, digits: number) =>
    p[key] === undefined ? '' : formatDecimal(Number(p[key]), lang, digits);
  const percent = p['percent'] === undefined ? 0 : Number(p['percent']);
  return {
    unit: w.unitName ?? '',
    lease: w.leaseReference ?? '',
    costType: w.costTypeName ?? '',
    amount: p['amount'] === undefined ? '' : formatMoney(Number(p['amount']), lang),
    previous: p['previous'] === undefined ? '' : formatMoney(Number(p['previous']), lang),
    prepayments: p['prepayments'] === undefined ? '' : formatMoney(Number(p['prepayments']), lang),
    percent: `${percent > 0 && w.code !== 'PLAUSIBILITY_PREPAYMENT_COVERAGE' ? '+ ' : ''}${formatDecimal(percent, lang, 1)} %`,
    factor: number('factor', 2),
    perSqm: number('perSqm', 3),
    average: number('average', 3),
    days: number('days', 0),
    meterType: p['meterType'] ? meterType(p['meterType']) : '',
  };
}
