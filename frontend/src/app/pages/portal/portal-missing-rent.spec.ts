import { missingLines } from './portal-missing-rent';

describe('missing rent in the tenant portal (requirement 066)', () => {
  it('adds the rent components of a month and keeps other charges apart', () => {
    expect(
      missingLines([
        {
          chargeType: 'RENT',
          rentComponentType: 'BASE_RENT',
          periodFrom: '2026-11-01',
          dueDate: '2026-11-03',
          amount: 700,
        },
        {
          chargeType: 'RENT',
          rentComponentType: 'UTILITY_PREPAYMENT',
          periodFrom: '2026-11-01',
          dueDate: '2026-11-03',
          amount: 170,
        },
        { chargeType: 'OTHER', periodFrom: '2026-11-10', dueDate: '2026-11-10', amount: 35 },
        {
          chargeType: 'RENT',
          rentComponentType: 'BASE_RENT',
          periodFrom: '2026-12-01',
          dueDate: '2026-12-03',
          amount: 700,
        },
      ]),
    ).toEqual([
      { kind: 'RENT', month: '2026-11', dueDate: '2026-11-03', amount: 870 },
      { kind: 'OTHER', month: '2026-11', dueDate: '2026-11-10', amount: 35 },
      { kind: 'RENT', month: '2026-12', dueDate: '2026-12-03', amount: 700 },
    ]);
  });
});
