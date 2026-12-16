import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  inject,
  input,
  output,
  signal,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import {
  Api,
  TemplateImageResponse,
  deleteTemplateImage,
  getTemplateImageContent,
  renameTemplateImage,
  uploadTemplateImage,
} from '../../api';
import { confirm } from '../../core/dialog/confirm-dialog';
import { problemOf } from '../../core/forms/problem';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { Notify } from '../../core/notify';
import { EmptyState } from '../../core/layout/empty-state';

/** Same rule as the backend: a lower case letter, then lower case letters and digits, at most 40. */
export const IMAGE_NAME = /^[a-z][a-z0-9]{0,39}$/;

/** A suggested image name from a file name: "Logo Firma 2.png" → "logofirma2". */
export function imageNameFrom(fileName: string): string {
  const name = fileName
    .replace(/\.[^.]*$/, '')
    .toLowerCase()
    .normalize('NFD')
    .replaceAll(/[^a-z0-9]/g, '')
    .replace(/^\d+/, '');
  return (name || 'image').slice(0, 40);
}

/**
 * The image library of the letter layout (requirement 055, decision 155): PNG and JPEG images with a name used in
 * templates as `${images.<name>}`; at most 20 images and 5 MB. Administrators add, rename and delete images.
 */
@Component({
  selector: 'ot-template-image-library',
  imports: [
    EmptyState,
    FormsModule,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatTooltipModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styles: `
    .images {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(12rem, 1fr));
      gap: var(--ot-space-3);
      margin: var(--ot-space-4) 0;
    }
    .image {
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--mat-sys-corner-small);
      padding: var(--ot-space-2);
      display: flex;
      flex-direction: column;
      gap: var(--ot-space-1);
    }
    .image img {
      width: 100%;
      height: 6rem;
      object-fit: contain;
      background: repeating-conic-gradient(#e6e6e6 0% 25%, #fff 0% 50%) 50% / 12px 12px;
      border-radius: var(--mat-sys-corner-extra-small);
    }
    .name {
      font-family: ui-monospace, Menlo, Consolas, monospace;
      font-size: 0.8125rem;
      word-break: break-all;
    }
    .meta {
      font: var(--mat-sys-body-small);
      color: var(--mat-sys-on-surface-variant);
    }
    .actions {
      display: flex;
      gap: var(--ot-space-1);
      align-items: center;
    }
    .upload {
      display: flex;
      flex-wrap: wrap;
      gap: var(--ot-space-2);
      align-items: baseline;
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
    }
  `,
  template: `
    <ng-container *transloco="let t; prefix: 'templates.layout.images'">
      <p class="hint">{{ t('hint') }}</p>
      @if (images().length === 0) {
        <ot-empty-state [text]="t('empty')" data-testid="images-empty" />
      }
      <div class="images" data-testid="template-images">
        @for (image of images(); track image.id) {
          <div class="image" [attr.data-testid]="'template-image-' + image.name">
            <img [src]="urls()[image.id] ?? ''" [alt]="image.name" />
            @if (renaming() === image.id) {
              <mat-form-field subscriptSizing="dynamic">
                <mat-label>{{ t('name') }}</mat-label>
                <input
                  matInput
                  [(ngModel)]="newName"
                  [ngModelOptions]="{ standalone: true }"
                  [attr.data-testid]="'image-name-' + image.name"
                  (keydown.enter)="rename(image)"
                />
              </mat-form-field>
              <div class="actions">
                <button matButton type="button" (click)="renaming.set(null)">
                  {{ t('cancel') }}
                </button>
                <button
                  matButton="filled"
                  type="button"
                  [disabled]="!validName(newName)"
                  (click)="rename(image)"
                  [attr.data-testid]="'image-rename-save-' + image.name"
                >
                  {{ t('save') }}
                </button>
              </div>
            } @else {
              <span class="name">{{ '$' }}{{ '{' }}images.{{ image.name }}{{ '}' }}</span>
              <span class="meta"
                >{{ image.width }} × {{ image.height }} px · {{ kilobytes(image.size) }} kB</span
              >
              @if (canEdit()) {
                <div class="actions">
                  <button
                    matIconButton
                    type="button"
                    [matTooltip]="t('rename')"
                    [attr.aria-label]="t('rename')"
                    (click)="startRename(image)"
                    [attr.data-testid]="'image-rename-' + image.name"
                  >
                    <mat-icon>edit</mat-icon>
                  </button>
                  <button
                    matIconButton
                    type="button"
                    [matTooltip]="t('delete')"
                    [attr.aria-label]="t('delete')"
                    (click)="remove(image)"
                    [attr.data-testid]="'image-delete-' + image.name"
                  >
                    <mat-icon>delete</mat-icon>
                  </button>
                </div>
              }
            }
          </div>
        }
      </div>
      @if (canEdit()) {
        <div class="upload">
          <mat-form-field subscriptSizing="dynamic">
            <mat-label>{{ t('name') }}</mat-label>
            <input
              matInput
              [(ngModel)]="uploadName"
              [ngModelOptions]="{ standalone: true }"
              data-testid="image-upload-name"
            />
            <mat-hint>{{ t('nameHint') }}</mat-hint>
          </mat-form-field>
          <input
            #file
            type="file"
            hidden
            accept="image/png,image/jpeg"
            data-testid="image-upload-file"
            (change)="chosen(file)"
          />
          <button
            matButton="tonal"
            type="button"
            (click)="file.click()"
            [disabled]="uploading()"
            data-testid="image-upload"
          >
            <mat-icon>upload</mat-icon>
            {{ t('upload') }}
          </button>
        </div>
      }
    </ng-container>
  `,
})
export class TemplateImageLibrary {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly feedback = inject(SaveFeedback);
  private readonly notify = inject(Notify);
  private readonly transloco = inject(TranslocoService);

  readonly images = input.required<readonly TemplateImageResponse[]>();
  readonly canEdit = input(false);
  /** The library changed; the page loads it again. */
  readonly changed = output<void>();

  protected readonly urls = signal<Record<number, string>>({});
  protected readonly renaming = signal<number | null>(null);
  protected readonly uploading = signal(false);
  protected newName = '';
  protected uploadName = '';
  private readonly objectUrls: string[] = [];

  constructor() {
    inject(DestroyRef).onDestroy(() => this.objectUrls.forEach((u) => URL.revokeObjectURL(u)));
  }

  /** Loads the images not shown yet (the API needs the bearer token, so `<img>` cannot load them). */
  async load(images: readonly TemplateImageResponse[]): Promise<void> {
    for (const image of images) {
      const key = image.id;
      if (this.urls()[key]) {
        continue;
      }
      try {
        const blob = await this.api.invoke(getTemplateImageContent, { id: image.id });
        const url = URL.createObjectURL(blob);
        this.objectUrls.push(url);
        this.urls.update((u) => ({ ...u, [key]: url }));
      } catch {
        // The image stays empty; the name is still shown.
      }
    }
  }

  protected validName(name: string): boolean {
    return IMAGE_NAME.test(name);
  }

  protected kilobytes(size: number): string {
    return Math.max(1, Math.round(size / 1024)).toLocaleString(this.transloco.getActiveLang());
  }

  protected startRename(image: TemplateImageResponse): void {
    this.newName = image.name;
    this.renaming.set(image.id);
  }

  protected async rename(image: TemplateImageResponse): Promise<void> {
    if (!this.validName(this.newName)) {
      return;
    }
    try {
      await this.api.invoke(renameTemplateImage, {
        id: image.id,
        body: { name: this.newName, version: image.version },
      });
      this.renaming.set(null);
      this.feedback.saved();
      this.changed.emit();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.changed.emit());
    }
  }

  protected async remove(image: TemplateImageResponse): Promise<void> {
    const ok = await confirm(this.dialog, {
      titleKey: 'templates.layout.images.deleteTitle',
      messageKey: 'templates.layout.images.deleteMessage',
      messageParams: { name: image.name },
      confirmKey: 'templates.layout.images.delete',
    });
    if (!ok) {
      return;
    }
    try {
      await this.api.invoke(deleteTemplateImage, { id: image.id, version: image.version });
      this.changed.emit();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.changed.emit());
    }
  }

  protected async chosen(input: HTMLInputElement): Promise<void> {
    const file = input.files?.[0];
    input.value = '';
    if (!file) {
      return;
    }
    const name = this.uploadName.trim() || imageNameFrom(file.name);
    if (!this.validName(name)) {
      this.notify.error(this.transloco.translate('templates.layout.images.nameHint'));
      return;
    }
    this.uploading.set(true);
    try {
      await this.api.invoke(uploadTemplateImage, { name, body: { file } });
      this.uploadName = '';
      this.feedback.saved();
      this.changed.emit();
    } catch (error) {
      if (problemOf(error)?.code === 'TEMPLATE_IMAGE_UNSUPPORTED') {
        this.notify.error(this.transloco.translate('templates.layout.images.unsupported'));
      } else {
        this.feedback.failed(error, undefined, () => this.changed.emit());
      }
    } finally {
      this.uploading.set(false);
    }
  }
}
