import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective } from '@jsverse/transloco';

import { Thumbnail } from './thumbnail';

/** A picture of a group as the comparison needs it. */
export interface ComparePicture {
  readonly documentId: number;
  readonly caption?: string;
  readonly fileName?: string;
  readonly phase?: string;
}

export interface PictureCompareData {
  readonly title: string;
  readonly pictures: readonly ComparePicture[];
}

/** Before and after side by side (requirement 095); on phones one above the other. */
@Component({
  selector: 'ot-picture-compare-dialog',
  imports: [
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatSelectModule,
    Thumbnail,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ t('pictureGroups.compare.title', { group: data.title }) }}</h2>
      <mat-dialog-content>
        <div class="sides" data-testid="picture-compare">
          @for (side of sides; track side.phase) {
            <figure>
              <mat-form-field subscriptSizing="dynamic">
                <mat-label>{{ t('pictureGroups.phases.' + side.phase) }}</mat-label>
                <mat-select
                  [value]="side.chosen()"
                  (valueChange)="side.chosen.set($event)"
                  [attr.data-testid]="'picture-compare-' + side.phase"
                >
                  @for (p of side.options(); track p.documentId) {
                    <mat-option [value]="p.documentId">{{
                      p.caption || p.fileName || '#' + p.documentId
                    }}</mat-option>
                  }
                </mat-select>
              </mat-form-field>
              @if (side.chosen(); as id) {
                <ot-thumbnail
                  class="picture"
                  [documentId]="id"
                  [alt]="t('pictureGroups.phases.' + side.phase)"
                />
              }
            </figure>
          }
        </div>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button matButton type="button" mat-dialog-close>{{ t('dispatches.close') }}</button>
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    @use 'breakpoints' as bp;
    .sides {
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: var(--ot-space-4);
    }
    figure {
      margin: 0;
      display: flex;
      flex-direction: column;
      gap: var(--ot-space-2);
    }
    .picture {
      width: 100%;
      aspect-ratio: 4 / 3;
    }
    @include bp.phone {
      .sides {
        grid-template-columns: 1fr;
      }
    }
  `,
})
export class PictureCompareDialog {
  protected readonly data = inject<PictureCompareData>(MAT_DIALOG_DATA);

  private side(phase: 'BEFORE' | 'AFTER') {
    const options = computed(() => this.data.pictures.filter((p) => p.phase === phase));
    const chosen = signal<number | null>(
      phase === 'BEFORE'
        ? (options()[0]?.documentId ?? null)
        : (options().at(-1)?.documentId ?? null),
    );
    return { phase, options, chosen };
  }

  protected readonly sides = [this.side('BEFORE'), this.side('AFTER')];
}

/** Whether a group has a picture before and one after: then it can be compared. */
export function comparable(pictures: readonly ComparePicture[]): boolean {
  return pictures.some((p) => p.phase === 'BEFORE') && pictures.some((p) => p.phase === 'AFTER');
}
