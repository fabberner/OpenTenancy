import { readFileSync, readdirSync } from 'node:fs';
import { join } from 'node:path';

import { ChangeDetectionStrategy, Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';

import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MatTooltip } from '@angular/material/tooltip';
import { By } from '@angular/platform-browser';

import { Status } from './status';
import { StatusTone, TONED_VALUES, toneOf } from './status-tones';

@Component({
  imports: [Status],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `<ot-status [value]="value()" [tone]="tone()" icon="schedule">Text</ot-status>`,
})
class Host {
  readonly value = signal<string | undefined>('ACTIVE');
  readonly tone = signal<StatusTone | undefined>(undefined);
}

@Component({
  imports: [Status],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `<button type="button" (click)="opened = true">
    <ot-status value="WAITING" [hint]="hint()">Waiting</ot-status>
  </button>`,
})
class HintHost {
  readonly hint = signal<string | undefined>('Waiting for someone else.');
  opened = false;
}

describe('Status hint (requirement 221)', () => {
  function render() {
    TestBed.configureTestingModule({
      providers: [{ provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } }],
    });
    const fixture = TestBed.createComponent(HintHost);
    fixture.detectChanges();
    const debug = fixture.debugElement.query(By.directive(Status));
    return {
      fixture,
      status: debug.nativeElement as HTMLElement,
      tooltip: debug.injector.get(MatTooltip),
    };
  }

  it('explains the status as tooltip and to screen readers, without a tab stop', () => {
    const { fixture, status, tooltip } = render();
    expect(tooltip.message).toBe('Waiting for someone else.');
    expect(status.getAttribute('aria-description')).toBe('Waiting for someone else.');
    expect(status.hasAttribute('tabindex')).toBe(false);

    fixture.componentInstance.hint.set(undefined);
    fixture.detectChanges();
    expect(tooltip.message).toBe('');
    expect(status.hasAttribute('aria-description')).toBe(false);
  });

  it('shows the explanation on a tap instead of opening the row', () => {
    const { fixture, status, tooltip } = render();
    const toggle = vi.spyOn(tooltip, 'toggle').mockImplementation(() => undefined);

    status.dispatchEvent(new PointerEvent('pointerdown', { pointerType: 'touch', bubbles: true }));
    status.click();
    expect(toggle).toHaveBeenCalled();
    expect(fixture.componentInstance.opened).toBe(false);

    status.dispatchEvent(new PointerEvent('pointerdown', { pointerType: 'mouse', bubbles: true }));
    status.click();
    expect(fixture.componentInstance.opened).toBe(true);
  });
});

describe('Status', () => {
  function render(value?: string, tone?: StatusTone) {
    const fixture = TestBed.createComponent(Host);
    fixture.componentInstance.value.set(value);
    fixture.componentInstance.tone.set(tone);
    fixture.detectChanges();
    return fixture.nativeElement.querySelector('ot-status') as HTMLElement;
  }

  it('takes the tone from the status value', () => {
    expect(render('ACTIVE').className).toContain('tone-success');
    expect(render('FAILED').className).toContain('tone-error');
    expect(render('DRAFT').className).toContain('tone-neutral');
  });

  it('prefers a given tone', () => {
    expect(render('ACTIVE', 'warning').className).toContain('tone-warning');
  });

  it('shows the text with the icon', () => {
    const status = render('NEW');
    expect(status.textContent).toContain('Text');
    expect(status.querySelector('mat-icon')?.textContent).toBe('schedule');
  });

  it('lets an area mean something else by a value', () => {
    expect(toneOf('SENT')).toBe('success');
    expect(toneOf('SENT', 'contractorOrder')).toBe('info');
    expect(toneOf(undefined)).toBe('neutral');
  });

  it('has a tone for every status value of the API', () => {
    const models = 'src/app/api/models';
    const values = new Set(
      readdirSync(models)
        .flatMap((file) =>
          Array.from(
            readFileSync(join(models, file), 'utf8').matchAll(
              /\bstatus\??: ((?:'[A-Z_]+'(?: \| )?)+)/g,
            ),
            (match) => match[1],
          ),
        )
        .flatMap((union) => Array.from(union.matchAll(/'([A-Z_]+)'/g), (match) => match[1])),
    );
    expect([...values].filter((value) => !TONED_VALUES.has(value)).sort()).toEqual([]);
  });
});
