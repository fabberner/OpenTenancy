import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';

/**
 * A section without content (requirement 133): icon, one sentence and – if the user may fill the section – the button
 * that does it (projected), e.g. "No sales recorded." with "Record sale".
 */
@Component({
  selector: 'ot-empty-state',
  imports: [MatIconModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <mat-icon aria-hidden="true">{{ icon() }}</mat-icon>
    <p>{{ text() }}</p>
    <ng-content />
  `,
  styles: `
    :host {
      display: flex;
      align-items: center;
      flex-wrap: wrap;
      gap: var(--ot-space-2) var(--ot-space-3);
      padding: var(--ot-space-3) var(--ot-space-4);
      border: 1px dashed var(--mat-sys-outline-variant);
      border-radius: 12px;
      color: var(--mat-sys-on-surface-variant);
    }
    p {
      margin: 0;
      flex: 1 1 12rem;
    }
    mat-icon {
      flex: none;
    }
  `,
})
export class EmptyState {
  readonly icon = input('inbox');
  readonly text = input.required<string>();
}
