import { ChangeDetectionStrategy, Component } from '@angular/core';

/**
 * The title row of a section (requirement 190, decision 556): the first child is the title (with its help link), the
 * others are the actions on the right; the row wraps on narrow screens. The layout is a global style
 * (`ot-section-header` in styles.scss), because it arranges the projected children.
 *
 * ```html
 * <ot-section-header>
 *   <div class="ot-title"><h2>Sales</h2><ot-help-link chapter="ownership" /></div>
 *   <button matButton>…</button>
 * </ot-section-header>
 * ```
 */
@Component({
  selector: 'ot-section-header',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: '<ng-content />',
})
export class SectionHeader {}
