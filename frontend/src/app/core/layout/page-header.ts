import {
  ChangeDetectionStrategy,
  Component,
  ElementRef,
  afterEveryRender,
  inject,
  input,
} from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { Router, RouterLink } from '@angular/router';

import { RecentRecords } from '../search/recent-records';

/** One step of the way back: a page above this one; the last step without link is the current place. */
export interface Crumb {
  readonly label: string;
  /** Router link of the page; none for a step that is no page of its own (e.g. a building). */
  readonly link?: string | readonly (string | number)[];
  readonly testId?: string;
}

/**
 * The head of every detail page (requirement 133): the way back, then picture, title, status and help with the page
 * actions on the right, then the change information. The way back is a breadcrumb when the page has a hierarchy
 * (property › building › unit), otherwise "← <parent page>" with its name – never just "Back".
 *
 * Slots: `[pageHeaderPicture]`, the title line (default content: `<h1>`, help link, status chips),
 * `[pageHeaderActions]` (at most one filled button) and `[pageHeaderInfo]` (change info and history).
 *
 * Actions (requirement 192, decision 561): the filled main action, at most two more text buttons, everything else –
 * and always Archive and Delete – in the page's own "More" menu (an icon button with the test id `page-more`, a tooltip
 * and a `mat-menu`, declared by the page so its items belong to the menu). On phones the text buttons other than the main
 * action show their icon only; their text stays the accessible name.
 */
@Component({
  selector: 'ot-page-header',
  imports: [MatIconModule, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (crumbs().length > 1) {
      <nav class="way-back crumbs" [attr.aria-label]="label()" [attr.data-testid]="testId()">
        @for (crumb of crumbs(); track $index; let last = $last) {
          @if (crumb.link) {
            <a class="record-link" [routerLink]="crumb.link" [attr.data-testid]="crumb.testId">{{
              crumb.label
            }}</a>
          } @else {
            <span [attr.data-testid]="crumb.testId">{{ crumb.label }}</span>
          }
          @if (!last) {
            <mat-icon aria-hidden="true">chevron_right</mat-icon>
          }
        }
      </nav>
    } @else if (crumbs().length === 1) {
      @let parent = crumbs()[0];
      <a
        class="way-back parent record-link"
        [routerLink]="parent.link"
        [attr.data-testid]="parent.testId ?? 'back-to-list'"
      >
        <mat-icon aria-hidden="true">arrow_back</mat-icon>{{ parent.label }}
      </a>
    }
    <div class="title-row">
      <ng-content select="[pageHeaderPicture]" />
      <div class="title">
        <ng-content />
      </div>
      <div class="actions">
        <ng-content select="[pageHeaderActions]" />
      </div>
    </div>
    <ng-content select="[pageHeaderInfo]" />
  `,
  styles: `
    @use 'breakpoints' as bp;
    :host {
      display: block;
      margin-bottom: var(--ot-space-2);
    }
    .way-back {
      display: inline-flex;
      align-items: center;
      gap: var(--ot-space-1);
      min-height: 32px;
      margin-bottom: var(--ot-space-1);
      font: var(--mat-sys-label-large);
    }
    .way-back mat-icon {
      font-size: 1.125rem;
      width: 1.125rem;
      height: 1.125rem;
      color: var(--mat-sys-on-surface-variant);
    }
    .parent mat-icon {
      color: inherit;
    }
    .crumbs {
      flex-wrap: wrap;
    }
    .title-row {
      display: flex;
      align-items: center;
      flex-wrap: wrap;
      gap: var(--ot-space-2) var(--ot-space-4);
    }
    .title {
      display: flex;
      align-items: center;
      flex-wrap: wrap;
      gap: var(--ot-space-2) var(--ot-space-3);
      flex: 1 1 20rem;
      min-width: 0;
    }
    .actions {
      display: flex;
      align-items: center;
      flex-wrap: wrap;
      gap: var(--ot-space-2);
      margin-inline-start: auto;
    }
    .actions:empty {
      display: none;
    }
    /* Only the way back (e.g. portal pages with their own title below). */
    .title-row:has(> .title:empty):has(> .actions:empty) {
      display: none;
    }
    /* Phones: the actions below the title; secondary ones show their icon only (requirement 192). */
    @include bp.phone {
      .actions {
        margin-inline-start: 0;
        flex-basis: 100%;
      }
    }
  `,
})
export class PageHeader {
  /** The way back: one entry for "← parent", several for a breadcrumb. */
  readonly crumbs = input<readonly Crumb[]>([]);
  /** Accessible name of the breadcrumb navigation. */
  readonly label = input('Breadcrumb');
  readonly testId = input<string>();

  constructor() {
    // The record of this page joins "Recently opened" of the search (requirement 141), named by its title.
    const host = inject<ElementRef<HTMLElement>>(ElementRef).nativeElement;
    const router = inject(Router);
    const recent = inject(RecentRecords);
    afterEveryRender({
      read: () => recent.visitedPage(router.url, host.querySelector('h1')?.textContent ?? ''),
    });
  }
}
