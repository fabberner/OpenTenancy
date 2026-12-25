import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MatDialog } from '@angular/material/dialog';
import { provideRouter } from '@angular/router';
import { describe, expect, it, vi } from 'vitest';

import {
  Api,
  getLetterLayout,
  getShippedLetterLayout,
  listLetterLayoutSampleRecords,
  previewLetterLayout,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { preloadTemplateEditor } from '../../../testing/template-editor';
import { translocoTesting } from '../../../testing/transloco-testing';
import { LetterLayoutPage, columnsToText, textToColumns } from './letter-layout-page';
import { IMAGE_NAME, imageNameFrom } from './template-image-library';

describe('letter layout page', () => {
  preloadTemplateEditor();

  it('turns footer columns into four text areas and back, without empty lines and columns', () => {
    expect(columnsToText([['Demo GmbH', 'Lindenstraße 12'], ['IBAN DE02']])).toEqual([
      'Demo GmbH\nLindenstraße 12',
      'IBAN DE02',
      '',
      '',
    ]);
    expect(
      textToColumns([' Demo GmbH \n\nLindenstraße 12', '', 'a\nb\nc\nd\ne\nf\ng', '']),
    ).toEqual([
      ['Demo GmbH', 'Lindenstraße 12'],
      ['a', 'b', 'c', 'd', 'e', 'f'],
    ]);
  });

  it('suggests image names the backend accepts', () => {
    expect(imageNameFrom('Logo Firma 2.png')).toBe('logofirma2');
    expect(imageNameFrom('Unterschrift_Müller.JPG')).toBe('unterschriftmuller');
    expect(imageNameFrom('2024 logo.png')).toBe('logo');
    expect(imageNameFrom('---.png')).toBe('image');
    for (const name of ['logofirma2', 'unterschriftmuller', 'logo', 'image']) {
      expect(IMAGE_NAME.test(name)).toBe(true);
    }
    expect(IMAGE_NAME.test('Bad-Name')).toBe(false);
  });

  it('previews a real dunning letter or statement in the unsaved layout (requirement 217)', async () => {
    const layout = {
      logoPosition: 'RIGHT',
      footerColumns: [],
      accentColor: '#000000',
      foldMarks: false,
      pageNumbers: true,
      version: 2,
    };
    const invoke = vi.fn((fn: unknown, params?: { kind?: string }) => {
      switch (fn) {
        case getLetterLayout:
          return Promise.resolve(layout);
        case getShippedLetterLayout:
          return Promise.resolve({
            letterheadHtml: '',
            followHeaderHtml: '',
            footerHtml: '',
            css: '',
          });
        case previewLetterLayout:
          return Promise.resolve({ pages: ['data:image/png;base64,AA=='] });
        case listLetterLayoutSampleRecords:
          return Promise.resolve(
            params?.kind === 'DUNNING_LETTER'
              ? [
                  { id: 41, label: 'M-000004 · Zahlungserinnerung · 01.12.2026' },
                  { id: 40, label: 'M-000002 · 1. Mahnung · 15.11.2026' },
                ]
              : [],
          );
        default:
          return Promise.resolve([]);
      }
    });
    TestBed.configureTestingModule({
      imports: [translocoTesting()],
      providers: [
        provideRouter([]),
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
        { provide: Api, useValue: { invoke } },
        { provide: MatDialog, useValue: {} },
        { provide: CurrentUserService, useValue: { canDesignTemplates: signal(true) } },
      ],
    });
    const fixture = TestBed.createComponent(LetterLayoutPage);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const page = fixture.componentInstance as unknown as {
      choosePreviewSample(sample: string): Promise<void>;
      chooseRecord(id: number): void;
    };
    const previews = () =>
      invoke.mock.calls.filter((c) => c[0] === previewLetterLayout).map((c) => c[1]);

    // The sample letter at first.
    expect(previews()[0]).not.toHaveProperty('sample');
    expect(element.querySelector('[data-testid="layout-preview-sample"]')).not.toBeNull();

    await page.choosePreviewSample('DUNNING_LETTER');
    await fixture.whenStable();
    expect(invoke).toHaveBeenCalledWith(listLetterLayoutSampleRecords, { kind: 'DUNNING_LETTER' });
    expect(previews().at(-1)).toMatchObject({ sample: 'DUNNING_LETTER', recordId: 41 });
    expect(element.querySelector('[data-testid="layout-preview-record"]')).not.toBeNull();

    page.chooseRecord(40);
    await fixture.whenStable();
    expect(previews().at(-1)).toMatchObject({ sample: 'DUNNING_LETTER', recordId: 40 });

    // Without statements the list says so, and the preview stays on the sample letter.
    await page.choosePreviewSample('UTILITY_STATEMENT');
    await fixture.whenStable();
    expect(
      element.querySelector('[data-testid="layout-preview-no-records"]')?.textContent,
    ).toContain('No statement yet');
    expect(previews().at(-1)).not.toHaveProperty('sample');
  });
});
