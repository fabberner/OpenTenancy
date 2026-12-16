import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { RouterLink, RouterLinkActive } from '@angular/router';
import { TranslocoDirective } from '@jsverse/transloco';

import { AREAS, AreaKey } from '../navigation';

/**
 * The pages of a navigation entry that combines several (decision 541) as one tab bar at the top of each of their list
 * pages, e.g. "Communication" with inbox, correspondence and dispatches. The pages keep their addresses; the bar
 * scrolls on phones. Same look as the accounting tabs.
 */
@Component({
  selector: 'ot-area-tabs',
  imports: [MatIconModule, RouterLink, RouterLinkActive, TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <nav
      class="bar"
      [attr.aria-label]="t('nav.' + area())"
      [attr.data-testid]="'area-tabs-' + area()"
      *transloco="let t"
    >
      @for (tab of tabs(); track tab.path) {
        <a
          class="tab"
          [routerLink]="'/' + tab.path"
          routerLinkActive="active"
          ariaCurrentWhenActive="page"
          [routerLinkActiveOptions]="{ exact: true }"
          [attr.data-testid]="'area-tab-' + tab.path"
        >
          <mat-icon aria-hidden="true">{{ tab.icon }}</mat-icon>{{ t('nav.' + tab.path) }}
        </a>
      }
    </nav>
  `,
  styles: `
    @use 'breakpoints' as bp;
    :host {
      display: block;
      margin-bottom: var(--ot-space-4);
      border-bottom: 1px solid var(--mat-sys-outline-variant);
    }
    .bar {
      display: flex;
      flex-wrap: wrap;
    }
    .tab {
      display: inline-flex;
      align-items: center;
      gap: var(--ot-space-2);
      min-height: 48px;
      padding: 0 var(--ot-space-4);
      border-bottom: 3px solid transparent;
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-title-small);
      text-decoration: none;
      white-space: nowrap;
    }
    .tab:hover {
      background: var(--mat-sys-surface-container-high);
    }
    .tab:focus-visible {
      outline: 2px solid var(--mat-sys-primary);
      outline-offset: -2px;
    }
    .tab.active {
      color: var(--mat-sys-primary);
      border-bottom-color: var(--mat-sys-primary);
    }
    .tab mat-icon {
      font-size: 20px;
      width: 20px;
      height: 20px;
    }
    @include bp.phone {
      .bar {
        flex-wrap: nowrap;
        overflow-x: auto;
      }
    }
  `,
})
export class AreaTabs {
  readonly area = input.required<AreaKey>();
  protected readonly tabs = computed(() => AREAS[this.area()]);
}
