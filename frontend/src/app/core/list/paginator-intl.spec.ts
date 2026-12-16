import { TestBed } from '@angular/core/testing';
import { MatPaginatorIntl } from '@angular/material/paginator';
import { TranslocoService } from '@jsverse/transloco';

import { translocoTesting } from '../../../testing/transloco-testing';
import { TranslatedPaginatorIntl } from './paginator-intl';

describe('TranslatedPaginatorIntl', () => {
  let intl: MatPaginatorIntl;
  let transloco: TranslocoService;

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [translocoTesting()],
      providers: [{ provide: MatPaginatorIntl, useClass: TranslatedPaginatorIntl }],
    });
    intl = TestBed.inject(MatPaginatorIntl);
    transloco = TestBed.inject(TranslocoService);
  });

  it('shows the labels in English', () => {
    expect(intl.itemsPerPageLabel).toBe('Items per page:');
    expect(intl.getRangeLabel(1, 20, 45)).toBe('21 – 40 of 45');
  });

  it('switches to German and tells the paginators', () => {
    let changed = 0;
    intl.changes.subscribe(() => changed++);

    transloco.setActiveLang('de');

    expect(intl.itemsPerPageLabel).toBe('Einträge pro Seite:');
    expect(intl.nextPageLabel).toBe('Nächste Seite');
    expect(intl.getRangeLabel(2, 20, 45)).toBe('41 – 45 von 45');
    expect(changed).toBeGreaterThan(0);
  });

  it('names an empty list', () => {
    transloco.setActiveLang('de');
    expect(intl.getRangeLabel(0, 20, 0)).toBe('0 von 0');
  });
});
