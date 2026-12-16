import { highlight, passageParts } from './highlight';

describe('highlight', () => {
  it('marks the first match without case and accents', () => {
    expect(highlight('Lindenstraße 12', 'strasse')).toEqual([
      { text: 'Linden', hit: false },
      { text: 'straße', hit: true },
      { text: ' 12', hit: false },
    ]);
    expect(highlight('Müller, Jürgen', 'MULL')).toEqual([
      { text: 'Müll', hit: true },
      { text: 'er, Jürgen', hit: false },
    ]);
  });

  it('leaves labels without match or without query whole', () => {
    expect(highlight('Wohnanlage', 'xyz')).toEqual([{ text: 'Wohnanlage', hit: false }]);
    expect(highlight('Wohnanlage', '')).toEqual([{ text: 'Wohnanlage', hit: false }]);
  });
});

describe('passageParts', () => {
  it('marks the words between the marks of the server and removes the marks', () => {
    expect(passageParts('Wasserschaden im ⟦Keller⟧ der ⟦Wohnanlage⟧ festgestellt')).toEqual([
      { text: 'Wasserschaden im ', hit: false },
      { text: 'Keller', hit: true },
      { text: ' der ', hit: false },
      { text: 'Wohnanlage', hit: true },
      { text: ' festgestellt', hit: false },
    ]);
  });

  it('keeps a passage without marks and ignores a mark that is not closed', () => {
    expect(passageParts('nur Text')).toEqual([{ text: 'nur Text', hit: false }]);
    expect(passageParts('offen ⟦Keller')).toEqual([{ text: 'offen Keller', hit: false }]);
  });
});
