import { ChangeDetectionStrategy, Component, input, model } from '@angular/core';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatIconModule } from '@angular/material/icon';
import { MatTooltipModule } from '@angular/material/tooltip';

export interface ViewOption {
  readonly value: string;
  readonly icon: string;
  readonly label: string;
  readonly testId?: string;
}

/**
 * Switches between views of the same data (requirement 192, decision 562): table and tiles, list and board, month and
 * week. Always at the right end of the filter row; icon and text, on phones the icon only (the text stays its name).
 */
@Component({
  selector: 'ot-view-switch',
  imports: [MatButtonToggleModule, MatIconModule, MatTooltipModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <mat-button-toggle-group
      hideSingleSelectionIndicator
      [value]="value()"
      (change)="value.set($event.value)"
      [attr.aria-label]="label()"
      [attr.data-testid]="testId()"
    >
      @for (option of options(); track option.value) {
        <mat-button-toggle
          [value]="option.value"
          [attr.data-testid]="option.testId"
          [aria-label]="option.label"
          [matTooltip]="option.label"
        >
          <mat-icon>{{ option.icon }}</mat-icon>
          <span class="text">{{ option.label }}</span>
        </mat-button-toggle>
      }
    </mat-button-toggle-group>
  `,
  styles: `
    @use 'breakpoints' as bp;
    :host {
      display: inline-flex;
      margin-inline-start: auto;
    }
    mat-icon {
      vertical-align: middle;
    }
    .text {
      margin-inline-start: var(--ot-space-1);
    }
    @include bp.phone {
      .text {
        position: absolute;
        width: 1px;
        height: 1px;
        overflow: hidden;
        clip-path: inset(50%);
        white-space: nowrap;
      }
    }
  `,
})
export class ViewSwitch {
  readonly options = input.required<readonly ViewOption[]>();
  readonly value = model.required<string>();
  /** Name of the group for screen readers, e.g. "View". */
  readonly label = input.required<string>();
  readonly testId = input<string>();
}
