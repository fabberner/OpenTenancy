import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  ElementRef,
  ViewEncapsulation,
  effect,
  inject,
  input,
  viewChild,
} from '@angular/core';

/**
 * Own copy and shipped template side by side, differences marked (requirement 056). CodeMirror's merge view is loaded
 * when the comparison is opened.
 */
@Component({
  selector: 'ot-template-compare',
  changeDetection: ChangeDetectionStrategy.OnPush,
  encapsulation: ViewEncapsulation.None,
  styles: `
    ot-template-compare {
      display: block;
    }
    .ot-template-compare-labels {
      display: grid;
      grid-template-columns: 1fr 1fr;
      font: var(--mat-sys-label-large);
      color: var(--mat-sys-on-surface-variant);
      margin-bottom: var(--ot-space-1);
    }
    .ot-template-compare-host .cm-mergeView {
      max-height: 32rem;
      overflow: auto;
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--mat-sys-corner-extra-small);
      background: var(--mat-sys-surface-container-lowest);
      color: var(--mat-sys-on-surface);
      font-size: 0.8125rem;
    }
    .ot-template-compare-host .cm-changedLine {
      background: color-mix(in srgb, var(--mat-sys-tertiary) 14%, transparent) !important;
    }
    .ot-template-compare-host .cm-changedText {
      background: color-mix(in srgb, var(--mat-sys-tertiary) 35%, transparent) !important;
    }
  `,
  template: `
    <div class="ot-template-compare-labels">
      <span>{{ ownLabel() }}</span><span>{{ shippedLabel() }}</span>
    </div>
    <div #host class="ot-template-compare-host" data-testid="template-compare"></div>
  `,
})
export class TemplateCompare {
  readonly own = input.required<string>();
  readonly shipped = input.required<string>();
  readonly ownLabel = input('');
  readonly shippedLabel = input('');

  private readonly host = viewChild.required<ElementRef<HTMLElement>>('host');
  private destroyView: (() => void) | null = null;
  private destroyed = false;

  constructor() {
    inject(DestroyRef).onDestroy(() => {
      this.destroyed = true;
      this.destroyView?.();
    });
    effect(() => {
      const own = this.own();
      const shipped = this.shipped();
      void this.show(own, shipped);
    });
  }

  private async show(own: string, shipped: string): Promise<void> {
    const { createMergeView } = await import('./codemirror-merge');
    if (this.destroyed) {
      return;
    }
    this.destroyView?.();
    this.host().nativeElement.replaceChildren();
    this.destroyView = createMergeView(this.host().nativeElement, own, shipped);
  }
}
