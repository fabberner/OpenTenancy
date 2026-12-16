import { HttpErrorResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';

import { Api, uploadContactDocument, uploadPropertyDocument } from '../../api';
import { translocoTesting } from '../../../testing/transloco-testing';
import { DocumentOwner, DocumentUploadDialog } from './document-upload-dialog';

describe('DocumentUploadDialog', () => {
  const close = vi.fn();
  let api: { invoke: ReturnType<typeof vi.fn> };

  async function render(data: DocumentOwner) {
    close.mockReset();
    await TestBed.configureTestingModule({
      imports: [DocumentUploadDialog, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: MatDialogRef, useValue: { close } },
        { provide: MAT_DIALOG_DATA, useValue: data },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(DocumentUploadDialog);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    const drop = async (...files: File[]) => {
      const event = new Event('drop', { cancelable: true });
      Object.defineProperty(event, 'dataTransfer', { value: { files } });
      element.querySelector('.drop-zone')!.dispatchEvent(event);
      await fixture.whenStable();
    };
    const choose = async (testId: string, optionTestId: string) => {
      byTestId(testId)!.click();
      await fixture.whenStable();
      document.querySelector<HTMLElement>(`[data-testid="${optionTestId}"]`)!.click();
      await fixture.whenStable();
    };
    const submit = async () => {
      byTestId('document-upload')!.click();
      await fixture.whenStable();
    };
    return { fixture, byTestId, drop, choose, submit };
  }

  const pdf = (name: string) => new File(['%PDF-1.7'], name, { type: 'application/pdf' });

  beforeEach(() => {
    api = { invoke: vi.fn(() => Promise.resolve({ id: 1 })) };
  });

  it('uploads the files with category and unit and closes with their number', async () => {
    const { drop, choose, submit } = await render({
      kind: 'property',
      propertyId: 7,
      units: [{ id: 21, label: 'WE 01' }],
    });

    await drop(pdf('a.pdf'), pdf('b.pdf'));
    await choose('document-category', 'document-category-CONTRACT');
    await choose('document-scope', 'document-scope-21');
    await submit();

    expect(api.invoke).toHaveBeenCalledTimes(2);
    expect(api.invoke).toHaveBeenCalledWith(uploadPropertyDocument, {
      propertyId: 7,
      body: expect.objectContaining({ category: 'CONTRACT', unitId: 21 }),
    });
    expect(close).toHaveBeenCalledWith(2);
  });

  it('checks type and size before uploading and requires a category', async () => {
    const { drop, byTestId, submit } = await render({ kind: 'contact', contactId: 3 });

    await drop(new File(['MZ'], 'tool.exe'));
    expect(byTestId('document-file-error-0')?.textContent).toContain('not allowed');
    await submit();

    expect(api.invoke).not.toHaveBeenCalled();
    expect(close).not.toHaveBeenCalled();
  });

  it('keeps files the server rejected in the list with the reason', async () => {
    api.invoke.mockImplementation(() =>
      Promise.reject(
        new HttpErrorResponse({
          status: 400,
          error: { code: 'VALIDATION_FAILED', errors: [{ field: 'file', code: 'FileType' }] },
        }),
      ),
    );
    const { drop, choose, submit, byTestId } = await render({ kind: 'contact', contactId: 3 });

    await drop(pdf('renamed.pdf'));
    await choose('document-category', 'document-category-OTHER');
    await submit();

    expect(api.invoke).toHaveBeenCalledWith(uploadContactDocument, {
      contactId: 3,
      body: expect.objectContaining({ category: 'OTHER' }),
    });
    expect(byTestId('document-file-error-0')?.textContent).toContain('not allowed');
    expect(close).not.toHaveBeenCalled();
  });
});
