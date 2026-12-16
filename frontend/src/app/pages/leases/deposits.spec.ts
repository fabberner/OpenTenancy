import { openItemKey, settlementPreview } from './deposits';

describe('deposits (requirement 072)', () => {
  it('previews the settlement like the backend', () => {
    // 2,040.00 + 3.12 interest; open rent 450.00, damage 280.00, retention 300.00 → payout 1,013.12.
    const preview = settlementPreview(2043.12, [450, 280], 300);

    expect(preview.offsets).toEqual([450, 280]);
    expect(preview.offset).toBe(730);
    expect(preview.retention).toBe(300);
    expect(preview.payout).toBe(1013.12);
    expect(preview.remainingClaim).toBe(0);
  });

  it('keeps deductions above the balance open', () => {
    const preview = settlementPreview(500, [450, 280], 300);

    expect(preview.offsets).toEqual([450, 50]);
    expect(preview.retention).toBe(0);
    expect(preview.payout).toBe(0);
    expect(preview.remainingClaim).toBe(230);
  });

  it('labels open items by rent component or charge type', () => {
    expect(
      openItemKey({
        chargeId: 1,
        type: 'RENT',
        rentComponentType: 'BASE_RENT',
        dueDate: '2026-10-05',
        open: 450,
      }),
    ).toBe('leases.components.BASE_RENT');
    expect(openItemKey({ chargeId: 2, type: 'OTHER', dueDate: '2026-10-05', open: 280 })).toBe(
      'charges.types.OTHER',
    );
  });
});
