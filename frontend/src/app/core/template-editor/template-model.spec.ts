import { describe, expect, it } from 'vitest';

import {
  EditorVariable,
  editorVariables,
  completionContext,
  completionText,
  findingRange,
  pathOptions,
} from './template-model';

const text = (name: string, example?: string): EditorVariable => ({
  name,
  kind: 'TEXT',
  description: name,
  example,
  fields: [],
});

const VARIABLES: EditorVariable[] = [
  { name: 'lease', kind: 'MAP', description: 'Lease', fields: [text('reference', 'M-000001')] },
  { name: 'rows', kind: 'LIST', description: 'Items', fields: [text('item'), text('amount')] },
  { name: 'recipient', kind: 'LIST', description: 'Address lines', fields: [] },
  { name: 'fee', kind: 'FLAG', description: 'With fee', fields: [] },
];

describe('template editor model', () => {
  it('offers the paths of maps and the fields of loop variables found in the source', () => {
    expect(pathOptions(VARIABLES).map((o) => o.path)).toEqual([
      'lease',
      'lease.reference',
      'rows',
      'recipient',
      'fee',
    ]);
    const source = `<tr th:each="row : \${rows}"></tr><div th:each="line : \${recipient}"></div>
      <p th:each="x : \${fee}"></p>`;
    const paths = pathOptions(VARIABLES, source).map((o) => o.path);
    expect(paths).toContain('row.item');
    expect(paths).toContain('row.amount');
    expect(paths).toContain('line');
    expect(paths).not.toContain('x');
    expect(pathOptions(VARIABLES, source).find((o) => o.path === 'lease.reference')?.example).toBe(
      'M-000001',
    );
  });

  it('recognizes a started placeholder per syntax', () => {
    expect(completionContext('letter-text', 'Hallo {{ lease.re')).toEqual({
      from: 9,
      typed: 'lease.re',
    });
    expect(completionContext('letter-text', 'Hallo {{')).toEqual({ from: 8, typed: '' });
    expect(completionContext('letter-text', 'Hallo ${lease')).toBeNull();
    expect(completionContext('html', '<p th:text="${row.')).toEqual({ from: 14, typed: 'row.' });
    expect(completionContext('html', '<p>[[${')).toEqual({ from: 7, typed: '' });
    expect(completionContext('html', '<p>{{lease')).toBeNull();
    expect(completionContext('css', 'p { color: ${x')).toBeNull();
  });

  it('adds the closing braces unless they follow', () => {
    expect(completionText('letter-text', 'lease.reference', ' und')).toBe('lease.reference}}');
    expect(completionText('letter-text', 'lease.reference', '}} und')).toBe('lease.reference');
    expect(completionText('html', 'title', '" class')).toBe('title}');
    expect(completionText('html', 'title', '}"')).toBe('title');
  });

  it('turns line and column into document offsets, clamped to the line', () => {
    const lines = ['<html>', '  <p th:utext="x">', '</html>'];
    expect(
      findingRange(lines, { line: 2, column: 6, severity: 'ERROR', message: '', length: 8 }),
    ).toEqual({ from: 12, to: 20 });
    expect(findingRange(lines, { line: 3, column: 50, severity: 'WARNING', message: '' })).toEqual({
      from: 33,
      to: 33,
    });
    expect(findingRange(lines, { line: 9, column: 1, severity: 'ERROR', message: '' })).toEqual({
      from: 26,
      to: 27,
    });
    expect(findingRange([], { line: 1, column: 1, severity: 'ERROR', message: '' })).toEqual({
      from: 0,
      to: 0,
    });
  });

  it('describes declared variables in the UI language', () => {
    const declared = [
      {
        name: 'layout',
        kind: 'MAP' as const,
        descriptionDe: 'Briefbild',
        descriptionEn: 'Letter layout',
        fields: [
          {
            name: 'name',
            kind: 'TEXT' as const,
            descriptionDe: 'Name',
            descriptionEn: 'Name EN',
            example: 'Demo',
            fields: [],
          },
        ],
      },
    ];
    expect(editorVariables(declared, 'de')[0].description).toBe('Briefbild');
    expect(editorVariables(declared, 'en')[0].fields[0]).toEqual({
      name: 'name',
      kind: 'TEXT',
      description: 'Name EN',
      example: 'Demo',
      fields: [],
    });
  });
});
