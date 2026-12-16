/**
 * The side-by-side comparison of an own template copy with the shipped template (requirement 056, decision 158).
 * Loaded lazily with CodeMirror's merge view; both sides are read-only.
 */
import { html } from '@codemirror/lang-html';
import { MergeView } from '@codemirror/merge';
import { EditorState } from '@codemirror/state';
import { EditorView } from '@codemirror/view';

export function createMergeView(parent: HTMLElement, own: string, shipped: string): () => void {
  const readOnly = [
    EditorState.readOnly.of(true),
    EditorView.editable.of(false),
    EditorView.lineWrapping,
    html(),
  ];
  const view = new MergeView({
    a: { doc: own, extensions: readOnly },
    b: { doc: shipped, extensions: readOnly },
    parent,
    collapseUnchanged: { margin: 3, minSize: 6 },
  });
  return () => view.destroy();
}
