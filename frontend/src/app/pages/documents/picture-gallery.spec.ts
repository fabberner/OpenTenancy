import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MatDialog } from '@angular/material/dialog';
import { of } from 'rxjs';

import { Api, Picture, getThumbnail, listPictures } from '../../api';
import { translocoTesting } from '../../../testing/transloco-testing';
import { PictureGallery } from './picture-gallery';
import { PictureUploadDialog } from './picture-upload-dialog';
import { PictureViewer } from './picture-viewer';

describe('PictureGallery', () => {
  const picture = (id: number, pictureType: string, extra: Partial<Picture> = {}): Picture => ({
    id,
    fileName: `p${id}.jpg`,
    pictureType,
    source: 'PROPERTY',
    createdAt: '2026-11-01T10:00:00Z',
    cover: false,
    version: 0,
    ...extra,
  });
  const pictures = [
    picture(1, 'EXTERIOR', { cover: true, caption: 'Straßenseite' }),
    picture(2, 'Einbauküche', { unitId: 5, unitName: 'WE 01' }),
    picture(3, 'DAMAGE', { source: 'TICKET', ticketId: 9, unitId: 5, unitName: 'WE 01' }),
  ];
  const dialog = { open: vi.fn() };
  let api: { invoke: ReturnType<typeof vi.fn> };

  async function render(canEdit = true) {
    api = {
      invoke: vi.fn((fn: unknown) =>
        Promise.resolve(fn === listPictures ? pictures : fn === getThumbnail ? new Blob() : null),
      ),
    };
    URL.createObjectURL = vi.fn(() => 'blob:thumb');
    await TestBed.configureTestingModule({
      imports: [PictureGallery, translocoTesting()],
      providers: [
        provideRouter([]),
        { provide: Api, useValue: api },
        { provide: MatDialog, useValue: dialog },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(PictureGallery);
    fixture.componentRef.setInput('propertyId', 7);
    fixture.componentRef.setInput('units', [{ id: 5, name: 'WE 01' }]);
    fixture.componentRef.setInput('canEdit', canEdit);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    return { fixture, element, byTestId };
  }

  it('shows thumbnails with translated or own types, captions and the cover', async () => {
    const { element, byTestId } = await render();

    expect(api.invoke).toHaveBeenCalledWith(listPictures, { propertyId: 7 });
    const tiles = element.querySelectorAll('.tile');
    expect(tiles).toHaveLength(3);
    expect(tiles[0].textContent).toContain('Exterior');
    expect(tiles[0].textContent).toContain('Straßenseite');
    expect(tiles[0].querySelector('.cover')).not.toBeNull();
    expect(tiles[1].textContent).toContain('Einbauküche');
    expect(tiles[1].textContent).toContain('WE 01');
    expect(byTestId('picture-add')).not.toBeNull();
    await vi.waitFor(() =>
      expect(element.querySelector('img')?.getAttribute('src')).toBe('blob:thumb'),
    );
  });

  it('filters by type on the client and by unit on the server', async () => {
    const { fixture, element, byTestId } = await render();
    const chip = (type: string) =>
      byTestId('picture-type-filter-' + type)!.querySelector<HTMLElement>('.mat-mdc-chip-action')!;

    expect(byTestId('picture-type-filter-all')!.textContent).toContain('(3)');
    expect(byTestId('picture-type-filter-DAMAGE')!.textContent).toContain('Damage (1)');
    chip('DAMAGE').click();
    await fixture.whenStable();
    expect(element.querySelectorAll('.tile')).toHaveLength(1);
    // A second click on the chosen type shows all types again.
    chip('DAMAGE').click();
    await fixture.whenStable();
    expect(element.querySelectorAll('.tile')).toHaveLength(3);
    expect(
      byTestId('picture-type-filter-all')!
        .querySelector('[role="option"]')!
        .getAttribute('aria-selected'),
    ).toBe('true');

    (fixture.componentInstance as unknown as { unitId: { set(v: number): void } }).unitId.set(5);
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(listPictures, { propertyId: 7, unitId: 5 });
  });

  it('orders the type chips like the selection list, own types last', async () => {
    const { element } = await render();
    const chips = [...element.querySelectorAll('[data-testid^="picture-type-filter-"]')].map((c) =>
      c.getAttribute('data-testid'),
    );
    expect(chips).toEqual([
      'picture-type-filter-all',
      'picture-type-filter-EXTERIOR',
      'picture-type-filter-DAMAGE',
      'picture-type-filter-Einbauküche',
    ]);
  });

  it('groups by type, remembers the view and opens the viewer in the order shown', async () => {
    const { fixture, element, byTestId } = await render();
    byTestId('picture-view-BY_TYPE')!.querySelector('button')!.click();
    await fixture.whenStable();

    const headings = [...element.querySelectorAll('.group h3')].map((h) => h.textContent?.trim());
    expect(headings).toEqual(['Exterior (1)', 'Damage (1)', 'Einbauküche (1)']);
    expect(localStorage.getItem('ot.pictures.view')).toBe('BY_TYPE');

    dialog.open.mockReturnValue({ afterClosed: () => of(false) });
    byTestId('picture-3')!.click();
    expect(dialog.open).toHaveBeenCalledWith(
      PictureViewer,
      expect.objectContaining({
        data: expect.objectContaining({
          index: 1,
          pictures: [pictures[0], pictures[2], pictures[1]],
        }),
      }),
    );
    localStorage.removeItem('ot.pictures.view');
  });

  it('offers no upload to readers and opens the viewer', async () => {
    const { byTestId } = await render(false);
    expect(byTestId('picture-add')).toBeNull();

    dialog.open.mockReturnValue({ afterClosed: () => of(false) });
    byTestId('picture-2')!.click();
    expect(dialog.open).toHaveBeenCalledWith(
      PictureViewer,
      expect.objectContaining({
        data: expect.objectContaining({ index: 1, canEdit: false, propertyId: 7 }),
      }),
    );
  });

  it('uploads the chosen files in a dialog and reloads afterwards', async () => {
    const { fixture, byTestId } = await render();
    const changed = vi.fn();
    fixture.componentInstance.changed.subscribe(changed);
    dialog.open.mockReturnValue({ afterClosed: () => of(true) });

    const input = byTestId('picture-file-input') as HTMLInputElement;
    const file = new File(['x'], 'fassade.jpg', { type: 'image/jpeg' });
    Object.defineProperty(input, 'files', { value: [file], configurable: true });
    input.dispatchEvent(new Event('change'));
    await fixture.whenStable();

    expect(dialog.open).toHaveBeenCalledWith(
      PictureUploadDialog,
      expect.objectContaining({ data: expect.objectContaining({ files: [file], propertyId: 7 }) }),
    );
    expect(changed).toHaveBeenCalled();
  });
});
