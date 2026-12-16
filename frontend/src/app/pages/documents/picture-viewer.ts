import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  computed,
  effect,
  inject,
  signal,
} from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import {
  MAT_DIALOG_DATA,
  MatDialog,
  MatDialogModule,
  MatDialogRef,
} from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatTooltipModule } from '@angular/material/tooltip';
import { RouterLink } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import {
  Api,
  Picture,
  deleteDocument,
  downloadDocument,
  getDocument,
  setCoverPicture,
  updateDocument,
} from '../../api';
import { SelectionLists } from '../../core/contacts/selection-lists.service';
import { confirm } from '../../core/dialog/confirm-dialog';
import { saveFile } from '../../core/files/save-file';
import { formatDateTime } from '../../core/format';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { pictureTypeLabel } from './picture-types';

export interface PictureViewerData {
  readonly propertyId: number;
  readonly pictures: readonly Picture[];
  readonly index: number;
  readonly canEdit: boolean;
}

/**
 * A picture in full size with previous/next (also with the arrow keys), its details and – for own pictures of the
 * property – type, caption, cover and delete (requirement 049). Closes with true when something changed.
 */
@Component({
  selector: 'ot-picture-viewer',
  imports: [
    ReactiveFormsModule,
    RouterLink,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    MatTooltipModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '(keydown)': 'onKey($event)' },
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      @let p = picture();
      <div mat-dialog-title class="title">
        <span class="name">{{ p.caption || p.fileName }}</span>
        <span class="count">{{ index() + 1 }} / {{ data.pictures.length }}</span>
      </div>
      <mat-dialog-content class="content">
        <div class="stage">
          <button
            matIconButton
            type="button"
            class="nav"
            data-testid="picture-previous"
            [disabled]="index() === 0"
            [attr.aria-label]="t('pictures.viewer.previous')"
            [matTooltip]="t('pictures.viewer.previous')"
            (click)="go(-1)"
          >
            <mat-icon>chevron_left</mat-icon>
          </button>
          @if (url(); as src) {
            <img [src]="src" [alt]="p.caption || p.fileName" data-testid="picture-full" />
          } @else {
            <div class="loading" aria-hidden="true"></div>
          }
          <button
            matIconButton
            type="button"
            class="nav"
            data-testid="picture-next"
            [disabled]="index() === data.pictures.length - 1"
            [attr.aria-label]="t('pictures.viewer.next')"
            [matTooltip]="t('pictures.viewer.next')"
            (click)="go(1)"
          >
            <mat-icon>chevron_right</mat-icon>
          </button>
        </div>
        <dl class="facts">
          <dt>{{ t('pictures.fields.type') }}</dt>
          <dd data-testid="picture-type">{{ label(p.pictureType) }}</dd>
          @if (p.unitName) {
            <dt>{{ t('pictures.fields.unit') }}</dt>
            <dd>{{ p.unitName }}</dd>
          }
          <dt>{{ t('pictures.fields.uploaded') }}</dt>
          <dd>
            {{ formatDateTime(p.createdAt, lang) }}{{ p.createdBy ? ' · ' + p.createdBy : '' }}
          </dd>
          @if (p.source === 'HANDOVER' && p.protocolId) {
            <dt>{{ t('pictures.fields.source') }}</dt>
            <dd>
              <a [routerLink]="['/handover-protocols', p.protocolId]" mat-dialog-close>{{
                t('pictures.sources.HANDOVER')
              }}</a>
            </dd>
          }
          @if (p.source === 'TICKET' && p.ticketId) {
            <dt>{{ t('pictures.fields.source') }}</dt>
            <dd>
              <a [routerLink]="['/tickets', p.ticketId]" mat-dialog-close>{{
                p.ticketTitle || t('pictures.sources.TICKET')
              }}</a>
            </dd>
          }
        </dl>
        @if (editable()) {
          <form class="edit" [formGroup]="form" (ngSubmit)="save()">
            <mat-form-field>
              <mat-label>{{ t('pictures.fields.type') }}</mat-label>
              <mat-select formControlName="pictureType" data-testid="picture-edit-type">
                @for (type of types(); track type) {
                  <mat-option [value]="type">{{ label(type) }}</mat-option>
                }
              </mat-select>
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('pictures.fields.caption') }}</mat-label>
              <input
                matInput
                maxlength="200"
                formControlName="caption"
                data-testid="picture-edit-caption"
              />
            </mat-form-field>
            <button
              matButton
              type="submit"
              data-testid="picture-edit-save"
              [disabled]="busy() || form.pristine"
            >
              {{ t('common.save') }}
            </button>
          </form>
        }
      </mat-dialog-content>
      <mat-dialog-actions class="actions">
        <button matButton type="button" data-testid="picture-download" (click)="download()">
          <mat-icon>download</mat-icon>
          {{ t('pictures.viewer.download') }}
        </button>
        @if (editable()) {
          <button
            matButton
            type="button"
            data-testid="picture-cover-property"
            [disabled]="busy()"
            (click)="cover(null)"
          >
            <mat-icon>star</mat-icon>
            {{ t('pictures.viewer.coverProperty') }}
          </button>
          @if (p.unitId) {
            <button
              matButton
              type="button"
              data-testid="picture-cover-unit"
              [disabled]="busy()"
              (click)="cover(p.unitId)"
            >
              <mat-icon>star_half</mat-icon>
              {{ t('pictures.viewer.coverUnit', { unit: p.unitName }) }}
            </button>
          }
          <button
            matButton
            type="button"
            data-testid="picture-delete"
            [disabled]="busy()"
            (click)="remove()"
          >
            <mat-icon>delete</mat-icon>
            {{ t('common.delete') }}
          </button>
        }
        <span class="spacer"></span>
        <button matButton type="button" data-testid="picture-close" (click)="close()">
          {{ t('pictures.viewer.close') }}
        </button>
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .title {
      display: flex;
      gap: var(--ot-space-4);
      align-items: baseline;
    }
    .name {
      flex: 1;
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;
    }
    .count {
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-medium);
    }
    .stage {
      display: flex;
      align-items: center;
      gap: var(--ot-space-1);
    }
    .stage img,
    .loading {
      flex: 1;
      min-width: 0;
      max-height: 65vh;
      object-fit: contain;
    }
    .loading {
      height: 40vh;
      background: var(--mat-sys-surface-container-high);
    }
    .facts {
      display: grid;
      grid-template-columns: max-content 1fr;
      gap: var(--ot-space-1) var(--ot-space-4);
      margin: var(--ot-space-4) 0 0;
    }
    .facts dt {
      color: var(--mat-sys-on-surface-variant);
    }
    .facts dd {
      margin: 0;
    }
    .edit {
      display: flex;
      flex-wrap: wrap;
      gap: var(--ot-space-2);
      align-items: baseline;
      margin-top: var(--ot-space-4);
    }
    .actions {
      flex-wrap: wrap;
    }
    .spacer {
      flex: 1;
    }
  `,
})
export class PictureViewer {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly feedback = inject(SaveFeedback);
  private readonly lists = inject(SelectionLists);
  private readonly transloco = inject(TranslocoService);
  private readonly dialogRef = inject<MatDialogRef<PictureViewer, boolean>>(MatDialogRef);
  protected readonly data = inject<PictureViewerData>(MAT_DIALOG_DATA);

  private readonly pictures = signal<readonly Picture[]>(this.data.pictures);
  protected readonly index = signal(this.data.index);
  protected readonly picture = computed(() => this.pictures()[this.index()]);
  protected readonly editable = computed(
    () => this.data.canEdit && this.picture().source === 'PROPERTY',
  );
  protected readonly url = signal<string | null>(null);
  protected readonly busy = signal(false);
  protected readonly types = () =>
    this.lists.optionsWith('PICTURE_TYPE', this.picture().pictureType);
  protected readonly formatDateTime = formatDateTime;
  protected readonly form = new FormGroup({
    pictureType: new FormControl('', { nonNullable: true }),
    caption: new FormControl('', { nonNullable: true }),
  });
  private changed = false;
  /** The running save, cover or delete: closing waits for it, so its change is reported. */
  private pending: Promise<unknown> = Promise.resolve();

  constructor() {
    // Opened with disableClose, so that closing always reports whether something changed.
    this.dialogRef.backdropClick().subscribe(() => this.close());
    let current: string | null = null;
    inject(DestroyRef).onDestroy(() => current && URL.revokeObjectURL(current));
    effect(() => {
      const p = this.picture();
      this.form.reset({ pictureType: p.pictureType, caption: p.caption ?? '' });
      this.url.set(null);
      void this.api.invoke(downloadDocument, { id: p.id }).then((blob) => {
        if (this.picture().id !== p.id) {
          return;
        }
        if (current) {
          URL.revokeObjectURL(current);
        }
        current = URL.createObjectURL(blob);
        this.url.set(current);
      });
    });
  }

  protected label(type: string): string {
    return pictureTypeLabel(type, (key) => this.transloco.translate(key));
  }

  protected onKey(event: KeyboardEvent): void {
    const target = event.target as HTMLElement | null;
    if (event.key !== 'Escape' && target?.closest('input, textarea, mat-select')) {
      return;
    }
    if (event.key === 'Escape') {
      event.preventDefault();
      this.close();
    } else if (event.key === 'ArrowLeft') {
      this.go(-1);
    } else if (event.key === 'ArrowRight') {
      this.go(1);
    }
  }

  protected go(by: -1 | 1): void {
    const next = this.index() + by;
    if (next >= 0 && next < this.pictures().length) {
      this.index.set(next);
    }
  }

  protected async download(): Promise<void> {
    const p = this.picture();
    saveFile(await this.api.invoke(downloadDocument, { id: p.id }), p.fileName);
  }

  protected async save(): Promise<void> {
    const p = this.picture();
    const v = this.form.getRawValue();
    await this.run(async () => {
      const document = await this.api.invoke(getDocument, { id: p.id });
      const saved = await this.api.invoke(updateDocument, {
        id: p.id,
        body: {
          category: document.category,
          ...(document.description ? { description: document.description } : {}),
          ...(document.retentionUntil ? { retentionUntil: document.retentionUntil } : {}),
          ...(document.validUntil ? { validUntil: document.validUntil } : {}),
          pictureType: v.pictureType,
          ...(v.caption.trim() ? { caption: v.caption.trim() } : {}),
          version: document.version,
        },
      });
      this.replace({
        ...p,
        pictureType: saved.pictureType ?? v.pictureType,
        caption: saved.caption,
        version: saved.version,
      });
    });
  }

  protected async cover(unitId: number | null): Promise<void> {
    const p = this.picture();
    await this.run(() =>
      this.api.invoke(setCoverPicture, {
        id: this.data.propertyId,
        body: { documentId: p.id, ...(unitId === null ? {} : { unitId }) },
      }),
    );
  }

  protected async remove(): Promise<void> {
    const p = this.picture();
    if (
      !(await confirm(this.dialog, {
        titleKey: 'pictures.viewer.deleteTitle',
        messageKey: 'pictures.viewer.deleteMessage',
        confirmKey: 'common.delete',
      }))
    ) {
      return;
    }
    const done = await this.run(() =>
      this.api.invoke(deleteDocument, { id: p.id, version: p.version }),
    );
    if (done) {
      const rest = this.pictures().filter((picture) => picture.id !== p.id);
      if (rest.length === 0) {
        this.close();
        return;
      }
      this.pictures.set(rest);
      this.index.set(Math.min(this.index(), rest.length - 1));
    }
  }

  protected close(): void {
    void this.pending.then(() => this.dialogRef.close(this.changed));
  }

  private replace(picture: Picture): void {
    this.pictures.update((all) => all.map((p) => (p.id === picture.id ? picture : p)));
  }

  private run(action: () => Promise<unknown>): Promise<boolean> {
    const result = this.execute(action);
    this.pending = result;
    return result;
  }

  private async execute(action: () => Promise<unknown>): Promise<boolean> {
    this.busy.set(true);
    try {
      await action();
      this.changed = true;
      this.feedback.saved();
      return true;
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.dialogRef.close(true));
      return false;
    } finally {
      this.busy.set(false);
    }
  }
}
