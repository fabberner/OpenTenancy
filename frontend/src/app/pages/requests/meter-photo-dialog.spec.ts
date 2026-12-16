import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA } from '@angular/material/dialog';

import { Api, downloadDocument, downloadRequestAttachment } from '../../api';
import { translocoTesting } from '../../../testing/transloco-testing';
import { MeterPhotoData, MeterPhotoDialog } from './meter-photo-dialog';

describe('MeterPhotoDialog', () => {
  let api: { invoke: ReturnType<typeof vi.fn> };

  async function render(data: MeterPhotoData) {
    api = { invoke: vi.fn(() => Promise.resolve(new Blob(['png'], { type: 'image/png' }))) };
    URL.createObjectURL = vi.fn(() => 'blob:photo');
    URL.revokeObjectURL = vi.fn();
    await TestBed.configureTestingModule({
      imports: [MeterPhotoDialog, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: MAT_DIALOG_DATA, useValue: data },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(MeterPhotoDialog);
    await fixture.whenStable();
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    return { fixture, byTestId };
  }

  const data: MeterPhotoData = {
    requestId: 5,
    documentId: 12,
    attachment: true,
    title: 'Cold water · 12345678',
  };

  it('loads an attachment of the open request and turns it in 90° steps and back', async () => {
    const { fixture, byTestId } = await render(data);

    expect(api.invoke).toHaveBeenCalledWith(downloadRequestAttachment, { id: 5, documentId: 12 });
    const photo = () => byTestId('meter-photo') as HTMLImageElement;
    expect(photo().getAttribute('src')).toBe('blob:photo');
    expect(photo().style.transform).toBe('rotate(0deg)');

    byTestId('meter-photo-right')!.click();
    fixture.detectChanges();
    expect(photo().style.transform).toBe('rotate(90deg)');
    expect(photo().classList).toContain('quarter');

    byTestId('meter-photo-right')!.click();
    fixture.detectChanges();
    expect(photo().style.transform).toBe('rotate(180deg)');

    byTestId('meter-photo-left')!.click();
    byTestId('meter-photo-left')!.click();
    fixture.detectChanges();
    expect(photo().style.transform).toBe('rotate(0deg)');

    byTestId('meter-photo-left')!.click();
    fixture.detectChanges();
    expect(photo().style.transform).toBe('rotate(270deg)');
  });

  it('loads the picture of the unit after the approval', async () => {
    await render({ ...data, attachment: false });

    expect(api.invoke).toHaveBeenCalledWith(downloadDocument, { id: 12 });
  });
});
