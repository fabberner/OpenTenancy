import { CdkDrag, CdkDragDrop, CdkDropList, CdkDropListGroup } from '@angular/cdk/drag-drop';
import { LiveAnnouncer } from '@angular/cdk/a11y';
import { NgTemplateOutlet } from '@angular/common';
import {
  ChangeDetectionStrategy,
  Component,
  TemplateRef,
  contentChild,
  inject,
  input,
  output,
  signal,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatMenuModule } from '@angular/material/menu';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

/** A column of the board with the cards shown and the number of all cards in it. */
export interface BoardColumn<T> {
  readonly key: string;
  readonly label: string;
  readonly items: readonly T[];
  readonly total: number;
  readonly loading?: boolean;
}

/** A card was moved to another column; the page stores it and reloads the board. */
export interface BoardMove<T> {
  readonly item: T;
  readonly from: string;
  readonly to: string;
}

/**
 * Columns of cards that can be moved by drag and drop or, on touch screens and with the keyboard, with the menu
 * "Move to" of each card (requirement 094). The page decides which moves are allowed and stores them; a screen
 * reader hears the result. Cards are rendered by the page's template (`<ng-template let-item>`).
 */
@Component({
  selector: 'ot-kanban-board',
  imports: [
    MatTooltipModule,
    CdkDrag,
    CdkDropList,
    CdkDropListGroup,
    MatButtonModule,
    MatIconModule,
    MatMenuModule,
    MatProgressBarModule,
    NgTemplateOutlet,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <div class="board" cdkDropListGroup [attr.data-testid]="testId()">
        @for (column of columns(); track column.key) {
          <section
            class="column"
            [attr.aria-label]="column.label"
            [attr.data-testid]="testId() + '-' + column.key"
          >
            <header>
              <h2>{{ column.label }}</h2>
              <span class="count" [attr.data-testid]="testId() + '-count-' + column.key">{{
                column.total
              }}</span>
            </header>
            <!-- The bar has its own space, so cards do not move while a column reloads. -->
            <div class="loading">
              @if (column.loading) {
                <mat-progress-bar mode="indeterminate" />
              }
            </div>
            <ul
              class="cards"
              cdkDropList
              [id]="testId() + '-list-' + column.key"
              [cdkDropListData]="column.key"
              [cdkDropListEnterPredicate]="enterPredicate"
              [cdkDropListDisabled]="!canMove()"
              (cdkDropListDropped)="dropped($event)"
            >
              @for (item of column.items; track idOf()(item)) {
                <li
                  class="card"
                  cdkDrag
                  [cdkDragData]="{ item, from: column.key }"
                  [cdkDragDisabled]="!canMove()"
                  [attr.data-testid]="testId() + '-card-' + idOf()(item)"
                  (cdkDragStarted)="dragging.set({ item, from: column.key })"
                  (cdkDragEnded)="dragging.set(null)"
                >
                  <div class="content">
                    <ng-container
                      *ngTemplateOutlet="card(); context: { $implicit: item, column: column.key }"
                    />
                  </div>
                  @if (canMove()) {
                    <button
                      matIconButton
                      type="button"
                      class="move"
                      [matMenuTriggerFor]="moveMenu"
                      [attr.aria-label]="t('board.moveTo')"
                      [matTooltip]="t('board.moveTo')"
                      [attr.data-testid]="testId() + '-move-' + idOf()(item)"
                    >
                      <mat-icon>more_vert</mat-icon>
                    </button>
                    <mat-menu #moveMenu="matMenu">
                      @for (target of columns(); track target.key) {
                        @if (target.key !== column.key) {
                          <button
                            mat-menu-item
                            type="button"
                            [disabled]="!allowed()(item, column.key, target.key)"
                            disabledInteractive
                            [matTooltip]="
                              allowed()(item, column.key, target.key)
                                ? ''
                                : t('board.notPossibleFrom', { column: column.label })
                            "
                            [attr.data-testid]="
                              testId() + '-move-' + idOf()(item) + '-' + target.key
                            "
                            (click)="move(item, column.key, target.key)"
                          >
                            {{ t('board.moveToColumn', { column: target.label }) }}
                          </button>
                        }
                      }
                    </mat-menu>
                  }
                </li>
              }
              @if (column.items.length === 0 && !column.loading) {
                <li class="empty">{{ t('board.empty') }}</li>
              }
            </ul>
            @if (column.items.length < column.total) {
              <p class="more">
                {{ t('board.more', { count: column.total - column.items.length }) }}
              </p>
            }
          </section>
        }
      </div>
    </ng-container>
  `,
  styles: `
    @use 'breakpoints' as bp;
    .board {
      display: grid;
      grid-template-columns: repeat(4, minmax(12rem, 1fr));
      gap: var(--ot-space-4);
      overflow-x: auto;
      padding-bottom: var(--ot-space-2);
    }
    .column {
      display: flex;
      flex-direction: column;
      min-width: 12rem;
      border-radius: 0.75rem;
      background: var(--mat-sys-surface-container);
      padding: var(--ot-space-2);
    }
    header {
      display: flex;
      align-items: center;
      justify-content: space-between;
      padding: var(--ot-space-1) var(--ot-space-2);
    }
    h2 {
      margin: 0;
      font: var(--mat-sys-title-small);
    }
    .loading {
      height: 4px;
    }
    .count {
      font: var(--mat-sys-label-large);
      color: var(--mat-sys-on-surface-variant);
    }
    .cards {
      list-style: none;
      margin: 0;
      padding: var(--ot-space-1) 0;
      min-height: 4rem;
      flex: 1;
      display: flex;
      flex-direction: column;
      gap: var(--ot-space-2);
    }
    .card {
      display: flex;
      gap: var(--ot-space-1);
      align-items: flex-start;
      padding: var(--ot-space-2) var(--ot-space-1) var(--ot-space-2) var(--ot-space-3);
      border-radius: 0.5rem;
      background: var(--mat-sys-surface);
      border: 1px solid var(--mat-sys-outline-variant);
      cursor: grab;
    }
    .card .content {
      flex: 1;
      min-width: 0;
    }
    .move {
      margin: -0.25rem 0;
    }
    .cdk-drag-preview {
      box-shadow: var(--mat-sys-level3);
    }
    .cdk-drag-placeholder {
      opacity: 0.4;
    }
    .cdk-drop-list-receiving {
      outline: 2px dashed var(--mat-sys-primary);
      outline-offset: 2px;
      border-radius: 0.5rem;
    }
    .empty,
    .more {
      padding: var(--ot-space-2);
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
    }
    @include bp.phone {
      .board {
        grid-template-columns: repeat(4, 85vw);
        scroll-snap-type: x mandatory;
      }
      .column {
        scroll-snap-align: start;
      }
    }
  `,
})
export class KanbanBoard<T> {
  private readonly announcer = inject(LiveAnnouncer);
  private readonly transloco = inject(TranslocoService);

  readonly columns = input.required<readonly BoardColumn<T>[]>();
  readonly idOf = input.required<(item: T) => number | string>();
  /** Whether the card may move from one column to the other (e.g. the ticket transitions). */
  readonly allowed = input<(item: T, from: string, to: string) => boolean>(() => true);
  readonly canMove = input(true);
  readonly testId = input('board');
  readonly moved = output<BoardMove<T>>();

  protected readonly card = contentChild.required<TemplateRef<unknown>>(TemplateRef);
  protected readonly dragging = signal<{ item: T; from: string } | null>(null);

  /** While dragging, columns the card may not move to do not take it. */
  protected readonly enterPredicate = (_: CdkDrag, drop: CdkDropList<string>): boolean => {
    const current = this.dragging();
    return (
      !current ||
      drop.data === current.from ||
      this.allowed()(current.item, current.from, drop.data)
    );
  };

  protected dropped(event: CdkDragDrop<string, string, { item: T; from: string }>): void {
    const { item, from } = event.item.data;
    const to = event.container.data;
    if (from !== to) {
      this.move(item, from, to);
    }
  }

  protected move(item: T, from: string, to: string): void {
    if (!this.allowed()(item, from, to)) {
      return;
    }
    const column = this.columns().find((c) => c.key === to)?.label ?? to;
    void this.announcer.announce(this.transloco.translate('board.moved', { column }));
    this.moved.emit({ item, from, to });
  }
}
