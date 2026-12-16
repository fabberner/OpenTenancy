import { TestBed } from '@angular/core/testing';

import { translocoTesting } from '../../../testing/transloco-testing';
import { PlaceholderPage } from './placeholder-page';

describe('PlaceholderPage', () => {
  it('shows the translated title from the route data', async () => {
    await TestBed.configureTestingModule({
      imports: [PlaceholderPage, translocoTesting()],
    }).compileComponents();

    const fixture = TestBed.createComponent(PlaceholderPage);
    fixture.componentRef.setInput('titleKey', 'nav.contacts');
    await fixture.whenStable();

    const element = fixture.nativeElement as HTMLElement;
    expect(element.querySelector('h1')?.textContent).toBe('Contacts');
    expect(element.textContent).toContain('This area is not available yet.');
  });
});
