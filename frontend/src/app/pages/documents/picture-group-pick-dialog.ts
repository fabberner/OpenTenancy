import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective } from '@jsverse/transloco';

import { Api, Picture, PictureGroupResponse, assignGroupPictures } from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { Thumbnail } from './thumbnail';
import { EmptyState } from '../../core/layout/empty-state';

export type PicturePhase = 'BEFORE' | 'DURING' | 'AFTER';
export const PICTURE_PHASES: readonly PicturePhase[] = ['BEFORE', 'DURING', 'AFTER'];

export interface PictureGroupPickData {
  readonly group: PictureGroupResponse;
  /** The own pictures that may go into the group (of its unit, or of the property and its units). */
  readonly pictures: readonly Picture[];
}

/**
 * Chooses pictures for a group with their phase (requirement 095). Pictures of another group are marked; choosing
 * them moves them into this group.
 */
@Component({
  selector: 'ot-picture-group-pick-dialog',
  imports: [
    EmptyState,
    MatButtonModule,
    MatCheckboxModule,
    MatDialogModule,
    MatFormFieldModule,
    MatSelectModule,
    Thumbnail,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ t('pictureGroups.pick.title', { group: data.group.title }) }}</h2>
      <mat-dialog-content>
        <div class="phase">
          <mat-form-field subscriptSizing="dynamic">
            <mat-label>{{ t('pictureGroups.fields.phase') }}</mat-label>
            <mat-select
              [value]="phase()"
              (valueChange)="phase.set($event)"
              data-testid="picture-pick-phase"
            >
              <mat-option [value]="null">{{ t('pictureGroups.phases.NONE') }}</mat-option>
              @for (p of phases; track p) {
                <mat-option [value]="p" [attr.data-testid]="'picture-pick-phase-' + p">{{
                  t('pictureGroups.phases.' + p)
                }}</mat-option>
              }
            </mat-select>
          </mat-form-field>
          <span class="hint">{{ t('pictureGroups.pick.phaseHint') }}</span>
        </div>
        @if (data.pictures.length === 0) {
          <ot-empty-state [text]="t('pictureGroups.pick.none')" />
        }
        <ul class="grid">
          @for (p of data.pictures; track p.id) {
            <li>
              <mat-checkbox
                [checked]="chosen().has(p.id)"
                (change)="toggle(p.id, $event.checked)"
                [attr.data-testid]="'picture-pick-' + p.id"
              >
                <ot-thumbnail class="thumb" [documentId]="p.id" [alt]="p.caption || p.fileName" />
                <span class="name">{{ p.caption || p.fileName }}</span>
                @if (p.groupId && p.groupId !== data.group.id) {
                  <span class="other">{{ t('pictureGroups.pick.inOther') }}</span>
                }
              </mat-checkbox>
            </li>
          }
        </ul>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
        <button
          matButton="filled"
          type="button"
          [disabled]="chosen().size === 0 || saving()"
          data-testid="picture-pick-save"
          (click)="save()"
        >
          {{ t('pictureGroups.pick.add', { count: chosen().size }) }}
        </button>
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .phase {
      display: flex;
      flex-wrap: wrap;
      gap: var(--ot-space-2) var(--ot-space-4);
      align-items: center;
      margin-bottom: var(--ot-space-4);
    }
    .grid {
      list-style: none;
      margin: 0;
      padding: 0;
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(9rem, 1fr));
      gap: var(--ot-space-3);
    }
    .thumb {
      display: block;
      width: 8rem;
      aspect-ratio: 4 / 3;
    }
    .name,
    .other {
      display: block;
      max-width: 8rem;
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;
      font: var(--mat-sys-body-small);
    }
    .other,
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class PictureGroupPickDialog {
  private readonly api = inject(Api);
  private readonly dialogRef = inject(MatDialogRef<PictureGroupPickDialog, boolean>);
  private readonly feedback = inject(SaveFeedback);
  protected readonly data = inject<PictureGroupPickData>(MAT_DIALOG_DATA);
  protected readonly phases = PICTURE_PHASES;
  protected readonly phase = signal<PicturePhase | null>(null);
  protected readonly chosen = signal<ReadonlySet<number>>(new Set());
  protected readonly saving = signal(false);

  protected toggle(id: number, checked: boolean): void {
    const next = new Set(this.chosen());
    if (checked) {
      next.add(id);
    } else {
      next.delete(id);
    }
    this.chosen.set(next);
  }

  protected async save(): Promise<void> {
    this.saving.set(true);
    const phase = this.phase();
    try {
      await this.api.invoke(assignGroupPictures, {
        id: this.data.group.id,
        body: {
          pictures: [...this.chosen()].map((documentId) => ({
            documentId,
            ...(phase ? { phase } : {}),
          })),
        },
      });
      this.feedback.saved();
      this.dialogRef.close(true);
    } catch (error) {
      this.feedback.failed(error, undefined, () => undefined);
    } finally {
      this.saving.set(false);
    }
  }
}
