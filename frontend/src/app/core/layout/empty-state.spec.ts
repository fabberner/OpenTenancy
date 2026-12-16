import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';

import { EmptyState } from './empty-state';

@Component({
  imports: [EmptyState],
  template: `<ot-empty-state icon="sell" text="No sales recorded."
    ><button type="button">Record sale</button></ot-empty-state
  >`,
})
class Host {}

describe('EmptyState', () => {
  it('shows icon, sentence and the button that fills the section (requirement 133)', async () => {
    TestBed.configureTestingModule({ imports: [Host] });
    const fixture = TestBed.createComponent(Host);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    expect(element.querySelector('mat-icon')?.textContent).toBe('sell');
    expect(element.querySelector('p')?.textContent).toBe('No sales recorded.');
    expect(element.querySelector('button')?.textContent).toBe('Record sale');
  });
});
