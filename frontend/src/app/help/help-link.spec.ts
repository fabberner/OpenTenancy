import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { SessionKind, SessionService } from '../core/auth/session.service';
import { translocoTesting } from '../../testing/transloco-testing';
import { HelpLink } from './help-link';

@Component({
  imports: [HelpLink],
  template: '<ot-help-link chapter="getting-started" anchor="roles" />',
})
class Host {}

describe('HelpLink', () => {
  async function render(kind: SessionKind) {
    TestBed.configureTestingModule({
      imports: [Host, translocoTesting()],
      providers: [provideRouter([]), { provide: SessionService, useValue: { kind: signal(kind) } }],
    });
    const fixture = TestBed.createComponent(Host);
    await fixture.whenStable();
    return fixture.nativeElement.querySelector('a') as HTMLAnchorElement;
  }

  it('opens the section in the staff help', async () => {
    const link = await render('staff');
    expect(link.getAttribute('href')).toBe('/help/getting-started#roles');
    expect(link.getAttribute('aria-label')).toBe('Help');
  });

  it('opens the portal help for portal users', async () => {
    const link = await render('portal');
    expect(link.getAttribute('href')).toBe('/portal/help/getting-started#roles');
  });
});
