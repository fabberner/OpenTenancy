import { ChangeDetectionStrategy, Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';

import { Notice, NoticeTone } from './notice';

@Component({
  imports: [Notice],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `<ot-notice [tone]="tone()" [icon]="icon()">Energy data are missing.</ot-notice>`,
})
class Host {
  readonly tone = signal<NoticeTone>('warning');
  readonly icon = signal<string | undefined>(undefined);
}

describe('Notice', () => {
  function render(tone: NoticeTone, icon?: string) {
    const fixture = TestBed.createComponent(Host);
    fixture.componentInstance.tone.set(tone);
    fixture.componentInstance.icon.set(icon);
    fixture.detectChanges();
    return fixture.nativeElement.querySelector('ot-notice') as HTMLElement;
  }

  it('shows the text with the icon of its tone', () => {
    const notice = render('warning');
    expect(notice.className).toContain('tone-warning');
    expect(notice.querySelector('mat-icon')?.textContent).toBe('warning');
    expect(notice.textContent).toContain('Energy data are missing.');
  });

  it('takes another icon when one is given', () => {
    expect(render('info', 'key').querySelector('mat-icon')?.textContent).toBe('key');
  });

  it('marks errors with their own icon', () => {
    expect(render('error').querySelector('mat-icon')?.textContent).toBe('error');
  });
});
