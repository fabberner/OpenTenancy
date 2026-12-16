import { TranslocoService } from '@jsverse/transloco';

import type { TemplateFinding } from '../../api/models/template-finding';

/** Braces in parameter values (e.g. a malformed {{placeholder}}) must not be read as Transloco parameters. */
const OPEN = '⁣open⁣';
const CLOSE = '⁣close⁣';

/** The message of a finding of the server check, in the UI language (`templates.findings.<code>`). */
export function findingMessage(transloco: TranslocoService, finding: TemplateFinding): string {
  const params: Record<string, string> = {};
  for (const [key, value] of Object.entries(finding.params)) {
    params[key] = value.replaceAll('{{', OPEN).replaceAll('}}', CLOSE);
  }
  if (params['kind']) {
    params['kind'] = transloco.translate('templates.kinds.' + params['kind']);
  }
  return transloco
    .translate('templates.findings.' + finding.code, params)
    .replaceAll(OPEN, '{{')
    .replaceAll(CLOSE, '}}');
}
