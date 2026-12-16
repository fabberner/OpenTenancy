import { TestBed } from '@angular/core/testing';
import { MatTooltip } from '@angular/material/tooltip';
import { By } from '@angular/platform-browser';

import { FieldInfo } from './field-info';

describe('FieldInfo (requirement 110)', () => {
  it('opens the full explanation on a tap and names the button for screen readers', async () => {
    const fixture = TestBed.createComponent(FieldInfo);
    fixture.componentRef.setInput('text', 'Rent is charged from this month on.');
    fixture.componentRef.setInput('label', 'More about Accounting start');
    await fixture.whenStable();
    const button = (fixture.nativeElement as HTMLElement).querySelector('button')!;
    const tooltip = fixture.debugElement.query(By.directive(MatTooltip)).injector.get(MatTooltip);

    expect(button.getAttribute('aria-label')).toBe('More about Accounting start');
    expect(tooltip.message).toBe('Rent is charged from this month on.');
    const toggle = vi.spyOn(tooltip, 'toggle');
    button.click();
    expect(toggle).toHaveBeenCalled();
  });
});
