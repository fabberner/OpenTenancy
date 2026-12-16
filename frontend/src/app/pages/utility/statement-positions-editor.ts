import { CdkDrag, CdkDragDrop, CdkDragHandle, CdkDropList } from '@angular/cdk/drag-drop';
import { ChangeDetectionStrategy, Component, input, model } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective } from '@jsverse/transloco';

import { CostTypeResponse } from '../../api';
import { EditablePosition, movePosition, unusedCostTypes } from './statement-positions';

/**
 * The statement positions as a list to reorder by drag and drop, each with its names and cost types
 * (requirement 074). Used for the default in the settings and for the own positions of a property.
 */
@Component({
  selector: 'ot-statement-positions-editor',
  imports: [
    CdkDrag,
    CdkDragHandle,
    CdkDropList,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    MatTooltipModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; read: 'statementPositions'">
      @if (!editable()) {
        <ol class="readonly" data-testid="positions">
          @for (p of positions(); track $index; let i = $index) {
            <li [attr.data-testid]="'position-' + i">
              <strong>{{ p.nameDe }}</strong>
              @if (p.nameEn && p.nameEn !== p.nameDe) {
                <span class="hint"> · {{ p.nameEn }}</span>
              }
              @if (p.costTypeIds.length > 1 || costTypeNames(p) !== p.nameDe) {
                <span class="hint"> – {{ costTypeNames(p) }}</span>
              }
              @if (p.consistent === false) {
                <mat-icon
                  class="warning inline"
                  [matTooltip]="t('inconsistent')"
                  [attr.aria-label]="t('inconsistent')"
                  [attr.data-testid]="'position-inconsistent-' + i"
                  >warning</mat-icon
                >
              }
            </li>
          }
        </ol>
      } @else {
        <div
          class="list"
          cdkDropList
          [cdkDropListDisabled]="!editable()"
          (cdkDropListDropped)="move($event)"
          data-testid="positions"
        >
          @for (p of positions(); track $index; let i = $index) {
            <div class="position" cdkDrag [attr.data-testid]="'position-' + i">
              @if (editable()) {
                <mat-icon cdkDragHandle class="handle" [attr.aria-label]="t('move')"
                  >drag_indicator</mat-icon
                >
              }
              <mat-form-field class="name">
                <mat-label>{{ t('nameDe') }}</mat-label>
                <input
                  matInput
                  [value]="p.nameDe"
                  [readonly]="!editable()"
                  maxlength="200"
                  (input)="rename(i, 'nameDe', $any($event.target).value)"
                  [attr.data-testid]="'position-name-de-' + i"
                />
              </mat-form-field>
              <mat-form-field class="name">
                <mat-label>{{ t('nameEn') }}</mat-label>
                <input
                  matInput
                  [value]="p.nameEn"
                  [readonly]="!editable()"
                  maxlength="200"
                  (input)="rename(i, 'nameEn', $any($event.target).value)"
                  [attr.data-testid]="'position-name-en-' + i"
                />
              </mat-form-field>
              <mat-form-field class="types">
                <mat-label>{{ t('costTypes') }}</mat-label>
                <mat-select
                  multiple
                  [value]="p.costTypeIds"
                  (selectionChange)="assign(i, $event.value)"
                  [attr.data-testid]="'position-cost-types-' + i"
                >
                  @for (c of options(i); track c.id) {
                    <mat-option [value]="c.id" [attr.data-testid]="'position-option-' + c.code">
                      {{ c.name }}
                    </mat-option>
                  }
                </mat-select>
              </mat-form-field>
              @if (p.consistent === false) {
                <mat-icon
                  class="warning"
                  [matTooltip]="t('inconsistent')"
                  [attr.aria-label]="t('inconsistent')"
                  [attr.data-testid]="'position-inconsistent-' + i"
                  >warning</mat-icon
                >
              }
              @if (editable()) {
                <button
                  matIconButton
                  type="button"
                  [attr.aria-label]="t('remove')"
                  [matTooltip]="t('remove')"
                  (click)="remove(i)"
                  [attr.data-testid]="'position-remove-' + i"
                >
                  <mat-icon>delete</mat-icon>
                </button>
              }
            </div>
          }
        </div>
        @if (editable()) {
          <button matButton type="button" (click)="add()" data-testid="position-add">
            <mat-icon>add</mat-icon>
            {{ t('add') }}
          </button>
        }
      }
    </ng-container>
  `,
  styles: `
    .position {
      display: flex;
      flex-wrap: wrap;
      gap: var(--ot-space-2);
      align-items: baseline;
      padding: var(--ot-space-1) 0;
      border-bottom: 1px solid var(--mat-sys-outline-variant);
      background: var(--mat-sys-surface);
    }
    .handle {
      cursor: move;
      align-self: center;
    }
    .name {
      width: min(220px, 100%);
    }
    .types {
      flex: 1;
      min-width: min(260px, 100%);
    }
    .warning {
      color: var(--mat-sys-error);
      align-self: center;
    }
    .warning.inline {
      vertical-align: middle;
      font-size: 18px;
      height: 18px;
      width: 18px;
    }
    .readonly {
      margin: var(--ot-space-2) 0;
      padding-left: var(--ot-space-5);
      line-height: 1.8;
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
    .cdk-drag-preview {
      box-shadow: var(--mat-sys-level3);
    }
    .cdk-drag-placeholder {
      opacity: 0.3;
    }
  `,
})
export class StatementPositionsEditor {
  readonly positions = model.required<EditablePosition[]>();
  readonly costTypes = input.required<readonly CostTypeResponse[]>();
  readonly editable = input(true);

  /** The names of the position's cost types. */
  protected costTypeNames(position: EditablePosition): string {
    return position.costTypeIds
      .map((id) => this.costTypes().find((c) => c.id === id)?.name ?? '')
      .filter(Boolean)
      .join(', ');
  }

  /** The cost types offered for a position: its own and those in no other position. */
  protected options(index: number): readonly CostTypeResponse[] {
    return unusedCostTypes(this.positions(), this.costTypes(), index);
  }

  protected move(event: CdkDragDrop<unknown>): void {
    this.positions.set(movePosition(this.positions(), event.previousIndex, event.currentIndex));
  }

  protected rename(index: number, field: 'nameDe' | 'nameEn', value: string): void {
    this.update(index, { [field]: value });
  }

  protected assign(index: number, costTypeIds: number[]): void {
    this.update(index, { costTypeIds, consistent: undefined });
  }

  protected add(): void {
    this.positions.set([...this.positions(), { nameDe: '', nameEn: '', costTypeIds: [] }]);
  }

  protected remove(index: number): void {
    this.positions.set(this.positions().filter((_, i) => i !== index));
  }

  private update(index: number, change: Partial<EditablePosition>): void {
    this.positions.set(this.positions().map((p, i) => (i === index ? { ...p, ...change } : p)));
  }
}
