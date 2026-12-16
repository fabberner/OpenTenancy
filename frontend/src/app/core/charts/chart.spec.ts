import { TestBed } from '@angular/core/testing';

import { translocoTesting } from '../../../testing/transloco-testing';
import { ChartSeries, OtChart, formatChartValue, hasData } from './chart';

/** The chart component (requirement 068) with the states of requirement 088. */
describe('OtChart', () => {
  const series: ChartSeries[] = [
    { label: 'Paid', data: [100, 200.5], color: 'good' },
    { label: 'Missing', data: [0, 50], color: 'critical' },
  ];

  async function render(inputs: Record<string, unknown>) {
    await TestBed.configureTestingModule({
      imports: [OtChart, translocoTesting()],
    }).compileComponents();
    const fixture = TestBed.createComponent(OtChart);
    fixture.componentRef.setInput('title', 'Received');
    fixture.componentRef.setInput('labels', ['Jan', 'Feb']);
    fixture.componentRef.setInput('testId', 'chart-test');
    for (const [name, value] of Object.entries(inputs)) {
      fixture.componentRef.setInput(name, value);
    }
    await fixture.whenStable();
    return { fixture, element: fixture.nativeElement as HTMLElement };
  }

  it('shows a placeholder of its size while the data load', async () => {
    const { element } = await render({ series, loading: true, height: 200 });

    const skeleton = element.querySelector<HTMLElement>('.skeleton');
    expect(skeleton).not.toBeNull();
    expect(skeleton!.style.height).toBe('200px');
    expect(element.querySelector('canvas')).toBeNull();
    // No actions for a chart that is not there yet.
    expect(element.querySelector('[data-testid="chart-test-table-toggle"]')).toBeNull();
  });

  it('shows the empty text when there is nothing to draw', async () => {
    const { element } = await render({
      series: [{ label: 'x', data: [0, null], color: 1 }],
      empty: 'No data',
    });

    expect(element.querySelector('[data-testid="chart-test-empty"]')?.textContent).toContain(
      'No data',
    );
  });

  it('switches to a table with the formatted values', async () => {
    const { fixture, element } = await render({ series });

    (element.querySelector('[data-testid="chart-test-table-toggle"]') as HTMLElement).click();
    await fixture.whenStable();

    const table = element.querySelector('[data-testid="chart-test-table"]')!;
    expect(table.textContent).toContain('Paid');
    expect(table.textContent).toContain('Missing');
    expect(table.textContent).toContain('€200.50');
  });

  it('formats values as money, percent or count and knows whether there is data', () => {
    expect(formatChartValue(1234.5, 'money', 'de')).toContain('1.234,50');
    expect(formatChartValue(61.234, 'percent', 'de')).toBe('61,2 %');
    expect(formatChartValue(3, 'number', 'en')).toBe('3');
    expect(formatChartValue(null, 'number', 'en')).toBe('–');
    expect(hasData(series)).toBe(true);
    expect(hasData([{ label: 'x', data: [0, null], color: 1 }])).toBe(false);
  });
});
