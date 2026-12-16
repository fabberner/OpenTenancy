import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { HttpErrorResponse } from '@angular/common/http';

import { Api, uploadPropertyDocument } from '../../api';
import { translocoTesting } from '../../../testing/transloco-testing';
import { PictureUploadData, PictureUploadDialog } from './picture-upload-dialog';

describe('PictureUploadDialog', () => {
  const close = vi.fn();
  let api: { invoke: ReturnType<typeof vi.fn> };

  async function render(files: File[], fail?: string) {
    close.mockReset();
    api = {
      invoke: vi.fn((_fn: unknown, params?: { body?: { file?: File } }) =>
        params?.body?.file?.name === fail
          ? Promise.reject(
              new HttpErrorResponse({
                status: 400,
                error: { errors: [{ field: 'file', code: 'PictureFormat' }] },
              }),
            )
          : Promise.resolve({ id: 1 }),
      ),
    };
    const data: PictureUploadData = {
      propertyId: 7,
      files,
      units: [{ id: 5, name: 'WE 01' }],
      unitId: 5,
    };
    await TestBed.configureTestingModule({
      imports: [PictureUploadDialog, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: MatDialogRef, useValue: { close } },
        { provide: MAT_DIALOG_DATA, useValue: data },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(PictureUploadDialog);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    return { fixture, element, byTestId };
  }

  const jpeg = (name: string) => new File(['x'], name, { type: 'image/jpeg' });
  const uploads = () => api.invoke.mock.calls.filter(([fn]) => fn === uploadPropertyDocument);

  it('uploads every file with the type, unit and trimmed caption', async () => {
    const { fixture, byTestId } = await render([jpeg('a.jpg'), jpeg('b.jpeg')]);
    const caption = byTestId('picture-upload-caption') as HTMLInputElement;
    caption.value = '  Fassade ';
    caption.dispatchEvent(new Event('input'));

    byTestId('picture-upload-save')!.click();
    await vi.waitFor(() => expect(close).toHaveBeenCalledWith(true));
    await fixture.whenStable();

    expect(uploads()).toHaveLength(2);
    expect(api.invoke).toHaveBeenCalledWith(uploadPropertyDocument, {
      propertyId: 7,
      body: {
        file: expect.any(File),
        category: 'PICTURE',
        pictureType: 'OTHER',
        caption: 'Fassade',
        unitId: 5,
      },
    });
  });

  it('skips files of other types and keeps going after a failed one', async () => {
    const { fixture, element, byTestId } = await render(
      [jpeg('a.jpg'), new File(['x'], 'IMG.heic', { type: 'image/heic' }), jpeg('broken.jpg')],
      'broken.jpg',
    );
    expect(element.textContent).toContain('Only JPEG, PNG or WebP pictures');

    byTestId('picture-upload-save')!.click();
    await vi.waitFor(() => expect(uploads()).toHaveLength(2));
    await fixture.whenStable();

    expect(close).not.toHaveBeenCalled();
    expect(element.querySelectorAll('li.failed')).toHaveLength(2);
    (element.querySelector('mat-dialog-actions button') as HTMLElement).click();
    expect(close).toHaveBeenCalledWith(true);
  });
});
