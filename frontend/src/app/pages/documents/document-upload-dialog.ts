import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective } from '@jsverse/transloco';

import {
  Api,
  DocumentUploadForm,
  uploadContactDocument,
  uploadLeaseDocument,
  uploadTicketDocument,
  uploadPropertyDocument,
} from '../../api';
import { problemOf } from '../../core/forms/problem';
import { validationMessage } from '../../core/forms/validation-messages';
import {
  DOCUMENT_ACCEPT,
  DOCUMENT_CATEGORIES,
  DocumentCategory,
  fileProblem,
} from './document-files';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';
import { FieldInfo } from '../../core/forms/field-info';
import { Notice } from '../../core/layout/notice';

/** A unit documents can be stored with, with the label shown in the selection. */
export interface DocumentUnitOption {
  readonly id: number;
  readonly label: string;
}

/**
 * The object documents belong to: a property (with its units as choices), a contact, a lease or a
 * ticket.
 */
export type DocumentOwner =
  | {
      readonly kind: 'property';
      readonly propertyId: number;
      readonly units: readonly DocumentUnitOption[];
      /** Only the documents of this unit; new ones belong to it (unit page, requirement 058). */
      readonly unitId?: number;
    }
  | { readonly kind: 'contact'; readonly contactId: number }
  | { readonly kind: 'lease'; readonly leaseId: number }
  | { readonly kind: 'ticket'; readonly ticketId: number };

interface SelectedFile {
  readonly file: File;
  readonly state: 'pending' | 'uploading' | 'done' | 'error';
  /** Translation key under `documents.upload.errors`. */
  readonly error?: string;
}

