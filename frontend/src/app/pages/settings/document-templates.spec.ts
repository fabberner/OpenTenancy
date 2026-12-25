import { HttpErrorResponse } from '@angular/common/http';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MatDialog } from '@angular/material/dialog';
import { provideRouter } from '@angular/router';
import { describe, expect, it } from 'vitest';

import {
  Api,
  DocumentTemplateSummaryResponse,
  TemplateVariable,
  getDocumentTemplate,
  getShippedDocumentTemplate,
  previewDocumentTemplate,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { preloadTemplateEditor } from '../../../testing/template-editor';
import { translocoTesting } from '../../../testing/transloco-testing';
import { DocumentTemplatePage, referenceRows } from './document-template-page';
import { byGroup } from './document-templates-page';

const summary = (
  type: DocumentTemplateSummaryResponse['type'],
  group: DocumentTemplateSummaryResponse['group'],
): DocumentTemplateSummaryResponse => ({
  type,
  group,
  required: [],
  languages: [{ language: 'de', status: 'SHIPPED' }],
});

describe('document templates', () => {
  preloadTemplateEditor();

  it('groups the templates in the order letters, WEG, protocols', () => {
    const groups = byGroup([
      summary('HANDOVER_PROTOCOL', 'PROTOCOLS'),
      summary('DUNNING_LETTER', 'LETTERS'),
      summary('MEETING_MINUTES', 'WEG'),
      summary('LETTER', 'LETTERS'),
    ]);
    expect(groups.map((g) => g.group)).toEqual(['LETTERS', 'WEG', 'PROTOCOLS']);
    expect(groups[0].templates.map((t) => t.type)).toEqual(['DUNNING_LETTER', 'LETTER']);
  });

  it('flattens the variables for the reference without the texts of the language file', () => {
    const variables: TemplateVariable[] = [
      { name: 'text', kind: 'MAP', descriptionDe: 'Text', descriptionEn: 'Text', fields: [] },
      {
        name: 'rows',
        kind: 'LIST',
        descriptionDe: 'Offene Posten',
        descriptionEn: 'Open items',
        fields: [
          {
            name: 'amount',
            kind: 'TEXT',
            descriptionDe: 'Betrag',
            descriptionEn: 'Amount',
            example: '750,00 €',
            fields: [],
          },
        ],
      },
    ];
    expect(referenceRows(variables, 'de')).toEqual([
      { path: 'rows', depth: 0, kind: 'LIST', description: 'Offene Posten', example: undefined },
      { path: 'rows.amount', depth: 1, kind: 'TEXT', description: 'Betrag', example: '750,00 €' },
    ]);
  });

  it('shows an error of the preview that is no finding, e.g. its time limit (requirement 217)', async () => {
    const template = {
      type: 'DUNNING_LETTER',
      language: 'de',
      body: '<p>x</p>',
      own: false,
      status: 'SHIPPED',
    };
    const invoke = vi.fn((fn: unknown) =>
      fn === previewDocumentTemplate
        ? Promise.reject(
            new HttpErrorResponse({
              status: 409,
              error: { status: 409, code: 'PREVIEW_TIMEOUT' },
            }),
          )
        : fn === getDocumentTemplate || fn === getShippedDocumentTemplate
          ? Promise.resolve(template)
          : Promise.resolve([]),
    );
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
    const fixture = TestBed.createComponent(DocumentTemplatePage);
    fixture.componentRef.setInput('type', 'DUNNING_LETTER');
    fixture.componentRef.setInput('language', 'de');
    await fixture.whenStable();
    await fixture.whenStable();

    expect(invoke).toHaveBeenCalledWith(previewDocumentTemplate, {
      type: 'DUNNING_LETTER',
      language: 'de',
      body: { body: '<p>x</p>' },
    });
    const notice = (fixture.nativeElement as HTMLElement).querySelector(
      '[data-testid="document-template-preview-error"]',
    );
    expect(notice?.textContent).toContain('The preview took longer than 10 seconds');
  });
});
