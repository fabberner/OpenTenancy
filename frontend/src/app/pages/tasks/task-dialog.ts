import { ChangeDetectionStrategy, Component, inject, resource, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective } from '@jsverse/transloco';

import { Api, TaskRequest, TaskResponse, createTask, listUsers, updateTask } from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { validationMessage } from '../../core/forms/validation-messages';
import { TASK_TYPES, TaskType, taskTitle, today } from './tasks';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';

/** The object a new task concerns, e.g. the page it is created on. */
export interface TaskContext {
  readonly propertyId?: number;
  /** With propertyId: tasks of the unit and its leases (requirement 058). */
  readonly unitId?: number;
  readonly leaseId?: number;
  readonly contactId?: number;
  readonly ticketId?: number;
}

export interface TaskDialogData {
  readonly task?: TaskResponse;
  readonly context?: TaskContext;
}

/** Create or change a task (requirement 017); generated tasks keep their title and object. */
@Component({
  selector: 'ot-task-dialog',
  imports: [
    DATE_PICKER,
    ReactiveFormsModule,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: '../leases/lease-dialogs.scss',
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ t(data.task ? 'tasks.editTitle' : 'tasks.createTitle') }}</h2>
      <form [formGroup]="form" (ngSubmit)="save()">
        <mat-dialog-content class="content">
          @if (generatedTitle; as g) {
            <p data-testid="task-generated-title">
              <strong>{{ t(g.key, g.params) }}</strong>
            </p>
          } @else {
            <mat-form-field>
              <mat-label>{{ t('tasks.fields.title') }}</mat-label>
              <input matInput formControlName="title" data-testid="task-title" />
              @if (message('title'); as m) {
                <mat-error>{{ t(m.key, m.params) }}</mat-error>
              }
            </mat-form-field>
          }
          <div class="row">
            @if (!data.task?.generated) {
              <mat-form-field>
                <mat-label>{{ t('tasks.fields.type') }}</mat-label>
                <mat-select formControlName="type" data-testid="task-type">
                  @for (type of types; track type) {
                    <mat-option [value]="type">{{ t('tasks.types.' + type) }}</mat-option>
                  }
                </mat-select>
              </mat-form-field>
            }
            <mat-form-field>
              <mat-label>{{ t('tasks.fields.dueDate') }}</mat-label>
              <input
                [matDatepicker]="pickerDuedate"
                matInput
                formControlName="dueDate"
                data-testid="task-due"
              />
              <mat-datepicker-toggle matIconSuffix [for]="pickerDuedate" />
              <mat-datepicker #pickerDuedate />
              @if (message('dueDate'); as m) {
                <mat-error>{{ t(m.key, m.params) }}</mat-error>
              }
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('tasks.fields.assignee') }}</mat-label>
              <mat-select formControlName="assigneeId" data-testid="task-assignee">
                <mat-option [value]="null">{{ t('tasks.unassigned') }}</mat-option>
                @if (users.hasValue()) {
                  @for (u of users.value(); track u.id) {
                    <mat-option [value]="u.id" [attr.data-testid]="'task-assignee-' + u.id">
                      {{ u.displayName ?? t('tasks.userWithoutName', { id: u.id }) }}
                    </mat-option>
                  }
                }
              </mat-select>
            </mat-form-field>
          </div>
          <mat-form-field>
            <mat-label>{{ t('tasks.fields.description') }}</mat-label>
            <textarea
              matInput
              rows="3"
              formControlName="description"
              data-testid="task-description"
            ></textarea>
          </mat-form-field>
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
          <button matButton="filled" type="submit" data-testid="task-save" [disabled]="saving()">
            {{ t('common.save') }}
          </button>
        </mat-dialog-actions>
      </form>
    </ng-container>
  `,
})
export class TaskDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly dialogRef =
    inject<MatDialogRef<TaskDialog, TaskResponse | 'reload'>>(MatDialogRef);
  protected readonly data = inject<TaskDialogData>(MAT_DIALOG_DATA);

  protected readonly types = TASK_TYPES;
  protected readonly generatedTitle = this.data.task ? taskTitle(this.data.task) : null;
  protected readonly users = resource({ loader: () => this.api.invoke(listUsers) });
  protected readonly saving = signal(false);
  protected readonly form = new FormGroup({
    title: new FormControl(this.data.task?.title ?? '', {
      nonNullable: true,
      validators: this.data.task?.generated ? [] : [Validators.required, Validators.maxLength(200)],
    }),
    type: new FormControl<TaskType>(this.data.task?.type ?? 'REMINDER', { nonNullable: true }),
    dueDate: new FormControl(this.data.task?.dueDate ?? today(), {
      nonNullable: true,
      validators: Validators.required,
    }),
    assigneeId: new FormControl<number | null>(this.data.task?.assigneeId ?? null),
    description: new FormControl(this.data.task?.description ?? '', {
      nonNullable: true,
      validators: Validators.maxLength(4000),
    }),
  });

  protected message(field: 'title' | 'dueDate') {
    return validationMessage(this.form.controls[field].errors);
  }

  protected async save(): Promise<void> {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    const task = this.data.task;
    const context = this.data.context ?? {};
    const body: TaskRequest = {
      type: v.type,
      dueDate: v.dueDate,
      ...(v.title.trim() ? { title: v.title.trim() } : {}),
      ...(v.description.trim() ? { description: v.description.trim() } : {}),
      ...(v.assigneeId !== null ? { assigneeId: v.assigneeId } : {}),
      ...(task
        ? {
            ...(task.leaseId ? { leaseId: task.leaseId } : {}),
            ...(task.contactId ? { contactId: task.contactId } : {}),
            ...(task.ticketId ? { ticketId: task.ticketId } : {}),
            ...(!task.leaseId && task.propertyId ? { propertyId: task.propertyId } : {}),
            ...(task.unitId && !task.leaseId ? { unitId: task.unitId } : {}),
          }
        : context),
    };
    this.saving.set(true);
    try {
      const saved = task
        ? await this.api.invoke(updateTask, {
            id: task.id,
            body: { ...body, version: task.version },
          })
        : await this.api.invoke(createTask, { body });
      this.feedback.saved();
      this.dialogRef.close(saved);
    } catch (error) {
      this.feedback.failed(error, this.form, () => this.dialogRef.close('reload'));
    } finally {
      this.saving.set(false);
    }
  }
}
