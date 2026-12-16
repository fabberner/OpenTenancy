import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective } from '@jsverse/transloco';

import {
  Api,
  ChecklistSectionDto,
  ChecklistTemplateResponse,
  updateChecklistTemplate,
} from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';

export interface ChecklistDialogData {
  readonly template: ChecklistTemplateResponse;
  readonly readOnly: boolean;
}

interface EditPoint {
  text: string;
  hint: string;
}

interface EditSection {
  title: string;
  points: EditPoint[];
}

/** Editor of a checklist (requirement 179, decision 494): sections with points and an optional hint each. */
@Component({
  selector: 'ot-checklist-dialog',
  imports: [
    FormsModule,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatTooltipModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ data.template.name }}</h2>
      <mat-dialog-content>
        <mat-form-field class="full">
          <mat-label>{{ t('checklists.name') }}</mat-label>
          <input
            matInput
            required
            maxlength="200"
            [disabled]="data.readOnly"
            [(ngModel)]="name"
            data-testid="checklist-name"
          />
        </mat-form-field>
        @for (section of sections(); track $index; let s = $index) {
          <fieldset class="section" [attr.data-testid]="'checklist-section-' + s">
            <div class="row">
              <mat-form-field class="grow" subscriptSizing="dynamic">
                <mat-label>{{ t('checklists.section') }}</mat-label>
                <input
                  matInput
                  required
                  maxlength="200"
                  [disabled]="data.readOnly"
                  [(ngModel)]="section.title"
                  [attr.data-testid]="'checklist-section-title-' + s"
                />
              </mat-form-field>
              @if (!data.readOnly) {
                <button
                  matIconButton
                  type="button"
                  [disabled]="s === 0"
                  (click)="moveSection(s, -1)"
                  [attr.aria-label]="t('checklists.up')"
                  [matTooltip]="t('checklists.up')"
                >
                  <mat-icon>arrow_upward</mat-icon>
                </button>
                <button
                  matIconButton
                  type="button"
                  (click)="removeSection(s)"
                  [attr.aria-label]="t('checklists.removeSection')"
                  [matTooltip]="t('checklists.removeSection')"
                >
                  <mat-icon>delete</mat-icon>
                </button>
              }
            </div>
            @for (point of section.points; track $index; let p = $index) {
              <div class="row point">
                <mat-form-field class="grow" subscriptSizing="dynamic">
                  <mat-label>{{ t('checklists.point') }}</mat-label>
                  <input
                    matInput
                    required
                    maxlength="500"
                    [disabled]="data.readOnly"
                    [(ngModel)]="point.text"
                    [attr.data-testid]="'checklist-point-' + s + '-' + p"
                  />
                </mat-form-field>
                <mat-form-field class="grow" subscriptSizing="dynamic">
                  <mat-label>{{ t('checklists.hint') }}</mat-label>
                  <input
                    matInput
                    maxlength="500"
                    [disabled]="data.readOnly"
                    [(ngModel)]="point.hint"
                  />
                </mat-form-field>
                @if (!data.readOnly) {
                  <button
                    matIconButton
                    type="button"
                    (click)="removePoint(s, p)"
                    [attr.aria-label]="t('checklists.removePoint')"
                    [matTooltip]="t('checklists.removePoint')"
                  >
                    <mat-icon>close</mat-icon>
                  </button>
                }
              </div>
            }
            @if (!data.readOnly) {
              <button
                matButton
                type="button"
                (click)="addPoint(s)"
                [attr.data-testid]="'checklist-add-point-' + s"
              >
                <mat-icon>add</mat-icon>{{ t('checklists.addPoint') }}
              </button>
            }
          </fieldset>
        }
        @if (!data.readOnly) {
          <button
            matButton="tonal"
            type="button"
            (click)="addSection()"
            data-testid="checklist-add-section"
          >
            <mat-icon>add</mat-icon>{{ t('checklists.addSection') }}
          </button>
        }
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button matButton type="button" mat-dialog-close>
          {{ t(data.readOnly ? 'common.close' : 'common.cancel') }}
        </button>
        @if (!data.readOnly) {
          <button
            matButton="filled"
            type="button"
            [disabled]="!valid() || busy()"
            (click)="save()"
            data-testid="checklist-save"
          >
            {{ t('common.save') }}
          </button>
        }
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .full {
      width: 100%;
    }
    .section {
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: 12px;
      padding: var(--ot-space-3);
      margin: 0 0 var(--ot-space-3);
    }
    .row {
      display: flex;
      align-items: center;
      gap: var(--ot-space-2);
      flex-wrap: wrap;
    }
    .point {
      margin: var(--ot-space-2) 0 0 var(--ot-space-4);
    }
    .grow {
      flex: 1 1 14rem;
    }
  `,
})
export class ChecklistDialog {
  private readonly api = inject(Api);
  private readonly ref = inject(MatDialogRef<ChecklistDialog, boolean>);
  private readonly feedback = inject(SaveFeedback);
  protected readonly data = inject<ChecklistDialogData>(MAT_DIALOG_DATA);

  protected name = this.data.template.name;
  protected readonly sections = signal<EditSection[]>(
    this.data.template.sections.map((s) => ({
      title: s.title,
      points: s.points.map((p) => ({ text: p.text, hint: p.hint ?? '' })),
    })),
  );
  protected readonly busy = signal(false);

  protected addSection(): void {
    this.sections.update((s) => [...s, { title: '', points: [{ text: '', hint: '' }] }]);
  }

  protected removeSection(index: number): void {
    this.sections.update((s) => s.filter((_, i) => i !== index));
  }

  protected moveSection(index: number, by: number): void {
    this.sections.update((s) => {
      const copy = [...s];
      const [moved] = copy.splice(index, 1);
      copy.splice(index + by, 0, moved);
      return copy;
    });
  }

  protected addPoint(section: number): void {
    this.sections.update((s) =>
      s.map((sec, i) =>
        i === section ? { ...sec, points: [...sec.points, { text: '', hint: '' }] } : sec,
      ),
    );
  }

  protected removePoint(section: number, point: number): void {
    this.sections.update((s) =>
      s.map((sec, i) =>
        i === section ? { ...sec, points: sec.points.filter((_, p) => p !== point) } : sec,
      ),
    );
  }

  protected valid(): boolean {
    const sections = this.sections();
    return (
      this.name.trim().length > 0 &&
      sections.length > 0 &&
      sections.every(
        (s) => s.title.trim() && s.points.length > 0 && s.points.every((p) => p.text.trim()),
      )
    );
  }

  protected async save(): Promise<void> {
    this.busy.set(true);
    const sections: ChecklistSectionDto[] = this.sections().map((s) => ({
      title: s.title.trim(),
      points: s.points.map((p) => ({ text: p.text.trim(), hint: p.hint.trim() || undefined })),
    }));
    try {
      await this.api.invoke(updateChecklistTemplate, {
        id: this.data.template.id,
        body: { name: this.name.trim(), sections, version: this.data.template.version },
      });
      this.feedback.saved();
      this.ref.close(true);
    } catch (error) {
      this.feedback.failed(error, undefined, () => undefined);
    } finally {
      this.busy.set(false);
    }
  }
}
