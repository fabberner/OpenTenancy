/**
 * The CodeMirror 6 setup of the template editor (requirement 054, decision 160). Loaded lazily by `TemplateEditor`,
 * so CodeMirror is not part of the initial bundle.
 */
import {
  autocompletion,
  closeBrackets,
  closeBracketsKeymap,
  Completion,
  CompletionContext,
  CompletionResult,
  completionKeymap,
} from '@codemirror/autocomplete';
import { defaultKeymap, history, historyKeymap, indentWithTab } from '@codemirror/commands';
import { css } from '@codemirror/lang-css';
import { html } from '@codemirror/lang-html';
import { bracketMatching, HighlightStyle, syntaxHighlighting } from '@codemirror/language';
import { Diagnostic, lintGutter, setDiagnostics } from '@codemirror/lint';
import { Compartment, EditorState, Extension } from '@codemirror/state';
import {
  Decoration,
  DecorationSet,
  EditorView,
  highlightActiveLine,
  keymap,
  lineNumbers,
  MatchDecorator,
  placeholder as placeholderText,
  ViewPlugin,
  ViewUpdate,
} from '@codemirror/view';
import { tags } from '@lezer/highlight';

import {
  EditorFinding,
  EditorMode,
  PathOption,
  completionContext,
  completionText,
  findingRange,
} from './template-model';

export interface EditorOptions {
  readonly mode: EditorMode;
  readonly value: string;
  readonly readOnly: boolean;
  readonly label: string;
  readonly testId?: string;
  readonly placeholder?: string;
  /** Current completions (they depend on the source for loop variables). */
  readonly options: (source: string) => readonly PathOption[];
  readonly onChange: (value: string) => void;
  readonly onBlur: () => void;
}

export interface TemplateEditorHandle {
  setValue(value: string): void;
  setReadOnly(readOnly: boolean): void;
  setFindings(findings: readonly EditorFinding[]): void;
  /** Inserts text at the cursor (or replaces the selection) and focuses the editor. */
  insert(text: string): void;
  destroy(): void;
}

/** Token classes; their colours are in `styles.scss` (light and dark). */
const highlight = HighlightStyle.define([
  { tag: tags.tagName, class: 'ot-tok-tag' },
  { tag: tags.attributeName, class: 'ot-tok-attribute' },
  { tag: [tags.attributeValue, tags.string], class: 'ot-tok-string' },
  { tag: tags.comment, class: 'ot-tok-comment' },
  { tag: [tags.propertyName, tags.keyword], class: 'ot-tok-property' },
  { tag: [tags.number, tags.unit, tags.color], class: 'ot-tok-number' },
]);

/** Editor colours from the Material tokens, so light and dark mode follow the theme (requirement 053). */
const theme = EditorView.theme({
  '&': {
    border: '1px solid var(--mat-sys-outline-variant)',
    borderRadius: 'var(--mat-sys-corner-extra-small)',
    backgroundColor: 'var(--mat-sys-surface-container-lowest)',
    color: 'var(--mat-sys-on-surface)',
    fontSize: '0.875rem',
  },
  '&.cm-focused': { outline: '2px solid var(--mat-sys-primary)', outlineOffset: '-1px' },
  '.cm-scroller': {
    fontFamily: "ui-monospace, 'SFMono-Regular', Menlo, Consolas, monospace",
    lineHeight: '1.5',
  },
  '.cm-gutters': {
    backgroundColor: 'var(--mat-sys-surface-container)',
    color: 'var(--mat-sys-on-surface-variant)',
    borderRight: '1px solid var(--mat-sys-outline-variant)',
  },
  '.cm-activeLine, .cm-activeLineGutter': {
    backgroundColor: 'color-mix(in srgb, var(--mat-sys-primary) 6%, transparent)',
  },
  '.cm-cursor, .cm-dropCursor': { borderLeftColor: 'var(--mat-sys-on-surface)' },
  '&.cm-focused > .cm-scroller > .cm-selectionLayer .cm-selectionBackground, .cm-selectionBackground':
    {
      backgroundColor: 'color-mix(in srgb, var(--mat-sys-primary) 25%, transparent)',
    },
  '.cm-placeholder': { color: 'var(--mat-sys-on-surface-variant)' },
  '.cm-tooltip': {
    backgroundColor: 'var(--mat-sys-surface-container-high)',
    color: 'var(--mat-sys-on-surface)',
    border: '1px solid var(--mat-sys-outline-variant)',
    borderRadius: 'var(--mat-sys-corner-small)',
    boxShadow: 'var(--mat-sys-level2)',
  },
  '.cm-tooltip-autocomplete > ul > li[aria-selected]': {
    backgroundColor: 'var(--mat-sys-secondary-container)',
    color: 'var(--mat-sys-on-secondary-container)',
  },
  '.cm-completionDetail': {
    color: 'var(--mat-sys-on-surface-variant)',
    fontStyle: 'normal',
    marginLeft: '0.75rem',
  },
});

function language(mode: EditorMode): Extension {
  if (mode === 'html') {
    return html({ autoCloseTags: true });
  }
  return mode === 'css' ? css() : [];
}

