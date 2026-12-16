import { ChangeDetectionStrategy, Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MatIconModule } from '@angular/material/icon';
import { MatTooltip } from '@angular/material/tooltip';
import { By } from '@angular/platform-browser';

import { Truncated } from './truncated';

@Component({
  imports: [MatIconModule, Truncated],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <span otTruncated data-testid="one-line"
      ><mat-icon aria-hidden="true">attach_file</mat-icon> Vereinigtes Königreich</span
    >
    <div otTruncated data-testid="clamped">Erste Zeile und noch viel mehr Text</div>
  `,
})
class Host {}

/** Sizes as the browser would measure them; jsdom does no layout. */
function size(element: HTMLElement, scroll: [number, number], client: [number, number]): void {
  Object.defineProperty(element, 'scrollWidth', { configurable: true, value: scroll[0] });
  Object.defineProperty(element, 'scrollHeight', { configurable: true, value: scroll[1] });
  Object.defineProperty(element, 'clientWidth', { configurable: true, value: client[0] });
  Object.defineProperty(element, 'clientHeight', { configurable: true, value: client[1] });
}

describe('Truncated (requirement 221)', () => {
  function render() {
    TestBed.configureTestingModule({
      providers: [{ provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } }],
    });
    const fixture = TestBed.createComponent(Host);
    fixture.detectChanges();
    const tooltip = (testId: string) =>
      fixture.debugElement.query(By.css(`[data-testid="${testId}"]`)).injector.get(MatTooltip);
    const element = (testId: string) =>
      (fixture.nativeElement as HTMLElement).querySelector<HTMLElement>(
        `[data-testid="${testId}"]`,
      )!;
    return { tooltip, element };
  }

  it('shows the full text as tooltip only while it is cut', () => {
    const { tooltip, element } = render();
    const line = element('one-line');

    size(line, [120, 20], [120, 20]);
    line.dispatchEvent(new MouseEvent('mouseenter'));
    expect(tooltip('one-line').message).toBe('');

    size(line, [180, 20], [120, 20]);
    line.dispatchEvent(new MouseEvent('mouseenter'));
    // Without the ligature name of the icon.
    expect(tooltip('one-line').message).toBe('Vereinigtes Königreich');
  });

  it('notices a text clamped to lines', () => {
    const { tooltip, element } = render();
    const clamped = element('clamped');

    size(clamped, [200, 60], [200, 40]);
    clamped.dispatchEvent(new MouseEvent('mouseenter'));

    expect(tooltip('clamped').message).toBe('Erste Zeile und noch viel mehr Text');
  });
});
