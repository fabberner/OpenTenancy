import { noticeParagraphs } from './circulars';

describe('noticeParagraphs', () => {
  it('splits paragraphs at blank lines and keeps line breaks inside', () => {
    expect(
      noticeParagraphs('Dear residents,\n\n**Date:** 12/01/2028\n**Time:** 08:00\n\n\nThanks'),
    ).toEqual([
      [{ text: 'Dear residents,', bold: false }],
      [
        { text: 'Date:', bold: true },
        { text: ' 12/01/2028\n', bold: false },
        { text: 'Time:', bold: true },
        { text: ' 08:00', bold: false },
      ],
      [{ text: 'Thanks', bold: false }],
    ]);
  });

  it('keeps markup as text', () => {
    expect(noticeParagraphs('<b>x</b>')).toEqual([[{ text: '<b>x</b>', bold: false }]]);
  });

  it('ignores empty input', () => {
    expect(noticeParagraphs('  \n\n ')).toEqual([]);
  });

  it('takes several blank lines with spaces as one separator', () => {
    expect(noticeParagraphs('a\n \t\n\r\n  b\nc')).toEqual([
      [{ text: 'a', bold: false }],
      [{ text: '  b\nc', bold: false }],
    ]);
  });
});
