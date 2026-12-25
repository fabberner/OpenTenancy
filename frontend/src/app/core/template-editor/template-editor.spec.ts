import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { describe, expect, it } from 'vitest';

import { preloadTemplateEditor } from '../../../testing/template-editor';
import { translocoTesting } from '../../../testing/transloco-testing';
import { TemplateEditor } from './template-editor';
import { EditorFinding } from './template-model';

@Component({
  imports: [ReactiveFormsModule, TemplateEditor],
  template: `<ot-template-editor
    [formControl]="body"
    testId="body"
    label="Text"
    [findings]="findings()"
    [readonly]="readonly()"
  />`,
})
class Host {
  readonly body = new FormControl('Hallo {{tenant.names}}', { nonNullable: true });
  readonly findings = signal<readonly EditorFinding[]>([]);
  readonly readonly = signal(false);
}

async function editorReady(element: HTMLElement): Promise<HTMLElement> {
  for (let i = 0; i < 100; i++) {
    const content = element.querySelector<HTMLElement>('[data-testid="body"]');
    if (content) {
      return content;
    }
    await new Promise((resolve) => setTimeout(resolve, 20));
  }
  throw new Error('CodeMirror did not start');
}

describe('TemplateEditor', () => {
  preloadTemplateEditor();

  it('shows the form value, follows changes, marks findings and becomes read-only', async () => {
    TestBed.configureTestingModule({ imports: [Host, translocoTesting()] });
    const fixture = TestBed.createComponent(Host);
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    const content = await editorReady(element);

    expect(content.textContent).toBe('Hallo {{tenant.names}}');
    expect(content.getAttribute('aria-label')).toBe('Text');
    expect(content.querySelector('.ot-tok-variable')?.textContent).toBe('{{tenant.names}}');

    fixture.componentInstance.body.setValue('Neu {{lease.number}}');
    expect(content.textContent).toBe('Neu {{lease.number}}');

    fixture.componentInstance.findings.set([
      { line: 1, column: 5, severity: 'ERROR', message: 'Unknown', length: 16 },
    ]);
    fixture.detectChanges();
    await fixture.whenStable();
    expect(content.querySelector('.cm-lintRange-error')?.textContent).toBe('{{lease.number}}');

    fixture.componentInstance.readonly.set(true);
    fixture.detectChanges();
    await fixture.whenStable();
    expect(content.getAttribute('contenteditable')).toBe('false');
    fixture.destroy();
  });

  it('appends inserted text while CodeMirror is still loading', () => {
    TestBed.configureTestingModule({ imports: [Host, translocoTesting()] });
    const fixture = TestBed.createComponent(Host);
    fixture.detectChanges();
    const editor = fixture.debugElement.children[0].componentInstance as TemplateEditor;

    editor.insert(' und {{lease.reference}}');

    expect(fixture.componentInstance.body.value).toBe(
      'Hallo {{tenant.names}} und {{lease.reference}}',
    );
    fixture.destroy();
  });
});
