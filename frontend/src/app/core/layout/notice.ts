import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';

export type NoticeTone = 'info' | 'warning' | 'error' | 'success';

const ICONS: Readonly<Record<NoticeTone, string>> = {
  info: 'info',
  warning: 'warning',
  error: 'error',
  success: 'check_circle',
};

/**
 * A notice in a page or dialog (requirement 191, decision 558): one sentence (and an optional link or button) with the
 * icon of its tone. Red is only for errors that keep the user from going on; a hint that blocks nothing is info.
 *
 * ```html
 * <ot-notice tone="warning">Energy data are missing …</ot-notice>
 * <ot-notice tone="error" role="alert">{{ t('loadFailed') }}</ot-notice>
 * ```
 */
@Component({
  selector: 'ot-notice',
  imports: [MatIconModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: {
    '[class]': "'tone-' + tone()",
  },
  template: `
    <mat-icon aria-hidden="true">{{ shownIcon() }}</mat-icon>
    <div class="text"><ng-content /></div>
  `,
  styles: `
    :host {
      display: flex;
      align-items: flex-start;
      gap: var(--ot-space-2);
      margin-block: var(--ot-space-2);
      padding: var(--ot-space-2) var(--ot-space-3);
      border-radius: var(--mat-sys-corner-medium);
      font: var(--mat-sys-body-medium);
    }
    mat-icon {
      flex: none;
      width: 1.25rem;
      height: 1.25rem;
      font-size: 1.25rem;
    }
    .text {
      flex: 1 1 auto;
      min-width: 0;
      align-self: center;
    }
    :host(.tone-info) {
      background: var(--mat-sys-primary-container);
      color: var(--mat-sys-on-primary-container);
    }
    :host(.tone-success) {
      background: var(--ot-tone-success-bg);
      color: var(--ot-tone-success-fg);
    }
    :host(.tone-warning) {
      background: var(--ot-tone-warning-bg);
      color: var(--ot-tone-warning-fg);
    }
    :host(.tone-error) {
      background: var(--mat-sys-error-container);
      color: var(--mat-sys-on-error-container);
    }
    @media (forced-colors: active) {
      :host {
        border: 1px solid CanvasText;
      }
    }
  `,
})
export class Notice {
  readonly tone = input<NoticeTone>('info');
  /** Another icon than the one of the tone, e.g. a key for a re-letting step. */
  readonly icon = input<string>();

  protected readonly shownIcon = computed(() => this.icon() ?? ICONS[this.tone()]);
}
