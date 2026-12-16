import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import { Api, uploadPropertyDocument } from '../../api';
import { SelectionLists } from '../../core/contacts/selection-lists.service';
import { problemOf } from '../../core/forms/problem';
import { MAX_DOCUMENT_BYTES } from './document-files';
import { pictureTypeLabel } from './picture-types';

export interface PictureUploadData {
  readonly propertyId: number;
  readonly files: readonly File[];
  readonly units: readonly { readonly id: number; readonly name: string }[];
  readonly unitId: number | null;
}

/** mat-select shows no text for null, so "whole property" has a value of its own. */
const WHOLE_PROPERTY = 0;

type FileState = 'waiting' | 'uploading' | 'done' | 'failed';

interface FileEntry {
  readonly file: File;
  readonly state: FileState;
  readonly error?: string;
}

/**
 * Stores several pictures at once (requirement 049): one type, unit and caption for all; each file is uploaded on
 * its own, so a broken one does not stop the others.
 */
@Component({
  selector: 'ot-picture-upload-dialog',
  imports: [
    ReactiveFormsModule,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatProgressBarModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ t('pictures.upload.title', { count: entries().length }) }}</h2>
      <form [formGroup]="form" (ngSubmit)="upload()">
        <mat-dialog-content class="content">
          <mat-form-field>
            <mat-label>{{ t('pictures.fields.type') }}</mat-label>
            <mat-select formControlName="pictureType" data-testid="picture-upload-type">
              @for (type of types(); track type) {
                <mat-option [value]="type" [attr.data-testid]="'picture-upload-type-' + type">
                  {{ label(type) }}
                </mat-option>
              }
            </mat-select>
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('pictures.fields.unit') }}</mat-label>
            <mat-select formControlName="unitId" data-testid="picture-upload-unit">
              <mat-option [value]="WHOLE_PROPERTY">{{ t('pictures.wholeProperty') }}</mat-option>
              @for (u of data.units; track u.id) {
                <mat-option [value]="u.id">{{ u.name }}</mat-option>
              }
            </mat-select>
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('pictures.fields.caption') }}</mat-label>
            <input
              matInput
              maxlength="200"
              formControlName="caption"
              data-testid="picture-upload-caption"
            />
          </mat-form-field>
          <ul class="files" data-testid="picture-upload-files">
            @for (e of entries(); track $index) {
              <li [class.failed]="e.state === 'failed'">
                <mat-icon aria-hidden="true">{{ icons[e.state] }}</mat-icon>
                <span class="name">{{ e.file.name }}</span>
                @if (e.error) {
                  <span class="error">{{ t(e.error) }}</span>
                }
              </li>
            }
          </ul>
          @if (busy()) {
            <mat-progress-bar mode="determinate" [value]="progress()" />
          }
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          <button matButton type="button" [mat-dialog-close]="stored()" [disabled]="busy()">
            {{ finished() ? t('pictures.upload.close') : t('common.cancel') }}
          </button>
          @if (!finished()) {
            <button
              matButton="filled"
              type="submit"
              data-testid="picture-upload-save"
              [disabled]="busy()"
            >
              {{ t('pictures.upload.save') }}
            </button>
          }
        </mat-dialog-actions>
      </form>
    </ng-container>
  `,
  styles: `
    .content {
      display: flex;
      flex-direction: column;
      gap: var(--ot-space-1);
      min-width: min(28rem, 80vw);
    }
    .files {
      list-style: none;
      margin: 0;
      padding: 0;
      max-height: 12rem;
      overflow: auto;
    }
    .files li {
      display: flex;
      align-items: center;
      gap: var(--ot-space-2);
      flex-wrap: wrap;
      padding: 0.125rem 0;
    }
    .name {
      overflow-wrap: anywhere;
    }
    .error,
    .failed mat-icon {
      color: var(--mat-sys-error);
    }
  `,
})
export class PictureUploadDialog {
  private readonly api = inject(Api);
  private readonly lists = inject(SelectionLists);
  private readonly transloco = inject(TranslocoService);
  private readonly dialogRef = inject<MatDialogRef<PictureUploadDialog, boolean>>(MatDialogRef);
  protected readonly data = inject<PictureUploadData>(MAT_DIALOG_DATA);

  protected readonly WHOLE_PROPERTY = WHOLE_PROPERTY;
  protected readonly icons: Record<FileState, string> = {
    waiting: 'image',
    uploading: 'upload',
    done: 'check_circle',
    failed: 'error',
  };
  protected readonly entries = signal<readonly FileEntry[]>(
    this.data.files.map((file) => this.checked(file)),
  );
  /** Whether pictures were stored; the caller reloads then. */
  protected readonly stored = signal(false);
  protected readonly busy = signal(false);
  protected readonly finished = signal(false);
  protected readonly progress = signal(0);
  protected readonly types = () => this.lists.entries('PICTURE_TYPE');
  protected readonly form = new FormGroup({
    pictureType: new FormControl('OTHER', { nonNullable: true, validators: Validators.required }),
    unitId: new FormControl<number>(this.data.unitId ?? WHOLE_PROPERTY, { nonNullable: true }),
    caption: new FormControl('', { nonNullable: true, validators: Validators.maxLength(200) }),
  });

  protected label(type: string): string {
    return pictureTypeLabel(type, (key) => this.transloco.translate(key));
  }

  protected async upload(): Promise<void> {
    const v = this.form.getRawValue();
    this.busy.set(true);
    let done = 0;
    let stored = 0;
    const total = this.entries().length;
    for (let i = 0; i < total; i++) {
      const entry = this.entries()[i];
      if (entry.state === 'failed' || entry.state === 'done') {
        done++;
        continue;
      }
      this.set(i, { file: entry.file, state: 'uploading' });
      try {
        await this.api.invoke(uploadPropertyDocument, {
          propertyId: this.data.propertyId,
          body: {
            file: entry.file,
            category: 'PICTURE',
            pictureType: v.pictureType,
            ...(v.caption.trim() ? { caption: v.caption.trim() } : {}),
            ...(v.unitId === WHOLE_PROPERTY ? {} : { unitId: v.unitId }),
          },
        });
        this.set(i, { file: entry.file, state: 'done' });
        stored++;
      } catch (error) {
        const code = problemOf(error)?.errors?.[0]?.code;
        this.set(i, {
          file: entry.file,
          state: 'failed',
          error: code === 'PictureFormat' ? 'pictures.errors.format' : 'pictures.errors.failed',
        });
      }
      done++;
      this.progress.set(Math.round((done / total) * 100));
    }
    this.busy.set(false);
    if (this.entries().every((e) => e.state === 'done')) {
      this.dialogRef.close(true);
    } else {
      this.finished.set(true);
      this.stored.set(stored > 0);
      // Done with what could be stored: "Close" leaves without asking (requirement 138).
      this.form.markAsPristine();
    }
  }

  private checked(file: File): FileEntry {
    if (!/\.(jpe?g|png|webp)$/i.test(file.name)) {
      return { file, state: 'failed', error: 'pictures.errors.format' };
    }
    if (file.size === 0 || file.size > MAX_DOCUMENT_BYTES) {
      return { file, state: 'failed', error: 'pictures.errors.size' };
    }
    return { file, state: 'waiting' };
  }

  private set(index: number, entry: FileEntry): void {
    this.entries.update((entries) => entries.map((e, i) => (i === index ? entry : e)));
  }
}
