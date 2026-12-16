import { TestBed } from '@angular/core/testing';
import { TranslocoService } from '@jsverse/transloco';

import { Api, setLanguage, setPortalLanguage } from '../../api';
import { translocoTesting } from '../../../testing/transloco-testing';
import { LanguageService } from './language.service';

describe('LanguageService (requirement 087)', () => {
  const api = { invoke: vi.fn().mockResolvedValue(undefined) };

  beforeEach(() => {
    localStorage.clear();
    api.invoke.mockClear();
    TestBed.configureTestingModule({
      imports: [translocoTesting()],
      providers: [{ provide: Api, useValue: api }],
    });
  });

  afterEach(() => localStorage.clear());

  it('uses the choice of the login first', () => {
    localStorage.setItem('ot.language', 'en');
    expect(TestBed.inject(LanguageService).sessionLanguage('de', 'en')).toBe('de');
  });

  it('keeps the last language of the browser for a login without a choice', () => {
    localStorage.setItem('ot.language', 'en');
    expect(TestBed.inject(LanguageService).sessionLanguage(null, 'de')).toBe('en');
  });

  it('falls back to the language of the organization', () => {
    expect(TestBed.inject(LanguageService).sessionLanguage(null, 'de')).toBe('de');
    expect(TestBed.inject(LanguageService).sessionLanguage(null, null)).toBeNull();
  });

  it('applies a language without storing it in the backend', () => {
    const service = TestBed.inject(LanguageService);
    service.apply('de');

    expect(TestBed.inject(TranslocoService).getActiveLang()).toBe('de');
    expect(localStorage.getItem('ot.language')).toBe('de');
    expect(document.documentElement.lang).toBe('de');
    expect(api.invoke).not.toHaveBeenCalled();
    service.apply('fr');
    expect(TestBed.inject(TranslocoService).getActiveLang()).toBe('de');
  });

  it('stores a choice for staff and for the portal login', async () => {
    const service = TestBed.inject(LanguageService);

    await service.choose('de', 'staff');
    expect(api.invoke).toHaveBeenCalledWith(setLanguage, { body: { language: 'de' } });
    await service.choose('en', 'portal');
    expect(api.invoke).toHaveBeenCalledWith(setPortalLanguage, { body: { language: 'en' } });
    api.invoke.mockClear();
    await service.choose('de', 'none');
    expect(api.invoke).not.toHaveBeenCalled();
  });
});
