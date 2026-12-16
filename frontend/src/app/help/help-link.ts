import { ChangeDetectionStrategy, Component, computed, inject, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective } from '@jsverse/transloco';

import { SessionService } from '../core/auth/session.service';
import { helpBasePath } from './help-chapters';

/**
 * "?" button in a page header that opens the matching help section (decision 118):
 * `<ot-help-link chapter="leases" anchor="deposit" />`. `help-content.spec.ts` checks that chapter and anchor
 * exist, so keep both attributes as plain strings. The tours of the pages start from the help page only
 * (requirement 140, decision 370).
 */
@Component({
  selector: 'ot-help-link',
  imports: [RouterLink, MatButtonModule, MatIconModule, MatTooltipModule, TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <a
      matIconButton
      class="help-link"
      *transloco="let t"
      [routerLink]="link()"
      [fragment]="anchor()"
      [matTooltip]="t('help.open')"
      [attr.aria-label]="t('help.open')"
      [attr.data-testid]="'help-link-' + chapter()"
    >
      <mat-icon>help</mat-icon>
    </a>
  `,
  styles: `
    :host {
      display: inline-flex;
    }

    @media print {
      :host {
        display: none;
      }
    }
  `,
})
export class HelpLink {
  private readonly session = inject(SessionService);

  readonly chapter = input.required<string>();
  readonly anchor = input<string>();

  protected readonly link = computed(() => [
    helpBasePath(this.session.kind() === 'portal' ? 'portal' : 'staff'),
    this.chapter(),
  ]);
}
