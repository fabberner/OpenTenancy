import { readFileSync } from 'node:fs';

import { TestBed } from '@angular/core/testing';

import { translocoTesting } from '../../testing/transloco-testing';
import { Money, moneyKind } from './money';

describe('Money (requirement 122)', () => {
  async function render(amount: number | null, direction: 'in' | 'out' | 'signed' | null) {
    await TestBed.configureTestingModule({
      imports: [Money, translocoTesting()],
    }).compileComponents();
    const fixture = TestBed.createComponent(Money);
    fixture.componentRef.setInput('amount', amount);
    fixture.componentRef.setInput('direction', direction);
    fixture.detectChanges();
    await fixture.whenStable();
    return fixture.nativeElement as HTMLElement;
  }

  it('tells income, expense and neutral amounts apart', () => {
    expect(moneyKind(800, 'in')).toBe('income');
    expect(moneyKind(800, 'out')).toBe('expense');
    expect(moneyKind(-5, 'signed')).toBe('expense');
    expect(moneyKind(5, 'signed')).toBe('income');
    expect(moneyKind(0, 'in')).toBe('neutral');
    expect(moneyKind(800, null)).toBe('neutral');
    expect(moneyKind(null, 'in')).toBe('neutral');
  });

  it('shows income with plus sign, icon and accessible name', async () => {
    const element = await render(800, 'in');
    expect(element.classList).toContain('income');
    expect(element.querySelector('.amount')!.textContent).toBe('+ €800.00');
    expect(element.querySelector('mat-icon')!.textContent).toContain('call_received');
    expect(element.querySelector('.ot-visually-hidden')!.textContent).toBe('Income');
  });

  it('shows an expense with minus sign whatever the stored sign', async () => {
    const out = await render(350, 'out');
    expect(out.classList).toContain('expense');
    expect(out.querySelector('.amount')!.textContent).toBe('− €350.00');
    TestBed.resetTestingModule();
    const signed = await render(-5, 'signed');
    expect(signed.querySelector('.amount')!.textContent).toBe('− €5.00');
    expect(signed.querySelector('.ot-visually-hidden')!.textContent).toBe('Expense');
  });

  it('keeps neutral amounts as before', async () => {
    const element = await render(1290, null);
    expect(element.classList).toContain('neutral');
    expect(element.querySelector('.amount')!.textContent).toBe('€1,290.00');
    expect(element.querySelector('mat-icon')).toBeNull();
  });

  it('shows a settled balance without a minus sign', async () => {
    const element = await render(-0, 'signed');
    expect(element.classList).toContain('neutral');
    expect(element.querySelector('.amount')!.textContent).toBe('€0.00');
  });

  it('is used by every table of money with a direction', () => {
    for (const file of [
      'pages/accounting/lease-account-section.html',
      'pages/accounting/payments-page.html',
      'pages/bills/bills-page.html',
      'pages/owner-statements/owner-statement-page.html',
      'pages/owner-statements/owner-accounting-section.ts',
      'pages/finance/tax-overview-page.ts',
      'pages/portal/portal-account-page.ts',
      'pages/portal/portal-unit-account-page.ts',
      'pages/condominium/unit-account-page.ts',
    ]) {
      expect(readFileSync(`src/app/${file}`, 'utf8'), file).toContain('<ot-money');
    }
  });
});
