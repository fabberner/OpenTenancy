/**
 * What the template editor works with (requirement 054, ADR-027): the declared variables of a template, the findings
 * of the server check, and the two syntaxes – letter texts with {{placeholders}} (ADR-015) and HTML templates.
 * Pure functions, so completion and positions are unit-tested without CodeMirror.
 */

/** Letter texts with {{placeholders}}, HTML templates, or a style sheet (letter layout). */
export type EditorMode = 'letter-text' | 'html' | 'css';

export type VariableKind = 'TEXT' | 'FLAG' | 'LIST' | 'MAP' | 'IMAGE';

export interface EditorVariable {
  readonly name: string;
  readonly kind: VariableKind;
  /** Already in the UI language. */
  readonly description: string;
  readonly example?: string;
  readonly fields: readonly EditorVariable[];
}

export interface EditorFinding {
  readonly line: number;
  readonly column: number;
  readonly severity: 'ERROR' | 'WARNING';
  /** Already translated. */
  readonly message: string;
  /** Length of the marked text, e.g. the placeholder; 1 if unknown. */
  readonly length?: number;
}

/** One completion: the path to insert, with its description and kind. */
export interface PathOption {
  readonly path: string;
  readonly kind: VariableKind;
  readonly description: string;
  readonly example?: string;
}

const EACH =
  /th:each\s*=\s*"\s*([A-Za-z][A-Za-z0-9]*)\s*:\s*\$\{\s*([A-Za-z][A-Za-z0-9.]*)\s*\}\s*"/g;

/** All paths of the variables (maps opened up), plus the loop variables of `th:each` attributes in the source. */
export function pathOptions(
  variables: readonly EditorVariable[],
  source = '',
): readonly PathOption[] {
  const options: PathOption[] = [];
  const add = (prefix: string, list: readonly EditorVariable[]) => {
    for (const v of list) {
      const path = prefix + v.name;
      options.push({ path, kind: v.kind, description: v.description, example: v.example });
      if (v.kind === 'MAP') {
        add(path + '.', v.fields);
      }
    }
  };
  add('', variables);
  for (const match of source.matchAll(EACH)) {
    const [, loopVariable, listPath] = match;
    const list = find(variables, listPath);
    if (list?.kind !== 'LIST') {
      continue;
    }
    if (list.fields.length === 0) {
      options.push({ path: loopVariable, kind: 'TEXT', description: list.description });
    } else {
      add(loopVariable + '.', list.fields);
    }
  }
  const seen = new Set<string>();
  return options.filter((o) => !seen.has(o.path) && seen.add(o.path));
}

function find(variables: readonly EditorVariable[], path: string): EditorVariable | undefined {
  let current: EditorVariable | undefined;
  let list = variables;
  for (const part of path.split('.')) {
    current = list.find((v) => v.name === part);
    if (!current) {
      return undefined;
    }
    list = current.fields;
  }
  return current;
}

/** The started placeholder before the cursor: `{{lease.re` (letter text) or `${lease.re` (HTML). */
export function completionContext(
  mode: EditorMode,
  textBefore: string,
): { readonly from: number; readonly typed: string } | null {
  if (mode === 'css') {
    return null;
  }
  const pattern = mode === 'letter-text' ? /\{\{\s*([\w.]*)$/ : /\$\{\s*([\w.]*)$/;
  const match = pattern.exec(textBefore);
  if (!match) {
    return null;
  }
  return { from: textBefore.length - match[1].length, typed: match[1] };
}

/** What completing a path inserts: the closing braces too, unless they follow already. */
export function completionText(mode: EditorMode, path: string, textAfter: string): string {
  const close = mode === 'letter-text' ? '}}' : '}';
  return textAfter.trimStart().startsWith(close) ? path : path + close;
}

/** Offsets of a finding in the document (lines and columns are 1-based), clamped to its line. */
export function findingRange(
  lines: readonly string[],
  finding: EditorFinding,
): { readonly from: number; readonly to: number } {
  const lineIndex = Math.min(Math.max(finding.line, 1), Math.max(lines.length, 1)) - 1;
  let offset = 0;
  for (let i = 0; i < lineIndex; i++) {
    offset += lines[i].length + 1;
  }
  const lineText = lines[lineIndex] ?? '';
  const column = Math.min(Math.max(finding.column, 1) - 1, lineText.length);
  const from = offset + column;
  const to = Math.min(offset + lineText.length, from + Math.max(finding.length ?? 1, 1));
  return { from, to: Math.max(to, from) };
}

/** A variable as the API declares it (ADR-027), with descriptions in German and English. */
export interface DeclaredVariable {
  readonly name: string;
  readonly kind: VariableKind;
  readonly descriptionDe: string;
  readonly descriptionEn: string;
  readonly example?: string;
  readonly fields: readonly DeclaredVariable[];
}

/** The declared variables with the description in the UI language, for the completion. */
export function editorVariables(
  variables: readonly DeclaredVariable[],
  language: string,
): readonly EditorVariable[] {
  return variables.map((v) => ({
    name: v.name,
    kind: v.kind,
    description: language === 'de' ? v.descriptionDe : v.descriptionEn,
    example: v.example,
    fields: editorVariables(v.fields, language),
  }));
}
