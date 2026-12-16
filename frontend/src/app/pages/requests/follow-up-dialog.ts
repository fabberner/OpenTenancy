import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  resource,
  signal,
} from '@angular/core';
import { FormArray, FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import { Api, FollowUpRequest, listUsers } from '../../api';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';
import { RequestType } from './requests';

/** The kind of request whose follow-ups are proposed. */
export interface FollowUpDialogData {
  readonly type: RequestType;
}

/** Proposals per kind of request (requirement 151, decision 400); the general ones follow for every kind. */
export const FOLLOW_UP_PROPOSALS: Readonly<Record<RequestType, readonly string[]>> = {
  OTHER: ['craftsman', 'informDate'],
  CONTACT_CHANGE: ['checkDebit'],
  CO_RESIDENT: ['checkPersons', 'checkDocuments'],
  SUBLEASE: ['checkDocuments', 'filePermission'],
  LANDLORD_CONFIRMATION: ['sendConfirmation'],
  METER_READING: [],
};
const GENERAL = ['checkDocuments', 'craftsman'] as const;

type Row = FormGroup<{
  chosen: FormControl<boolean>;
  title: FormControl<string>;
  assigneeId: FormControl<number | null>;
  dueDate: FormControl<string | null>;
}>;

/**
 * Approving a request (requirement 151, decision 400): what has to happen next. Proposals for the kind of request can
 * be ticked and changed, own tasks added; each task has a responsible person (default: the one of the property) and a
 * due date (default: in 7 days). Closes with the chosen tasks, or without a result when cancelled.
 */
@Component({
  selector: 'ot-follow-up-dialog',
  imports: [
    DATE_PICKER,
    MatButtonModule,
    MatCheckboxModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    ReactiveFormsModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; read: 'requests.followUp'">
      <h2 mat-dialog-title>{{ t('title') }}</h2>
      <mat-dialog-content>
        <p class="hint">{{ t('hint') }}</p>
        <div class="rows" [formGroup]="form">
          @for (row of rows.controls; track row; let i = $index) {
            <div class="row" [formGroup]="row" [attr.data-testid]="'follow-up-' + i">
              <mat-checkbox
                formControlName="chosen"
                [attr.data-testid]="'follow-up-chosen-' + i"
                [aria-label]="t('choose')"
              />
              <mat-form-field class="title">
                <mat-label>{{ t('task') }}</mat-label>
                <input
                  matInput
                  formControlName="title"
                  maxlength="200"
                  [attr.data-testid]="'follow-up-title-' + i"
                />
              </mat-form-field>
              <mat-form-field class="assignee" floatLabel="always">
                <mat-label>{{ t('assignee') }}</mat-label>
                <mat-select
                  formControlName="assigneeId"
                  [placeholder]="t('responsible')"
                  [attr.data-testid]="'follow-up-assignee-' + i"
                >
                  <mat-option [value]="null">{{ t('responsible') }}</mat-option>
                  @if (users.hasValue()) {
                    @for (u of users.value(); track u.id) {
                      <mat-option [value]="u.id">{{ u.displayName ?? u.id }}</mat-option>
                    }
                  }
                </mat-select>
              </mat-form-field>
              <mat-form-field class="due">
                <mat-label>{{ t('due') }}</mat-label>
                <input
                  matInput
                  [matDatepicker]="picker"
                  formControlName="dueDate"
                  [attr.data-testid]="'follow-up-due-' + i"
                />
                <mat-datepicker-toggle matIconSuffix [for]="picker" />
                <mat-datepicker #picker />
              </mat-form-field>
            </div>
          }
        </div>
        <button matButton type="button" data-testid="follow-up-add" (click)="add('')">
          <mat-icon>add</mat-icon>{{ t('add') }}
        </button>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button matButton type="button" mat-dialog-close>{{ t('cancel') }}</button>
        <button
          matButton="filled"
          type="button"
          data-testid="follow-up-approve"
          (click)="approve()"
        >
          {{
            count() === 0
              ? t('approveWithout')
              : count() === 1
                ? t('approveWithOne')
                : t('approveWith', { count: count() })
          }}
        </button>
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .hint {
      margin-top: 0;
      color: var(--mat-sys-on-surface-variant);
    }
    .rows {
      display: flex;
      flex-direction: column;
    }
    .row {
      display: flex;
      align-items: baseline;
      gap: var(--ot-space-2);
      flex-wrap: wrap;
    }
    .title {
      flex: 2 1 16rem;
    }
    .assignee {
      flex: 1 1 11rem;
    }
    .due {
      flex: 0 1 10rem;
    }
  `,
})
export class FollowUpDialog {
  private readonly api = inject(Api);
  private readonly ref = inject(MatDialogRef<FollowUpDialog, FollowUpRequest[]>);
  private readonly transloco = inject(TranslocoService);
  private readonly data = inject<FollowUpDialogData>(MAT_DIALOG_DATA);

  protected readonly users = resource({ loader: () => this.api.invoke(listUsers) });
  protected readonly rows = new FormArray<Row>([]);
  protected readonly form = new FormGroup({ rows: this.rows });
  private readonly chosen = signal(0);
  protected readonly count = computed(() => this.chosen());

  constructor() {
    const keys = [...new Set([...FOLLOW_UP_PROPOSALS[this.data.type], ...GENERAL])];
    for (const key of keys) {
      this.add(this.transloco.translate('requests.followUp.proposals.' + key), false);
    }
    this.rows.valueChanges.subscribe(() => this.chosen.set(this.selected().length));
  }

  /** Adds a row; an own task starts ticked. */
  protected add(title: string, chosen = true): void {
    this.rows.push(
      new FormGroup({
        chosen: new FormControl(chosen, { nonNullable: true }),
        title: new FormControl(title, { nonNullable: true, validators: Validators.maxLength(200) }),
        assigneeId: new FormControl<number | null>(null),
        dueDate: new FormControl<string | null>(null),
      }),
    );
    this.chosen.set(this.selected().length);
  }

  protected approve(): void {
    this.ref.close(this.selected());
  }

  private selected(): FollowUpRequest[] {
    return this.rows.controls
      .map((row) => row.getRawValue())
      .filter((row) => row.chosen && row.title.trim())
      .map((row) => ({
        title: row.title.trim(),
        ...(row.assigneeId !== null ? { assigneeId: row.assigneeId } : {}),
        ...(row.dueDate ? { dueDate: row.dueDate } : {}),
      }));
  }
}
