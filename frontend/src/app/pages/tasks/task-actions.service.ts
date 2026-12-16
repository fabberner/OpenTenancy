import { Injectable, inject } from '@angular/core';
import { MatDialog } from '@angular/material/dialog';
import { firstValueFrom } from 'rxjs';

import { Api, TaskResponse, cancelTask, completeTask, reopenTask } from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { TaskCompleteDialog } from './task-complete-dialog';
import { TaskContext, TaskDialog, TaskDialogData } from './task-dialog';
import { TaskBadgeService } from './task-badge.service';

/** Actions on tasks shared by the task page and the task sections of other pages; each resolves to "changed". */
@Injectable({ providedIn: 'root' })
export class TaskActions {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly feedback = inject(SaveFeedback);
  private readonly badge = inject(TaskBadgeService);

  async edit(task?: TaskResponse, context?: TaskContext): Promise<boolean> {
    const result = await firstValueFrom(
      this.dialog
        .open<TaskDialog, TaskDialogData, unknown>(TaskDialog, { data: { task, context } })
        .afterClosed(),
    );
    return this.changed(!!result);
  }

  /** Maintenance tasks ask for the maintenance date first. */
  async complete(task: TaskResponse): Promise<boolean> {
    let date: string | undefined;
    if (task.kind === 'MAINTENANCE' || task.kind === 'INSPECTION') {
      date = await firstValueFrom(
        this.dialog
          .open<TaskCompleteDialog, TaskResponse, string>(TaskCompleteDialog, { data: task })
          .afterClosed(),
      );
      if (!date) {
        return false;
      }
    }
    return this.run(() =>
      this.api.invoke(completeTask, {
        id: task.id,
        body: { version: task.version, ...(date ? { date } : {}) },
      }),
    );
  }

  cancel(task: TaskResponse): Promise<boolean> {
    return this.run(() =>
      this.api.invoke(cancelTask, { id: task.id, body: { version: task.version } }),
    );
  }

  reopen(task: TaskResponse): Promise<boolean> {
    return this.run(() =>
      this.api.invoke(reopenTask, { id: task.id, body: { version: task.version } }),
    );
  }

  private async run(action: () => Promise<unknown>): Promise<boolean> {
    try {
      await action();
      this.feedback.saved();
      return this.changed(true);
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.badge.refresh());
      return true;
    }
  }

  private changed(changed: boolean): boolean {
    if (changed) {
      this.badge.refresh();
    }
    return changed;
  }
}
