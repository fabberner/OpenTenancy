import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { MatCardModule } from '@angular/material/card';
import { SectionHeader } from './section-header';

/**
 * A card of facts on an overview (requirement 133): the title inside the card in one style, actions next to it
 * (`[infoCardActions]`), the content below – usually a `<dl class="facts">`, whose label column has the same width in
 * every card of the page, so the values line up.
 */
@Component({
  selector: 'ot-info-card',
  imports: [SectionHeader, MatCardModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <mat-card appearance="outlined">
      @if (title()) {
        <ot-section-header>
          <h2>{{ title() }}</h2>
          <ng-content select="[infoCardActions]" />
        </ot-section-header>
      }
      <mat-card-content>
        <ng-content />
      </mat-card-content>
    </mat-card>
  `,
  styles: `
    :host {
      display: block;
    }
    mat-card {
      height: 100%;
    }
    /* The title row keeps the inner spacing of the card (lost with the section header of requirement 190). */
    ot-section-header {
      margin: 0;
      padding: var(--ot-space-4) var(--ot-space-4) 0;
    }
    h2 {
      margin: 0;
      font: var(--mat-sys-title-medium);
      font-weight: 500;
    }
    mat-card-content {
      padding-top: var(--ot-space-3);
    }
  `,
})
export class InfoCard {
  readonly title = input<string>();
}
