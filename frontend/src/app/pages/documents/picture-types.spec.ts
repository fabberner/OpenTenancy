import { groupByType, storePictureView, storedPictureView } from './picture-types';

describe('picture types', () => {
  const p = (id: number, pictureType: string) => ({ id, pictureType });

  it('groups by type in the order of the selection list, unknown types last by name', () => {
    const groups = groupByType(
      [p(1, 'DAMAGE'), p(2, 'Keller'), p(3, 'EXTERIOR'), p(4, 'DAMAGE'), p(5, 'Dach')],
      ['EXTERIOR', 'INTERIOR', 'DAMAGE'],
    );
    expect(groups.map((g) => g.type)).toEqual(['EXTERIOR', 'DAMAGE', 'Dach', 'Keller']);
    // Within a group the pictures keep their order (newest first from the server).
    expect(groups[1].pictures.map((x) => x.id)).toEqual([1, 4]);
  });

  it('groups nothing for no pictures', () => {
    expect(groupByType([], ['EXTERIOR'])).toEqual([]);
  });

  it('remembers the view and falls back to the grid', () => {
    localStorage.removeItem('ot.pictures.view');
    expect(storedPictureView()).toBe('GRID');
    storePictureView('BY_TYPE');
    expect(storedPictureView()).toBe('BY_TYPE');
    localStorage.setItem('ot.pictures.view', 'nonsense');
    expect(storedPictureView()).toBe('GRID');
    localStorage.removeItem('ot.pictures.view');
  });
});
