import { ChangeDetectionStrategy, Component, computed, effect, inject, input } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { MatTooltip } from '@angular/material/tooltip';

import { StatusDomain, StatusTone, toneOf } from './status-tones';

/**
 * A status as a small chip (requirement 191, decision 557): text in one of five tones, optionally with an icon, never
 * a grey outline that looks disabled. The tone comes from the status value (`value`, optionally with its `domain`) or
 * is given (`tone`) for states that are no API value, e.g. "No lease".
 *
 * With a `hint` (requirement 221, decision 633) the chip explains its status: as tooltip on hover and on a tap, and as
 * `aria-description` for screen readers. It does not become a tab stop – a status in every row would add one stop per
 * row.
 *
 * ```html
 * <ot-status [value]="lease.status" [hint]="t('leases.statusHints.' + lease.status)">
 *   {{ t('leases.statuses.' + lease.status) }}
 * </ot-status>
 * <ot-status tone="warning" icon="schedule">{{ t('units.subsidyEnd.pending') }}</ot-status>
 * ```
 */
@Component({
  selector: 'ot-status',
  imports: [MatIconModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  hostDirectives: [MatTooltip],
  host: {
    '[class]': "'tone-' + shownTone()",
    '[attr.aria-description]': 'hint() || null',
    '(pointerdown)': 'pointer = $event.pointerType',
    '(click)': 'tap($event)',
  },
  template: `
    @if (icon()) {
      <mat-icon aria-hidden="true">{{ icon() }}</mat-icon>
    }
    <span class="text"><ng-content /></span>
  `,
  styles: `
    :host {
      display: inline-flex;
      align-items: center;
      gap: var(--ot-space-1);
      padding: 0.125rem var(--ot-space-2);
      border-radius: var(--mat-sys-corner-small);
      font: var(--mat-sys-label-medium);
      white-space: nowrap;
      vertical-align: middle;
    }
    mat-icon {
      width: 1rem;
      height: 1rem;
      font-size: 1rem;
    }
    :host(.tone-neutral) {
      background: var(--mat-sys-surface-container-high);
      color: var(--mat-sys-on-surface-variant);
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
export class Status {
  /** A status value of the API; its tone is looked up. */
  readonly value = input<string | null | undefined>();
  /** The area of the value, where it means something else than usual. */
  readonly domain = input<StatusDomain>();
  /** A given tone instead of a value. */
  readonly tone = input<StatusTone>();
  readonly icon = input<string>();
  /** What the status means (`<area>.statusHints.<value>`); shown as tooltip and read by screen readers. */
  readonly hint = input<string | null | undefined>();

  protected readonly shownTone = computed(() => this.tone() ?? toneOf(this.value(), this.domain()));
  protected pointer = '';
  private readonly tooltip = inject(MatTooltip);

  constructor() {
    effect(() => {
      this.tooltip.message = this.hint() ?? '';
    });
  }

  /** Touch screens have no hover: a tap shows the explanation instead of opening the row behind the chip. */
  protected tap(event: Event): void {
    if (this.pointer === 'touch' && this.hint()) {
      event.stopPropagation();
      event.preventDefault();
      this.tooltip.toggle();
    }
  }
}
