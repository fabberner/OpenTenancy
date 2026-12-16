import {
  enhanceRenderedHelp,
  filterAudiences,
  normalizeForSearch,
  parseSections,
  plainText,
  prepareMarkdown,
} from './help-markdown';

describe('help Markdown', () => {
  describe('prepareMarkdown', () => {
    it('turns chapter links into help routes and image names into paths of the language', () => {
      const source =
        'See [Deposit](leases.md#deposit) and [Glossary](glossary.md).\n\n![Lease list](leases-list.png)';

      expect(prepareMarkdown(source, { language: 'de', area: 'staff', audiences: null })).toBe(
        'See [Deposit](/help/leases#deposit) and [Glossary](/help/glossary).\n\n' +
          '![Lease list](help-content/images/de/leases-list.png)',
      );
    });

    it('links to the portal help inside the portal', () => {
      expect(
        prepareMarkdown('[Profile](portal-tenant.md#profile)', {
          language: 'en',
          area: 'portal',
          audiences: ['tenant'],
        }),
      ).toBe('[Profile](/portal/help/portal-tenant#profile)');
    });

    it('removes hidden comments', () => {
      expect(
        prepareMarkdown('Deposit cap. <!-- decision 21 -->\n<!--\nnote\n-->\nEnd', {
          language: 'en',
          area: 'staff',
          audiences: null,
        }),
      ).toBe('Deposit cap. \n\nEnd');
    });

    it('leaves external links alone', () => {
      const source = '[Law](https://www.gesetze-im-internet.de/bgb/__556.html)';
      expect(prepareMarkdown(source, { language: 'en', area: 'staff', audiences: null })).toBe(
        source,
      );
    });
  });

  describe('filterAudiences', () => {
    const source = [
      'For everyone',
      '<!-- audience: weg-owner | board -->',
      'WEG only',
      '<!-- /audience -->',
      '<!-- audience: board -->',
      'Board only',
      '<!-- /audience -->',
      'End',
    ].join('\n');

    it('keeps the sections of the reader’s audiences', () => {
      expect(filterAudiences(source, ['weg-owner'])).toBe('For everyone\nWEG only\nEnd');
      expect(filterAudiences(source, ['board'])).toBe('For everyone\nWEG only\nBoard only\nEnd');
      expect(filterAudiences(source, ['tenant'])).toBe('For everyone\nEnd');
    });

    it('keeps everything without audiences (staff help and checks)', () => {
      expect(filterAudiences(source, null)).toBe('For everyone\nWEG only\nBoard only\nEnd');
    });
  });

  describe('parseSections', () => {
    it('splits a chapter at its headings with anchors and plain text', () => {
      const sections = parseSections(
        [
          '# Leases',
          'Intro with **bold** text.',
          '## Deposit {#deposit}',
          'At most [three](other.md) base rents. <!-- decision 21 -->',
          '```',
          '## not a heading',
          '```',
          '### Instalments {#instalments}',
          '| a | b |',
        ].join('\n'),
      );

      expect(sections).toEqual([
        { level: 1, title: 'Leases', anchor: null, text: 'Intro with bold text.' },
        // Code blocks are no headings, but their text can be found.
        {
          level: 2,
          title: 'Deposit',
          anchor: 'deposit',
          text: 'At most three base rents. not a heading',
        },
        { level: 3, title: 'Instalments', anchor: 'instalments', text: 'a b' },
      ]);
    });
  });

  it('plainText removes images, links, tags and emphasis', () => {
    expect(plainText('![x](a.png) **Bold** [link](b.md) <kbd>Enter</kbd> `code`')).toBe(
      'Bold link Enter code',
    );
  });

  it('normalizeForSearch ignores case, accents and ß', () => {
    expect(normalizeForSearch('Kündigung Straße')).toBe('kundigung strasse');
  });

  describe('enhanceRenderedHelp', () => {
    it('moves anchors into ids, wraps tables and loads images lazily', () => {
      const root = document.createElement('div');
      root.innerHTML =
        '<h2>Deposit <em>cap</em> {#deposit}</h2><h3>No anchor</h3>' +
        '<table><tr><td>1</td></tr></table><img src="a.png" alt="a">';

      enhanceRenderedHelp(root);

      const heading = root.querySelector('h2');
      expect(heading?.id).toBe('deposit');
      expect(heading?.textContent).toBe('Deposit cap');
      expect(root.querySelector('h3')?.id).toBe('');
      expect(root.querySelector('table')?.parentElement?.className).toBe('table-scroll');
      expect(root.querySelector('img')?.getAttribute('loading')).toBe('lazy');
    });

    it('offers the phone picture of screenshots with a phone variant', () => {
      const root = document.createElement('div');
      root.innerHTML =
        '<p><img src="help-content/images/de/portal-tenant-home.png" alt="a"></p>' +
        '<p><img src="help-content/images/de/leases-list.png" alt="b"></p>';

      enhanceRenderedHelp(root, new Set(['portal-tenant-home']));
      enhanceRenderedHelp(root, new Set(['portal-tenant-home']));

      const pictures = root.querySelectorAll('picture');
      expect(pictures).toHaveLength(1);
      const source = pictures[0].querySelector('source');
      expect(source?.getAttribute('srcset')).toBe(
        'help-content/images/de/portal-tenant-home.mobile.png',
      );
      expect(source?.getAttribute('media')).toBe('(max-width: 600px)');
      expect(pictures[0].querySelector('img')?.getAttribute('alt')).toBe('a');
      expect(root.querySelector('img[alt="b"]')?.parentElement?.tagName).toBe('P');
    });

    it('does not wrap a table twice', () => {
      const root = document.createElement('div');
      root.innerHTML = '<table><tr><td>1</td></tr></table>';
      enhanceRenderedHelp(root);
      enhanceRenderedHelp(root);
      expect(root.querySelectorAll('.table-scroll')).toHaveLength(1);
    });
  });
});
