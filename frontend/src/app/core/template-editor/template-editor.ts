import { BreakpointObserver } from '@angular/cdk/layout';
import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  ElementRef,
  ViewEncapsulation,
  afterNextRender,
  computed,
  effect,
  forwardRef,
  inject,
  input,
  signal,
  viewChild,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { ControlValueAccessor, NG_VALUE_ACCESSOR } from '@angular/forms';
import { TranslocoDirective } from '@jsverse/transloco';
import { map } from 'rxjs';

import { PHONE_QUERY } from '../tour/tour-steps';
import type { TemplateEditorHandle } from './codemirror-editor';
import { EditorFinding, EditorMode, EditorVariable, pathOptions } from './template-model';

/**
 * The template editor (requirement 054, decision 160): CodeMirror 6 with highlighting of HTML, CSS, Thymeleaf
 * attributes and {{placeholders}}, completion of the declared variables and the server's findings at their line.
 * A form control (`formControlName`); CodeMirror is loaded when the first editor appears. On phones it is read-only.
 */
@Component({
  selector: 'ot-template-editor',
  imports: [TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  encapsulation: ViewEncapsulation.None,
  providers: [
    { provide: NG_VALUE_ACCESSOR, useExisting: forwardRef(() => TemplateEditor), multi: true },
  ],
  styles: `
    ot-template-editor {
      display: block;
    }
    .ot-template-editor-host {
      min-height: var(--ot-editor-min-height, 14rem);
      max-height: var(--ot-editor-max-height, 32rem);
      display: flex;
      flex-direction: column;
    }
    .ot-template-editor-host .cm-editor {
      flex: 1;
      min-height: var(--ot-editor-min-height, 14rem);
    }
    .ot-template-editor-hint {
      margin: var(--ot-space-1) 0 0;
      font: var(--mat-sys-body-small);
      color: var(--mat-sys-on-surface-variant);
    }
  `,
  template: `
    <ng-container *transloco="let t">
      <div #host class="ot-template-editor-host" [attr.data-mode]="mode()"></div>
      @if (phone() && !readonly()) {
        <p class="ot-template-editor-hint" data-testid="template-editor-phone">
          {{ t('templates.editor.phoneReadOnly') }}
        </p>
      }
    </ng-container>
  `,
})
export class TemplateEditor implements ControlValueAccessor {
  readonly mode = input<EditorMode>('letter-text');
  readonly variables = input<readonly EditorVariable[]>([]);
  readonly findings = input<readonly EditorFinding[]>([]);
  readonly readonly = input(false);
  /** Accessible name of the editing area. */
  readonly label = input('');
  readonly testId = input<string>();

  private readonly host = viewChild.required<ElementRef<HTMLElement>>('host');
  private readonly destroyRef = inject(DestroyRef);
  protected readonly phone = toSignal(
    inject(BreakpointObserver)
      .observe(PHONE_QUERY)
      .pipe(map((state) => state.matches)),
    { initialValue: false },
  );
  private readonly disabled = signal(false);
  private readonly effectiveReadOnly = computed(
    () => this.readonly() || this.disabled() || this.phone(),
  );

  private readonly editor = signal<TemplateEditorHandle | null>(null);
  private value = '';
  private onChange: (value: string) => void = () => undefined;
  private onTouched: () => void = () => undefined;

  private destroyed = false;

  constructor() {
    afterNextRender(() => void this.create());
    effect(() => this.editor()?.setFindings(this.findings()));
    effect(() => this.editor()?.setReadOnly(this.effectiveReadOnly()));
    this.destroyRef.onDestroy(() => {
      this.destroyed = true;
      this.editor()?.destroy();
    });
  }

  writeValue(value: string | null): void {
    this.value = value ?? '';
    this.editor()?.setValue(this.value);
  }

  registerOnChange(fn: (value: string) => void): void {
    this.onChange = fn;
  }

  registerOnTouched(fn: () => void): void {
    this.onTouched = fn;
  }

  setDisabledState(disabled: boolean): void {
    this.disabled.set(disabled);
  }

  /** Inserts text at the cursor, e.g. a placeholder chosen from a list. */
  insert(text: string): void {
    const editor = this.editor();
    if (editor) {
      editor.insert(text);
      return;
    }
    // CodeMirror is still loading: append, the editor starts with the new value.
    this.value += text;
    this.onChange(this.value);
  }

  private async create(): Promise<void> {
    const { createTemplateEditor } = await import('./codemirror-editor');
    // The dialog may have closed while CodeMirror was loading.
    if (this.editor() || this.destroyed) {
      return;
    }
    this.editor.set(
      createTemplateEditor(this.host().nativeElement, {
        mode: this.mode(),
        value: this.value,
        readOnly: this.effectiveReadOnly(),
        label: this.label(),
        testId: this.testId(),
        options: (source) => pathOptions(this.variables(), source),
        onChange: (value) => {
          this.value = value;
          this.onChange(value);
        },
        onBlur: () => this.onTouched(),
      }),
    );
  }
}