/** Store one or more files with category, scope and retention (requirement 005). */
@Component({
  selector: 'ot-document-upload-dialog',
  imports: [
    Notice,
    MatTooltipModule,
    FieldInfo,
    DATE_PICKER,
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
      <h2 mat-dialog-title>{{ t('documents.upload.title') }}</h2>
      <form [formGroup]="form" (ngSubmit)="upload()">
        <mat-dialog-content class="content">
          <div
            class="drop-zone"
            [class.dragging]="dragging()"
            (dragover)="onDragOver($event)"
            (dragleave)="dragging.set(false)"
            (drop)="onDrop($event)"
          >
            <mat-icon>upload_file</mat-icon>
            <span>{{ t('documents.upload.drop') }}</span>
            <button
              matButton
              type="button"
              (click)="fileInput.click()"
              data-testid="document-choose"
            >
              {{ t('documents.upload.choose') }}
            </button>
            <input
              #fileInput
              hidden
              type="file"
              multiple
              [accept]="accept"
              data-testid="document-file-input"
              (change)="onFilesChosen(fileInput)"
            />
            <span class="hint">{{ t('documents.upload.limits') }}</span>
          </div>
          @if (files().length) {
            <ul class="files" data-testid="document-files">
              @for (selected of files(); track $index) {
                <li [attr.data-testid]="'document-file-' + $index">
                  <mat-icon class="state">{{ icon(selected) }}</mat-icon>
                  <span class="name">{{ selected.file.name }}</span>
                  @if (selected.error) {
                    <span class="error" [attr.data-testid]="'document-file-error-' + $index">
                      {{ t('documents.upload.errors.' + selected.error) }}
                    </span>
                  }
                  @if (selected.state !== 'done' && !uploading()) {
                    <button
                      matIconButton
                      type="button"
                      [attr.aria-label]="t('documents.upload.remove')"
                      [matTooltip]="t('documents.upload.remove')"
                      (click)="remove($index)"
                    >
                      <mat-icon>close</mat-icon>
                    </button>
                  }
                </li>
              }
            </ul>
          } @else if (submitted()) {
            <ot-notice tone="error" data-testid="document-files-required">
              {{ t('documents.upload.required') }}
            </ot-notice>
          }
          <mat-form-field>
            <mat-label>{{ t('documents.fields.category') }}</mat-label>
            <mat-select formControlName="category" data-testid="document-category">
              @for (category of categories; track category) {
                <mat-option [value]="category" [attr.data-testid]="'document-category-' + category">
                  {{ t('documents.categories.' + category) }}
                </mat-option>
              }
            </mat-select>
            @if (message('category'); as m) {
              <mat-error>{{ t(m.key, m.params) }}</mat-error>
            }
          </mat-form-field>
          @if (data.kind === 'property') {
            <mat-form-field>
              <mat-label>{{ t('documents.fields.scope') }}</mat-label>
              <mat-select formControlName="unitId" data-testid="document-scope">
                <mat-option [value]="null">{{ t('ownerships.wholeProperty') }}</mat-option>
                @for (unit of data.units; track unit.id) {
                  <mat-option [value]="unit.id" [attr.data-testid]="'document-scope-' + unit.id">
                    {{ unit.label }}
                  </mat-option>
                }
              </mat-select>
            </mat-form-field>
          }
          <mat-form-field>
            <mat-label>{{ t('documents.fields.description') }}</mat-label>
            <textarea
              matInput
              rows="2"
              formControlName="description"
              data-testid="document-description"
            ></textarea>
            @if (message('description'); as m) {
              <mat-error>{{ t(m.key, m.params) }}</mat-error>
            }
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('documents.fields.validUntil') }}</mat-label>
            <input
              [matDatepicker]="pickerValidUntil"
              matInput
              formControlName="validUntil"
              data-testid="document-valid-until"
            />
            <mat-datepicker-toggle matIconSuffix [for]="pickerValidUntil" />
            <mat-datepicker #pickerValidUntil />
            <mat-hint>{{ t('documents.validUntilHint') }}</mat-hint>
            <ot-field-info
              matSuffix
              [text]="t('documents.validUntilInfo')"
              [label]="t('fieldInfo.label', { field: t('documents.fields.validUntil') })"
            />
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('documents.fields.retentionUntil') }}</mat-label>
            <input
              [matDatepicker]="pickerRetentionuntil"
              matInput
              formControlName="retentionUntil"
            />
            <mat-datepicker-toggle matIconSuffix [for]="pickerRetentionuntil" />
            <mat-datepicker #pickerRetentionuntil />
            <mat-hint>{{ t('documents.retentionHint') }}</mat-hint>
          </mat-form-field>
          @if (uploading()) {
            <mat-progress-bar mode="indeterminate" />
          }
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          <!-- mat-dialog-close: a changed form asks before closing (requirement 138). -->
          <button matButton type="button" [disabled]="uploading()" [mat-dialog-close]="stored()">
            {{ t('common.cancel') }}
          </button>
          <button
            matButton="filled"
            type="submit"
            data-testid="document-upload"
            [disabled]="uploading()"
          >
            {{ t('documents.upload.submit') }}
          </button>
        </mat-dialog-actions>
      </form>
    </ng-container>
  `,
  styles: `
    .content {
      display: flex;
      flex-direction: column;
      min-width: min(36rem, 80vw);
    }
    .drop-zone {
      display: flex;
      flex-direction: column;
      align-items: center;
      gap: var(--ot-space-2);
      padding: var(--ot-space-4);
      margin-bottom: var(--ot-space-4);
      border: 2px dashed var(--mat-sys-outline-variant);
      border-radius: var(--mat-sys-corner-medium);
    }
    .drop-zone.dragging {
      border-color: var(--mat-sys-primary);
      background: var(--mat-sys-surface-container);
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
    }
    .files {
      list-style: none;
      padding: 0;
      margin: 0 0 var(--ot-space-4);
    }
    .files li {
      display: flex;
      align-items: center;
      gap: var(--ot-space-2);
      flex-wrap: wrap;
    }
    .name {
      overflow-wrap: anywhere;
    }
    .error {
      color: var(--mat-sys-error);
    }
  `,
})
export class DocumentUploadDialog {
  private readonly api = inject(Api);
  private readonly dialogRef = inject<MatDialogRef<DocumentUploadDialog, number>>(MatDialogRef);
  protected readonly data = inject<DocumentOwner & { readonly files?: readonly File[] }>(
    MAT_DIALOG_DATA,
  );

  protected readonly accept = DOCUMENT_ACCEPT;
  /** A WBS belongs to a person: only on contacts (requirement 047). */
  protected readonly categories = DOCUMENT_CATEGORIES.filter(
    (c) => c !== 'HOUSING_ENTITLEMENT' || this.data.kind === 'contact',
  );
  protected readonly files = signal<readonly SelectedFile[]>([]);
  protected readonly uploading = signal(false);
  protected readonly dragging = signal(false);
  protected readonly submitted = signal(false);
  /** Files stored so far; the caller reloads when it is above 0. */
  protected readonly stored = signal(0);

  protected readonly form = new FormGroup({
    category: new FormControl<DocumentCategory | null>(
      this.data.kind === 'ticket' ? 'PICTURE' : null,
      Validators.required,
    ),
    unitId: new FormControl<number | null>(
      this.data.kind === 'property' ? (this.data.unitId ?? null) : null,
    ),
    description: new FormControl('', { nonNullable: true, validators: Validators.maxLength(2000) }),
    retentionUntil: new FormControl('', { nonNullable: true }),
    validUntil: new FormControl('', { nonNullable: true }),
  });

  protected message(field: 'category' | 'description') {
    return validationMessage(this.form.controls[field].errors);
  }

  protected icon(selected: SelectedFile): string {
    switch (selected.state) {
      case 'done':
        return 'check_circle';
      case 'error':
        return 'error';
      case 'uploading':
        return 'hourglass_top';
      default:
        return 'description';
    }
  }

  constructor() {
    // Files dropped onto the application (requirement 157) arrive with the dialog.
    if (this.data.files?.length) {
      this.add([...this.data.files]);
    }
  }

  protected onFilesChosen(input: HTMLInputElement): void {
    this.add(Array.from(input.files ?? []));
    input.value = '';
  }

  protected onDragOver(event: DragEvent): void {
    event.preventDefault();
    this.dragging.set(true);
  }

  protected onDrop(event: DragEvent): void {
    event.preventDefault();
    this.dragging.set(false);
    this.add(Array.from(event.dataTransfer?.files ?? []));
  }

  protected remove(index: number): void {
    this.files.update((files) => files.filter((_, i) => i !== index));
  }

  /** Uploads the files one after another; failed files stay in the list with their reason. */
  protected async upload(): Promise<void> {
    this.submitted.set(true);
    const open = this.files().filter((f) => f.state === 'pending' || f.state === 'error');
    if (this.form.invalid || open.length === 0) {
      this.form.markAllAsTouched();
      return;
    }
    this.uploading.set(true);
    try {
      for (const selected of this.files()) {
        if (selected.state === 'done' || fileProblem(selected.file)) {
          continue;
        }
        this.setState(selected.file, { state: 'uploading' });
        try {
          await this.send(selected.file);
          this.stored.update((count) => count + 1);
          this.setState(selected.file, { state: 'done' });
        } catch (error) {
          this.setState(selected.file, { state: 'error', error: uploadError(error) });
        }
      }
    } finally {
      this.uploading.set(false);
    }
    if (this.files().every((f) => f.state === 'done')) {
      this.dialogRef.close(this.stored());
    }
  }

  private add(chosen: readonly File[]): void {
    this.files.update((files) => [
      ...files,
      ...chosen.map((file): SelectedFile => {
        const problem = fileProblem(file);
        return problem ? { file, state: 'error', error: problem } : { file, state: 'pending' };
      }),
    ]);
  }

  private setState(file: File, change: Pick<SelectedFile, 'state' | 'error'>): void {
    this.files.update((files) => files.map((f) => (f.file === file ? { file, ...change } : f)));
  }

  private send(file: File): Promise<unknown> {
    const v = this.form.getRawValue();
    const body: DocumentUploadForm = {
      file,
      category: v.category!,
      ...(v.description.trim() ? { description: v.description.trim() } : {}),
      ...(v.retentionUntil ? { retentionUntil: v.retentionUntil } : {}),
      ...(v.validUntil ? { validUntil: v.validUntil } : {}),
    };
    if (this.data.kind === 'property') {
      return this.api.invoke(uploadPropertyDocument, {
        propertyId: this.data.propertyId,
        body: { ...body, ...(v.unitId === null ? {} : { unitId: v.unitId }) },
      });
    }
    if (this.data.kind === 'lease') {
      return this.api.invoke(uploadLeaseDocument, { leaseId: this.data.leaseId, body });
    }
    if (this.data.kind === 'ticket') {
      return this.api.invoke(uploadTicketDocument, { ticketId: this.data.ticketId, body });
    }
    return this.api.invoke(uploadContactDocument, { contactId: this.data.contactId, body });
  }
}

/** Translation key under `documents.upload.errors` for a failed upload. */
function uploadError(error: unknown): string {
  const problem = problemOf(error);
  if (problem?.status === 413) {
    return 'FileSize';
  }
  const code = problem?.errors?.find((e) => e.field === 'file')?.code;
  if (code === 'FileType' || code === 'FileSize' || code === 'PictureFormat') {
    return code;
  }
  if (problem?.code === 'PROPERTY_ARCHIVED') {
    return 'archived';
  }
  return 'failed';
}
