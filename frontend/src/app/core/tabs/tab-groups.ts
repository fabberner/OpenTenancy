import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { MatTabsModule } from '@angular/material/tabs';
import { TranslocoDirective } from '@jsverse/transloco';

import { TabState } from './tab-state';

/** A tab of a detail page: its name in the URL (`?tab=`), its icon and the translation key of its label. */
export interface TabEntry {
  readonly name: string;
  readonly icon: string;
  readonly label: string;
}

/** A group of tabs (requirement 123): overview, letting, finances, operation or file. */
export interface TabGroup {
  readonly name: string;
  readonly icon: string;
  readonly label: string;
  readonly tabs: readonly TabEntry[];
}

/** The groups with only the tabs the state shows (permission, status); empty groups are left out. */
export function visibleGroups(groups: readonly TabGroup[], names: readonly string[]): TabGroup[] {
  return groups
    .map((group) => ({ ...group, tabs: group.tabs.filter((tab) => names.includes(tab.name)) }))
    .filter((group) => group.tabs.length > 0);
}

/**
 * The tabs of a detail page in groups (requirement 123, decision 356): a row of at most five groups, and below it the
 * tabs of the open group when it has more than one. The open tab stays in the URL as `?tab=<name>` (requirement 044),
 * so links to a tab keep working. The page puts the content of the open tab inside (`@switch (state.current())`).
 * Every tab keeps its class `<prefix>-tab-<name>`; a group link lists the classes of its tabs in `data-tab-classes`.
 */
@Component({
  selector: 'ot-tab-groups',
  imports: [MatIconModule, MatTabsModule, TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <nav
        mat-tab-nav-bar
        mat-stretch-tabs="false"
        class="groups"
        [tabPanel]="panel"
        [attr.aria-label]="t('tabGroups.groups')"
        [attr.data-testid]="testId()"
      >
        @for (group of visible(); track group.name) {
          <button
            type="button"
            mat-tab-link
            [active]="group.name === activeGroup()?.name"
            [class]="prefix() + '-group-' + group.name"
            [attr.data-testid]="prefix() + '-group-' + group.name"
            [attr.data-tab-classes]="tabClasses(group)"
            (click)="openGroup(group)"
          >
            <mat-icon class="ot-tab-icon">{{ group.icon }}</mat-icon>{{ t(group.label) }}
          </button>
        }
      </nav>
      @if (activeGroup(); as group) {
        @if (group.tabs.length > 1) {
          <!-- Requirement 134: the tabs of the group as segments, so there is only one tab bar. -->
          <div class="segments" role="tablist" [attr.aria-label]="t(group.label)">
            @for (tab of group.tabs; track tab.name) {
              <button
                type="button"
                role="tab"
                [class]="'segment ' + prefix() + '-tab-' + tab.name"
                [attr.aria-selected]="tab.name === state().current()"
                (click)="state().selectName(tab.name)"
              >
                <mat-icon aria-hidden="true">{{
                  tab.name === state().current() ? 'check' : tab.icon
                }}</mat-icon>{{ t(tab.label) }}
              </button>
            }
          </div>
        } @else {
          <!-- A group with one tab: its class stays findable for links, help and tests. -->
          <span
            [class]="prefix() + '-tab-' + group.tabs[0].name"
            aria-selected="true"
            hidden
          ></span>
        }
      }
      <mat-tab-nav-panel #panel class="panel">
        <ng-content />
      </mat-tab-nav-panel>
    </ng-container>
  `,
  styles: `
    :host {
      display: block;
      margin-top: var(--ot-space-2);
    }
    .segments {
      display: inline-flex;
      flex-wrap: wrap;
      margin-top: var(--ot-space-3);
      border: 1px solid var(--mat-sys-outline);
      border-radius: 20px;
      overflow: hidden;
    }
    .segment {
      display: inline-flex;
      align-items: center;
      gap: 6px;
      min-height: 40px;
      padding: 0 var(--ot-space-4);
      border: none;
      border-inline-end: 1px solid var(--mat-sys-outline);
      background: none;
      color: var(--mat-sys-on-surface);
      font: var(--mat-sys-label-large);
      cursor: pointer;
    }
    .segment:last-child {
      border-inline-end: none;
    }
    .segment[aria-selected='true'] {
      background: var(--mat-sys-secondary-container);
      color: var(--mat-sys-on-secondary-container);
    }
    .segment:focus-visible {
      outline: 2px solid var(--mat-sys-primary);
      outline-offset: -2px;
    }
    .segment mat-icon {
      font-size: 18px;
      width: 18px;
      height: 18px;
    }
    .panel {
      display: block;
      padding-top: var(--ot-space-4);
    }
  `,
})
export class TabGroups {
  readonly state = input.required<TabState>();
  readonly groups = input.required<readonly TabGroup[]>();
  /** Class prefix of the page, e.g. `property` for `property-tab-meters`. */
  readonly prefix = input.required<string>();
  readonly testId = input<string>();

  protected readonly visible = computed(() => visibleGroups(this.groups(), this.state().names()));
  protected readonly activeGroup = computed(() => {
    const current = this.state().current();
    return this.visible().find((group) => group.tabs.some((tab) => tab.name === current));
  });

  protected tabClasses(group: TabGroup): string {
    return group.tabs.map((tab) => `${this.prefix()}-tab-${tab.name}`).join(' ');
  }

  protected openGroup(group: TabGroup): void {
    if (group.name !== this.activeGroup()?.name) {
      this.state().selectName(group.tabs[0].name);
    }
  }
}
