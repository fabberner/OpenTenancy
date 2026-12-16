/** A share as numerator and denominator, e.g. 1/2. */
export interface Share {
  readonly numerator: number;
  readonly denominator: number;
}

function gcd(a: number, b: number): number {
  return b === 0 ? Math.abs(a) : gcd(b, a % b);
}

/** The reduced share; 0/1 for zero. */
export function reduce(share: Share): Share {
  if (share.numerator === 0) {
    return { numerator: 0, denominator: 1 };
  }
  const divisor = gcd(share.numerator, share.denominator);
  return { numerator: share.numerator / divisor, denominator: share.denominator / divisor };
}

export function multiply(a: Share, b: Share): Share {
  return reduce({
    numerator: a.numerator * b.numerator,
    denominator: a.denominator * b.denominator,
  });
}

export function sum(shares: readonly Share[]): Share {
  return shares.reduce(
    (total, s) =>
      reduce({
        numerator: total.numerator * s.denominator + s.numerator * total.denominator,
        denominator: total.denominator * s.denominator,
      }),
    { numerator: 0, denominator: 1 } as Share,
  );
}

export function equal(a: Share, b: Share): boolean {
  return a.numerator * b.denominator === b.numerator * a.denominator;
}

/** At most the given share and more than nothing. */
export function within(share: Share, limit: Share): boolean {
  return (
    share.numerator > 0 &&
    share.denominator > 0 &&
    share.numerator * limit.denominator <= limit.numerator * share.denominator
  );
}

export function format(share: Share): string {
  return `${share.numerator}/${share.denominator}`;
}

/**
 * The buyers' shares of an item: each buyer gets its part of what is sold, e.g. buyers 1/2 and 1/2 of a co-owner's
 * share 1/2 own 1/4 each (requirement 063).
 */
export function buyerShares(sold: Share, parts: readonly Share[]): Share[] {
  return parts.map((part) => multiply(sold, part));
}
