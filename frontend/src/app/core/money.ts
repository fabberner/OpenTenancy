import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';

import { formatMoney } from './format';

/** Money coming in (`in`), going out (`out`), the sign of the amount (`signed`), or no direction (`null`). */
export type MoneyDirection = 'in' | 'out' | 'signed' | null;

/** The direction of an amount, as shown by {@link Money}: income, expense or neutral. */
export function moneyKind(
  amount: number | null | undefined,
  direction: MoneyDirection,
): 'income' | 'expense' | 'neutral' {
  if (amount === null || amount === undefined || amount === 0 || direction === null) {
    return 'neutral';
  }
  if (direction === 'signed') {
    return amount > 0 ? 'income' : 'expense';
  }
  return direction === 'in' ? 'income' : 'expense';
}

/**
 * An amount with its direction (requirement 122, decision 360): income "+ 1.200,00 €" and expenses "− 350,00 €" differ
 * by sign, colour, icon and accessible name, never by colour alone (WCAG 1.4.1). Neutral amounts look as before.
 * The amount is positive for `in` and `out`; with `signed` its sign decides.
 */
@Component({
  selector: 'ot-money',
  imports: [MatIconModule, TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '[class]': "'ot-money ' + kind()" },
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      @if (kind() !== 'neutral') {
        <mat-icon class="icon" aria-hidden="true">{{
          kind() === 'income' ? 'call_received' : 'call_made'
        }}</mat-icon>
        <span class="ot-visually-hidden">{{ t('money.' + kind()) }}</span>
      }
      <span class="amount">{{ text(lang) }}</span>
    </ng-container>
  `,
  styles: `
    :host {
      display: inline-flex;
      align-items: center;
      justify-content: flex-end;
      gap: var(--ot-space-1);
      white-space: nowrap;
      font-variant-numeric: tabular-nums;
    }
    :host(.income) {
      color: var(--ot-income);
    }
    :host(.expense) {
      color: var(--ot-expense);
    }
    .icon {
      font-size: 1rem;
      width: 1rem;
      height: 1rem;
    }
  `,
})
export class Money {
  readonly amount = input.required<number | null | undefined>();
  readonly direction = input<MoneyDirection>(null);

  protected readonly kind = computed(() => moneyKind(this.amount(), this.direction()));

  protected text(language: string): string {
    const amount = this.amount();
    if (amount === null || amount === undefined) {
      return '';
    }
    const kind = this.kind();
    if (kind === 'neutral') {
      return formatMoney(amount, language);
    }
    return `${kind === 'income' ? '+' : '−'} ${formatMoney(Math.abs(amount), language)}`;
  }
}
