import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';

import { HelpLink } from '../../help/help-link';

/** The legal system of a property, from the country of its address (requirement 064). */
export type Jurisdiction = 'DE' | 'AT' | 'CH' | 'OTHER';

/** The jurisdiction of a country code, as the backend derives it. */
export function jurisdictionOf(countryCode: string | null | undefined): Jurisdiction {
  switch ((countryCode ?? '').trim().toUpperCase()) {
    case 'DE':
      return 'DE';
    case 'AT':
      return 'AT';
    case 'CH':
      return 'CH';
    default:
      return 'OTHER';
  }
}

/** Whether the German legal automatics apply; only Germany is implemented (decision 195). */
export function germanLaw(jurisdiction: Jurisdiction | null | undefined): boolean {
  return (jurisdiction ?? 'DE') === 'DE';
}

/**
 * A text refers to German law (§) while the property is outside Germany (decision 202): letters, serial letters and
 * circulars warn before sending; sending stays possible (requirement 217).
 */
export function germanLegalText(
  jurisdiction: Jurisdiction | null | undefined,
  text: string | null | undefined,
): boolean {
  return jurisdiction != null && !germanLaw(jurisdiction) && (text ?? '').includes('§');
}

/**
 * The jurisdiction of a property: a chip in the header (Germany or "Austria – framework") and, outside Germany, a
 * hint that legal rules are not checked (decision 206).
 */
@Component({
  selector: 'ot-jurisdiction',
  imports: [HelpLink, MatIconModule, TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      @if (mode() === 'chip') {
        <span
          class="chip"
          [class.framework]="framework()"
          [attr.data-testid]="'jurisdiction-' + jurisdiction()"
          >{{ t('jurisdictions.chip.' + jurisdiction()) }}</span
        >
      }
      @if (framework() && (mode() === 'hint' || mode() === 'chip')) {
        <p class="hint" data-testid="jurisdiction-hint">
          <mat-icon>gavel</mat-icon>
          <span>{{ t('jurisdictions.hint.' + jurisdiction()) }}</span>
          <ot-help-link chapter="jurisdictions" anchor="framework" />
        </p>
      }
    </ng-container>
  `,
  styles: `
    :host {
      display: contents;
    }
    .chip {
      display: inline-flex;
      align-items: center;
      padding: 0.125rem 0.625rem;
      border-radius: 1rem;
      font: var(--mat-sys-label-medium);
      background: var(--mat-sys-surface-container-high);
      color: var(--mat-sys-on-surface-variant);
    }
    .chip.framework {
      background: var(--mat-sys-tertiary-container);
      color: var(--mat-sys-on-tertiary-container);
    }
    .hint {
      flex-basis: 100%;
      display: flex;
      align-items: center;
      gap: var(--ot-space-2);
      margin: var(--ot-space-1) 0 var(--ot-space-2);
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-medium);
    }
  `,
})
export class JurisdictionInfo {
  readonly jurisdiction = input.required<Jurisdiction>();
  /** "chip": the chip (and the hint outside Germany); "hint": only the hint outside Germany. */
  readonly mode = input<'chip' | 'hint'>('chip');
  protected readonly framework = computed(() => !germanLaw(this.jurisdiction()));
}
