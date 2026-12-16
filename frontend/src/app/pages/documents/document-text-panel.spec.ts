import { Clipboard } from '@angular/cdk/clipboard';
import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MatSnackBar } from '@angular/material/snack-bar';

import { Api, DocumentTextResponse, getDocumentText, retryDocumentText } from '../../api';
import { translocoTesting } from '../../../testing/transloco-testing';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { DocumentTextPanel, textWorking } from './document-text-panel';

describe('DocumentTextPanel', () => {
  async function render(text: DocumentTextResponse, canEdit = true) {
    const api = {
      invoke: vi.fn((fn: unknown) => Promise.resolve(fn === getDocumentText ? text : undefined)),
    };
    const clipboard = { copy: vi.fn(() => true) };
    const snackBar = { open: vi.fn() };
    TestBed.configureTestingModule({
      imports: [DocumentTextPanel, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: Clipboard, useValue: clipboard },
        { provide: MatSnackBar, useValue: snackBar },
        { provide: CurrentUserService, useValue: { canEditMasterData: () => canEdit } },
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ],
    });
    const fixture = TestBed.createComponent(DocumentTextPanel);
    fixture.componentRef.setInput('documentId', 7);
    fixture.componentRef.setInput('status', text.status);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    return { fixture, api, clipboard, byTestId };
  }

  async function open(fixture: { whenStable(): Promise<unknown> }, header: HTMLElement | null) {
    header?.querySelector<HTMLElement>('mat-expansion-panel-header')?.click();
    await fixture.whenStable();
  }

  it('loads the text only when opened and copies it', async () => {
    const { fixture, api, clipboard, byTestId } = await render({
      status: 'DONE',
      source: 'TEXT_LAYER',
      content: 'Wasserschaden im Keller',
      pages: 1,
      truncated: false,
    });
    expect(api.invoke).not.toHaveBeenCalled();
    expect(byTestId('document-text-status')?.textContent).toContain('Searchable');

    await open(fixture, byTestId('document-text-panel'));
    expect(api.invoke).toHaveBeenCalledWith(getDocumentText, { id: 7 });
    expect(byTestId('document-text-content')?.textContent).toBe('Wasserschaden im Keller');

    byTestId('document-text-copy')?.click();
    expect(clipboard.copy).toHaveBeenCalledWith('Wasserschaden im Keller');
  });

  it('says when no text was found', async () => {
    const { fixture, byTestId } = await render({ status: 'DONE', pages: 1, truncated: false });
    await open(fixture, byTestId('document-text-panel'));
    expect(byTestId('document-text-empty')).not.toBeNull();
  });

  it('offers "Try again" for a failed document to users who may change documents', async () => {
    const { fixture, api, byTestId } = await render({
      status: 'FAILED',
      problem: 'UNREADABLE',
      truncated: false,
    });
    await open(fixture, byTestId('document-text-panel'));
    expect(byTestId('document-text-failed')).not.toBeNull();

    byTestId('document-text-retry')?.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(retryDocumentText, { id: 7 });
  });

  it('hides "Try again" from readers', async () => {
    const { fixture, byTestId } = await render(
      { status: 'FAILED', problem: 'UNREADABLE', truncated: false },
      false,
    );
    await open(fixture, byTestId('document-text-panel'));
    expect(byTestId('document-text-retry')).toBeNull();
  });

  it('knows which states are still in processing', () => {
    expect(['PENDING', 'OCR_PENDING', 'OCR_RUNNING'].every((s) => textWorking(s as never))).toBe(
      true,
    );
    expect(textWorking('DONE')).toBe(false);
    expect(textWorking(undefined)).toBe(false);
  });
});
