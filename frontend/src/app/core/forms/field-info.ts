import { ChangeDetectionStrategy, Component, input, viewChild } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatTooltip, MatTooltipModule } from '@angular/material/tooltip';

/**
 * The full explanation of a field behind an info button (requirement 110, decision 330): the hint below the field
 * stays short. The tooltip opens on hover, on keyboard focus and – unlike Material's long press – on a tap; screen
 * readers read the text as the description of the button. Used as `matSuffix` or next to a checkbox.
 */
@Component({
  selector: 'ot-field-info',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [MatButtonModule, MatIconModule, MatTooltipModule],
  styles: `
    :host {
      display: inline-flex;
    }
    button {
      color: var(--mat-sys-primary);
    }
  `,
  template: `
    <button
      matIconButton
      type="button"
      [matTooltip]="text()"
      matTooltipClass="ot-field-info-tooltip"
      [attr.aria-label]="label()"
      data-testid="field-info"
      (click)="toggle($event)"
    >
      <mat-icon>info</mat-icon>
    </button>
  `,
})
export class FieldInfo {
  /** The full explanation. */
  readonly text = input.required<string>();
  /** The name of the button for screen readers, e.g. "More about Accounting start". */
  readonly label = input.required<string>();

  private readonly tooltip = viewChild.required(MatTooltip);

  /** A tap or click shows the text (touch devices have no hover); the field keeps no focus change. */
  protected toggle(event: Event): void {
    event.stopPropagation();
    event.preventDefault();
    this.tooltip().toggle();
  }
}
