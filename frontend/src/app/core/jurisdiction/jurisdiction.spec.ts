import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { translocoTesting } from '../../../testing/transloco-testing';
import { JurisdictionInfo, germanLaw, germanLegalText, jurisdictionOf } from './jurisdiction';

describe('jurisdiction', () => {
  it('derives the jurisdiction from the country like the backend', () => {
    expect(jurisdictionOf('DE')).toBe('DE');
    expect(jurisdictionOf('at')).toBe('AT');
    expect(jurisdictionOf('CH')).toBe('CH');
    expect(jurisdictionOf('NL')).toBe('OTHER');
    expect(jurisdictionOf(undefined)).toBe('OTHER');
    expect(germanLaw('DE')).toBe(true);
    expect(germanLaw('AT')).toBe(false);
    expect(germanLaw(undefined)).toBe(true);
  });

  it('finds German legal text outside Germany (decision 202, requirement 217)', () => {
    expect(germanLegalText('AT', 'Nach § 556 BGB')).toBe(true);
    expect(germanLegalText('OTHER', 'Nach § 556 BGB')).toBe(true);
    expect(germanLegalText('DE', 'Nach § 556 BGB')).toBe(false);
    expect(germanLegalText('CH', 'Ohne Paragraphen')).toBe(false);
    // Until the property is known, no warning.
    expect(germanLegalText(null, 'Nach § 556 BGB')).toBe(false);
  });

  async function render(jurisdiction: string, mode: 'chip' | 'hint' = 'chip') {
    await TestBed.configureTestingModule({
      imports: [JurisdictionInfo, translocoTesting()],
      providers: [provideRouter([])],
    }).compileComponents();
    const fixture = TestBed.createComponent(JurisdictionInfo);
    fixture.componentRef.setInput('jurisdiction', jurisdiction);
    fixture.componentRef.setInput('mode', mode);
    await fixture.whenStable();
    return fixture.nativeElement as HTMLElement;
  }

  it('shows Germany as chip without hint', async () => {
    const element = await render('DE');
    expect(element.querySelector('[data-testid="jurisdiction-DE"]')?.textContent).toContain(
      'Germany',
    );
    expect(element.querySelector('[data-testid="jurisdiction-hint"]')).toBeNull();
  });

  it('marks other countries as framework with a hint', async () => {
    const element = await render('AT');
    expect(element.querySelector('[data-testid="jurisdiction-AT"]')?.textContent).toContain(
      'Austria – framework',
    );
    expect(element.querySelector('[data-testid="jurisdiction-hint"]')?.textContent).toContain(
      'not checked',
    );
  });

  it('shows only the hint in hint mode', async () => {
    const element = await render('CH', 'hint');
    expect(element.querySelector('[data-testid="jurisdiction-CH"]')).toBeNull();
    expect(element.querySelector('[data-testid="jurisdiction-hint"]')).not.toBeNull();
  });
});
