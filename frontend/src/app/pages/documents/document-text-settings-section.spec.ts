import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { Api, DocumentTextProgressResponse } from '../../api';
import { translocoTesting } from '../../../testing/transloco-testing';
import { DocumentTextSettingsSection } from './document-text-settings-section';

describe('DocumentTextSettingsSection', () => {
  async function render(progress: DocumentTextProgressResponse) {
    TestBed.configureTestingModule({
      imports: [DocumentTextSettingsSection, translocoTesting()],
      providers: [
        provideRouter([]),
        { provide: Api, useValue: { invoke: vi.fn().mockResolvedValue(progress) } },
      ],
    });
    const fixture = TestBed.createComponent(DocumentTextSettingsSection);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    return (id: string) => element.querySelector(`[data-testid="${id}"]`)?.textContent?.trim();
  }

  it('shows the progress while documents are read, without the skipped ones', async () => {
    const text = await render({
      total: 120,
      done: 70,
      working: 28,
      failed: 2,
      skipped: 20,
      ocrAvailable: true,
    });

    expect(text('document-text-progress')).toBe('Reading texts: 72 of 100 documents');
    expect(text('document-text-failed-count')).toContain('2 documents could not be read');
    expect(text('document-text-ocr')).toContain(
      'Text recognition for scans and photos is available',
    );
  });

  it('says when everything is read and when the installation has no text recognition', async () => {
    const text = await render({
      total: 10,
      done: 8,
      working: 0,
      failed: 0,
      skipped: 2,
      ocrAvailable: false,
    });

    expect(text('document-text-progress')).toBe('The texts of 8 documents are searchable.');
    expect(text('document-text-failed-count')).toBeUndefined();
    expect(text('document-text-ocr')).toContain('no text recognition');
  });

  it('warns while the text recognition does not answer', async () => {
    const text = await render({
      total: 3,
      done: 1,
      working: 2,
      failed: 0,
      skipped: 0,
      ocrAvailable: true,
      ocrUnreachableSince: '2026-12-05T21:30:00Z',
    });

    expect(text('document-text-ocr-unreachable')).toContain('has not answered since');
  });
});
