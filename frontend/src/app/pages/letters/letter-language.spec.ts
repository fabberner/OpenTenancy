import { describe, expect, it } from 'vitest';

import { LetterTemplateResponse } from '../../api';
import { templatesFor, twinOf } from './letter-dialog';

const template = (
  id: number,
  code: string | undefined,
  language: string,
): LetterTemplateResponse => ({
  id,
  code,
  name: `T${id}`,
  category: 'TENANT',
  subject: 's',
  body: 'b',
  active: true,
  shipped: !!code,
  language,
  version: 0,
});

const TEMPLATES = [
  template(1, 'TENANT_LETTER', 'de'),
  template(2, 'TENANT_LETTER', 'en'),
  template(3, undefined, 'de'),
  template(4, undefined, 'en'),
];

describe('letter language (requirement 057)', () => {
  it('offers the templates of the language and own templates of the other one', () => {
    expect(templatesFor(TEMPLATES, 'en').map((t) => t.id)).toEqual([2, 3, 4]);
    expect(templatesFor(TEMPLATES, 'de').map((t) => t.id)).toEqual([1, 3, 4]);
  });

  it('finds the twin of a shipped template in the other language', () => {
    expect(twinOf(TEMPLATES, TEMPLATES[0], 'en')?.id).toBe(2);
    expect(twinOf(TEMPLATES, TEMPLATES[1], 'en')?.id).toBe(2);
    expect(twinOf(TEMPLATES, TEMPLATES[2], 'en')).toBeUndefined();
  });
});
