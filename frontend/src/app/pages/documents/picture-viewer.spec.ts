import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialog, MatDialogRef } from '@angular/material/dialog';
import { provideRouter } from '@angular/router';
import { Subject } from 'rxjs';

import { Api, Picture, downloadDocument, setCoverPicture } from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { PictureViewer, PictureViewerData } from './picture-viewer';

describe('PictureViewer', () => {
  const close = vi.fn();
  const picture = (id: number, extra: Partial<Picture> = {}): Picture => ({
    id,
    fileName: `p${id}.jpg`,
    pictureType: 'EXTERIOR',
    source: 'PROPERTY',
    createdAt: '2026-11-01T10:00:00Z',
    cover: false,
    version: 0,
    ...extra,
  });
  let resolveCover: () => void;
  let api: { invoke: ReturnType<typeof vi.fn> };

  async function render(data: Partial<PictureViewerData> = {}) {
    close.mockReset();
    api = {
      invoke: vi.fn((fn: unknown) =>
        fn === setCoverPicture
          ? new Promise<void>((resolve) => (resolveCover = resolve))
          : Promise.resolve(fn === downloadDocument ? new Blob() : null),
      ),
    };
    URL.createObjectURL = vi.fn(() => 'blob:picture');
    URL.revokeObjectURL = vi.fn();
    await TestBed.configureTestingModule({
      imports: [PictureViewer, translocoTesting()],
      providers: [
        provideRouter([]),
        { provide: Api, useValue: api },
        { provide: MatDialog, useValue: { open: vi.fn() } },
        { provide: SaveFeedback, useValue: { saved: vi.fn(), failed: vi.fn() } },
        { provide: MatDialogRef, useValue: { close, backdropClick: () => new Subject() } },
        {
          provide: MAT_DIALOG_DATA,
          useValue: {
            propertyId: 7,
            pictures: [picture(1), picture(2, { unitId: 5, unitName: 'WE 01' })],
            index: 0,
            canEdit: true,
            ...data,
          },
        },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(PictureViewer);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    return { fixture, element, byTestId };
  }

  it('goes to the next picture with the arrow key and offers the cover of its unit', async () => {
    const { fixture, element, byTestId } = await render();
    expect(byTestId('picture-cover-unit')).toBeNull();

    element.dispatchEvent(new KeyboardEvent('keydown', { key: 'ArrowRight', bubbles: true }));
    await fixture.whenStable();

    expect(element.textContent).toContain('2 / 2');
    expect(byTestId('picture-cover-unit')!.textContent).toContain('Cover of WE 01');
    expect(api.invoke).toHaveBeenCalledWith(downloadDocument, { id: 2 });
  });

  it('waits for a running change before closing and reports it', async () => {
    const { fixture, byTestId } = await render();

    byTestId('picture-cover-property')!.click();
    byTestId('picture-close')!.click();
    await fixture.whenStable();
    expect(close).not.toHaveBeenCalled();

    resolveCover();
    await vi.waitFor(() => expect(close).toHaveBeenCalledWith(true));
    expect(api.invoke).toHaveBeenCalledWith(setCoverPicture, {
      id: 7,
      body: { documentId: 1 },
    });
  });

  it('shows handover and ticket photos without changing actions', async () => {
    const { byTestId } = await render({
      pictures: [picture(3, { source: 'TICKET', ticketId: 9, ticketTitle: 'Wasserhahn' })],
    });
    expect(byTestId('picture-delete')).toBeNull();
    expect(byTestId('picture-cover-property')).toBeNull();
    expect(byTestId('picture-download')).not.toBeNull();
  });
});
