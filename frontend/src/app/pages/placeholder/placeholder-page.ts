import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { TranslocoDirective } from '@jsverse/transloco';

/** Temporary page for areas that are not implemented yet. */
@Component({
  selector: 'ot-placeholder-page',
  imports: [TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <h1>{{ t(titleKey()) }}</h1>
      <p>{{ t('placeholder.notYetAvailable') }}</p>
    </ng-container>
  `,
})
export class PlaceholderPage {
  /** Bound from route data via withComponentInputBinding(). */
  readonly titleKey = input('nav.home');
}