/** Marks the template constructs on top of the HTML highlighting (or of plain text for letter texts). */
function marks(mode: EditorMode): Extension {
  if (mode === 'css') {
    return [];
  }
  const decorators =
    mode === 'letter-text'
      ? [
          new MatchDecorator({
            regexp: /\{\{[^{}]*\}\}/g,
            decoration: Decoration.mark({ class: 'ot-tok-variable' }),
          }),
          new MatchDecorator({
            regexp: /\*\*/g,
            decoration: Decoration.mark({ class: 'ot-tok-bold' }),
          }),
        ]
      : [
          new MatchDecorator({
            regexp: /\$\{[^}]*\}|\[\[[^\]]*\]\]/g,
            decoration: Decoration.mark({ class: 'ot-tok-variable' }),
          }),
          new MatchDecorator({
            regexp: /\b(?:data-)?th[:-][a-z]+/g,
            decoration: Decoration.mark({ class: 'ot-tok-thymeleaf' }),
          }),
        ];
  return decorators.map((decorator) =>
    ViewPlugin.fromClass(
      class {
        decorations: DecorationSet;
        constructor(view: EditorView) {
          this.decorations = decorator.createDeco(view);
        }
        update(update: ViewUpdate) {
          this.decorations = decorator.updateDeco(update, this.decorations);
        }
      },
      { decorations: (plugin) => plugin.decorations },
    ),
  );
}

function completions(options: EditorOptions) {
  return (context: CompletionContext): CompletionResult | null => {
    const line = context.state.doc.lineAt(context.pos);
    const before = line.text.slice(0, context.pos - line.from);
    const started = completionContext(options.mode, before);
    if (!started) {
      return null;
    }
    const items: Completion[] = options.options(context.state.doc.toString()).map((o) => ({
      label: o.path,
      // The example value, e.g. "M-000001"; the description follows in the info box.
      ...(o.example ? { detail: o.example } : {}),
      info: o.description,
      type: o.kind === 'MAP' || o.kind === 'LIST' ? 'namespace' : 'variable',
      // Inserts the path (and the closing braces if missing) and puts the cursor behind the braces.
      apply: (view: EditorView, _completion: Completion, from: number, to: number) => {
        const rest = view.state.doc.sliceString(to, view.state.doc.lineAt(to).to);
        const text = completionText(options.mode, o.path, rest);
        const close = options.mode === 'letter-text' ? '}}' : '}';
        const behind =
          text === o.path ? to + rest.indexOf(close) + close.length - (to - from) + text.length : 0;
        view.dispatch({
          changes: { from, to, insert: text },
          selection: { anchor: text === o.path ? behind : from + text.length },
        });
      },
    }));
    return { from: line.from + started.from, options: items, validFor: /^[\w.]*$/ };
  };
}

export function createTemplateEditor(
  parent: HTMLElement,
  options: EditorOptions,
): TemplateEditorHandle {
  const readOnly = new Compartment();
  const readOnlyExtensions = (value: boolean) => [
    EditorState.readOnly.of(value),
    EditorView.editable.of(!value),
  ];
  let applying = false;
  /** Until the user has been in the editor, inserted text goes to the end (e.g. a placeholder chip clicked first). */
  let visited = false;
  const view = new EditorView({
    parent,
    state: EditorState.create({
      doc: options.value,
      extensions: [
        lineNumbers(),
        history(),
        highlightActiveLine(),
        bracketMatching(),
        closeBrackets(),
        lintGutter(),
        EditorView.lineWrapping,
        language(options.mode),
        theme,
        syntaxHighlighting(highlight),
        marks(options.mode),
        autocompletion({ override: [completions(options)], activateOnTyping: true }),
        keymap.of([
          ...closeBracketsKeymap,
          ...completionKeymap,
          ...defaultKeymap,
          ...historyKeymap,
          indentWithTab,
        ]),
        readOnly.of(readOnlyExtensions(options.readOnly)),
        options.placeholder ? placeholderText(options.placeholder) : [],
        EditorView.contentAttributes.of({
          'aria-label': options.label,
          ...(options.testId ? { 'data-testid': options.testId } : {}),
        }),
        EditorView.updateListener.of((update) => {
          if (update.docChanged && !applying) {
            options.onChange(update.state.doc.toString());
          }
          if (update.focusChanged && update.view.hasFocus) {
            visited = true;
          }
          if (update.focusChanged && !update.view.hasFocus) {
            options.onBlur();
          }
        }),
      ],
    }),
  });

  return {
    setValue(value: string) {
      if (value === view.state.doc.toString()) {
        return;
      }
      applying = true;
      view.dispatch({ changes: { from: 0, to: view.state.doc.length, insert: value } });
      applying = false;
    },
    setReadOnly(value: boolean) {
      view.dispatch({ effects: readOnly.reconfigure(readOnlyExtensions(value)) });
    },
    setFindings(findings: readonly EditorFinding[]) {
      const lines = view.state.doc.toString().split('\n');
      const diagnostics: Diagnostic[] = findings.map((f) => ({
        ...findingRange(lines, f),
        severity: f.severity === 'ERROR' ? 'error' : 'warning',
        message: f.message,
      }));
      view.dispatch(setDiagnostics(view.state, diagnostics));
    },
    insert(text: string) {
      const end = view.state.doc.length;
      const { from, to } = visited ? view.state.selection.main : { from: end, to: end };
      view.dispatch({
        changes: { from, to, insert: text },
        selection: { anchor: from + text.length },
      });
      view.focus();
    },
    destroy() {
      view.destroy();
    },
  };
}
