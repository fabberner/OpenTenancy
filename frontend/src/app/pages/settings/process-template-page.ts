import { CdkDrag, CdkDragDrop, CdkDragHandle, CdkDropList } from '@angular/cdk/drag-drop';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  inject,
  input,
  resource,
  signal,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormArray, FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatTooltipModule } from '@angular/material/tooltip';
import { Router } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import {
  Api,
  ProcessTemplateRequest,
  ProcessTemplateResponse,
  ProcessTemplateStep,
  createProcessTemplate,
  deleteProcessTemplate,
  getProcessTemplate,
  listUsers,
  resetProcessTemplate,
  saveProcessTemplate,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { confirm } from '../../core/dialog/confirm-dialog';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { formatDate } from '../../core/format';
import { HelpLink } from '../../help/help-link';
import {
  ACTION_KINDS,
  ASSIGNEE_RULES,
  OBJECT_TYPES,
  REFERENCES,
  addDays,
} from '../processes/processes';
import { today } from '../tasks/tasks';
import { SectionHeader } from '../../core/layout/section-header';
import { Notice } from '../../core/layout/notice';
import { PageHeader } from '../../core/layout/page-header';

type ObjectType = ProcessTemplateRequest['objectType'];

function stepGroup(step?: ProcessTemplateStep) {
  return new FormGroup({
    title: new FormControl(step?.title ?? '', {
      nonNullable: true,
      validators: [Validators.required, Validators.maxLength(200)],
    }),
    description: new FormControl(step?.description ?? '', {
      nonNullable: true,
      validators: Validators.maxLength(2000),
    }),
    offsetDays: new FormControl(step?.offsetDays ?? 0, {
      nonNullable: true,
      validators: Validators.required,
    }),
    fromStart: new FormControl(step?.fromStart ?? false, { nonNullable: true }),
    optional: new FormControl(step?.optional ?? false, { nonNullable: true }),
    waits: new FormControl(step?.waits ?? false, { nonNullable: true }),
    assignee: new FormControl(step?.assignee ?? 'RESPONSIBLE', { nonNullable: true }),
    assigneeId: new FormControl<number | null>(step?.assigneeId ?? null),
    actionKind: new FormControl(step?.action?.kind ?? '', { nonNullable: true }),
    actionParam: new FormControl(step?.action?.param ?? '', { nonNullable: true }),
  });
}

type StepGroup = ReturnType<typeof stepGroup>;

/**
 * The step editor of a process template (requirement 062): steps in order (drag to move), a form per step, and a
 * preview of the deadlines for an example date. The first change of a shipped template creates an own copy.
 */
@Component({
  selector: 'ot-process-template-page',
  imports: [
    PageHeader,
    Notice,
    SectionHeader,
    MatTooltipModule,
    CdkDrag,
    CdkDragHandle,
    CdkDropList,
    DATE_PICKER,
    HelpLink,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    ReactiveFormsModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrls: ['../properties/property-detail-page.scss'],
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      <ot-page-header
        [crumbs]="[{ label: t('processes.templates.title'), link: '/settings/process-templates' }]"
      >
        <div class="ot-title">
          <h1>{{ isNew() ? t('processes.templates.new') : form.controls.name.value }}</h1>
          <ot-help-link chapter="processes" anchor="templates" />
        </div>
      </ot-page-header>
      @if (template.error()) {
        <ot-notice tone="error" role="alert">{{ t('common.errors.loadFailed') }}</ot-notice>
      } @else if (isNew() || template.hasValue()) {
        @if (template.value()?.newerShipped) {
          <ot-notice tone="warning" data-testid="process-template-newer"
            >{{ t('processes.templates.newerShipped') }}
          </ot-notice>
        }
        <form data-unsaved [formGroup]="form" (ngSubmit)="save()">
          <section class="card">
            <div class="row">
              <mat-form-field class="wide">
                <mat-label>{{ t('processes.templates.name') }}</mat-label>
                <input matInput formControlName="name" data-testid="process-template-name" />
              </mat-form-field>
              <mat-form-field>
                <mat-label>{{ t('processes.templates.objectType') }}</mat-label>
                <mat-select formControlName="objectType" data-testid="process-template-object">
                  @for (o of objectTypes; track o) {
                    <mat-option [value]="o">{{ t('processes.objectTypes.' + o) }}</mat-option>
                  }
                </mat-select>
              </mat-form-field>
              <mat-form-field>
                <mat-label>{{ t('processes.templates.reference') }}</mat-label>
                <mat-select formControlName="reference" data-testid="process-template-reference">
                  @for (r of references(); track r) {
                    <mat-option [value]="r">{{ t('processes.references.' + r) }}</mat-option>
                  }
                </mat-select>
              </mat-form-field>
            </div>
            <mat-form-field class="full">
              <mat-label>{{ t('processes.templates.description') }}</mat-label>
              <textarea matInput rows="2" formControlName="description"></textarea>
            </mat-form-field>
          </section>

          <section class="card">
            <ot-section-header>
              <h2>{{ t('processes.templates.steps') }}</h2>
              <mat-form-field class="example">
                <mat-label>{{ t('processes.templates.exampleDate') }}</mat-label>
                <input
                  matInput
                  [matDatepicker]="pickerExample"
                  [value]="example()"
                  (dateChange)="example.set($event.value || today)"
                  data-testid="process-template-example"
                />
                <mat-datepicker-toggle matIconSuffix [for]="pickerExample" />
                <mat-datepicker #pickerExample />
              </mat-form-field>
            </ot-section-header>
            <div
              cdkDropList
              class="steps"
              [cdkDropListDisabled]="!canEdit()"
              (cdkDropListDropped)="move($event)"
              formArrayName="steps"
            >
              @for (step of form.controls.steps.controls; track step; let i = $index) {
                <div
                  class="step"
                  cdkDrag
                  [formGroupName]="i"
                  [attr.data-testid]="'process-template-step-' + i"
                >
                  <div class="step-head">
                    <mat-icon cdkDragHandle class="handle">drag_indicator</mat-icon>
                    <span class="number">{{ i + 1 }}.</span>
                    <span class="due" data-testid="process-template-due">
                      {{ formatDate(due(step), lang) }}
                    </span>
                    <span class="spacer"></span>
                    @if (canEdit()) {
                      <button
                        matIconButton
                        type="button"
                        [attr.aria-label]="t('common.delete')"
                        [matTooltip]="t('common.delete')"
                        [attr.data-testid]="'process-template-step-delete-' + i"
                        (click)="removeStep(i)"
                      >
                        <mat-icon>delete</mat-icon>
                      </button>
                    }
                  </div>
                  <div class="row">
                    <mat-form-field class="wide">
                      <mat-label>{{ t('processes.templates.stepTitle') }}</mat-label>
                      <input
                        matInput
                        formControlName="title"
                        [attr.data-testid]="'process-step-title-' + i"
                      />
                    </mat-form-field>
                    <mat-form-field class="days">
                      <mat-label>{{ t('processes.templates.days') }}</mat-label>
                      <input matInput type="number" formControlName="offsetDays" />
                    </mat-form-field>
                  </div>
                  <mat-form-field class="full">
                    <mat-label>{{ t('processes.templates.stepDescription') }}</mat-label>
                    <textarea matInput rows="2" formControlName="description"></textarea>
                  </mat-form-field>
                  <div class="row">
                    <mat-form-field>
                      <mat-label>{{ t('processes.templates.assignee') }}</mat-label>
                      <mat-select formControlName="assignee">
                        @for (a of assigneeRules; track a) {
                          <mat-option [value]="a">{{ t('processes.assignees.' + a) }}</mat-option>
                        }
                      </mat-select>
                    </mat-form-field>
                    @if (step.controls.assignee.value === 'USER') {
                      <mat-form-field>
                        <mat-label>{{ t('processes.templates.user') }}</mat-label>
                        <mat-select formControlName="assigneeId">
                          @for (u of users.hasValue() ? users.value() : []; track u.id) {
                            <mat-option [value]="u.id">{{ u.displayName }}</mat-option>
                          }
                        </mat-select>
                      </mat-form-field>
                    }
                    <mat-form-field>
                      <mat-label>{{ t('processes.templates.action') }}</mat-label>
                      <mat-select
                        formControlName="actionKind"
                        [attr.data-testid]="'process-step-action-' + i"
                      >
                        <mat-option value="">{{ t('processes.actions.NONE') }}</mat-option>
                        @for (k of actionKinds; track k) {
                          <mat-option [value]="k">{{ t('processes.actions.' + k) }}</mat-option>
                        }
                      </mat-select>
                    </mat-form-field>
                    @if (params(step).length) {
                      <mat-form-field>
                        <mat-label>{{ t('processes.templates.parameter') }}</mat-label>
                        <mat-select formControlName="actionParam">
                          <mat-option value="">–</mat-option>
                          @for (p of params(step); track p) {
                            <mat-option [value]="p">{{ p }}</mat-option>
                          }
                        </mat-select>
                      </mat-form-field>
                    }
                  </div>
                  <div class="row checks">
                    <mat-checkbox formControlName="fromStart">
                      {{ t('processes.templates.fromStart') }}
                    </mat-checkbox>
                    <mat-checkbox formControlName="optional">
                      {{ t('processes.templates.optional') }}
                    </mat-checkbox>
                    @if (i > 0) {
                      <mat-checkbox formControlName="waits">
                        {{ t('processes.templates.waits') }}
                      </mat-checkbox>
                    }
                  </div>
                </div>
              }
            </div>
            @if (canEdit()) {
              <button
                matButton
                type="button"
                data-testid="process-template-step-add"
                (click)="addStep()"
              >
                <mat-icon>add</mat-icon>{{ t('processes.templates.addStep') }}
              </button>
            }
          </section>

          @if (canEdit()) {
            <div class="actions">
              <button
                matButton="filled"
                type="submit"
                [disabled]="busy() || form.invalid || !form.controls.steps.length"
                data-testid="process-template-save"
              >
                {{ t('common.save') }}
              </button>
              @if (template.value()?.changed) {
                <button
                  matButton
                  type="button"
                  [disabled]="busy()"
                  data-testid="process-template-reset"
                  (click)="reset()"
                >
                  <mat-icon>restart_alt</mat-icon>{{ t('processes.templates.reset') }}
                </button>
              }
              @if (template.hasValue() && !template.value().shipped) {
                <button
                  matButton
                  type="button"
                  [disabled]="busy()"
                  data-testid="process-template-delete"
                  (click)="remove()"
                >
                  <mat-icon>delete</mat-icon>{{ t('common.delete') }}
                </button>
              }
            </div>
          }
        </form>
      }
    </ng-container>
  `,
  styles: `
    .header {
      display: flex;
      align-items: center;
      gap: var(--ot-space-2);
    }
    .row {
      display: flex;
      gap: var(--ot-space-3);
      flex-wrap: wrap;
      align-items: baseline;
    }
    .wide {
      flex: 1;
      min-width: 14rem;
    }
    .full {
      width: 100%;
    }
    .days {
      width: 7rem;
    }
    .example {
      width: 12rem;
    }
    .steps {
      display: flex;
      flex-direction: column;
      gap: var(--ot-space-3);
    }
    .step {
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: 8px;
      padding: var(--ot-space-2) var(--ot-space-3);
      background: var(--mat-sys-surface);
    }
    .step-head {
      display: flex;
      align-items: center;
      gap: var(--ot-space-2);
    }
    .handle {
      cursor: move;
      color: var(--mat-sys-on-surface-variant);
    }
    .number {
      font-weight: 500;
    }
    .due {
      color: var(--mat-sys-on-surface-variant);
    }
    .spacer {
      flex: 1;
    }
    .checks {
      gap: var(--ot-space-5);
    }
    .actions {
      display: flex;
      gap: var(--ot-space-3);
      margin-top: var(--ot-space-4);
    }
    .cdk-drag-preview {
      box-shadow: var(--mat-sys-level3);
    }
    .cdk-drag-placeholder {
      opacity: 0.3;
    }
  `,
})
export class ProcessTemplatePage {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly feedback = inject(SaveFeedback);
  private readonly router = inject(Router);
  private readonly transloco = inject(TranslocoService);
  protected readonly currentUser = inject(CurrentUserService);

  readonly code = input.required<string>();

  protected readonly today = today();
  protected readonly example = signal(this.today);
  protected readonly busy = signal(false);
  protected readonly isNew = computed(() => this.code() === 'new');
  private readonly language = toSignal(this.transloco.langChanges$, {
    initialValue: this.transloco.getActiveLang(),
  });
  protected readonly template = resource({
    params: () => (this.isNew() ? undefined : { code: this.code(), language: this.language() }),
    loader: ({ params }) => this.api.invoke(getProcessTemplate, params),
  });
  protected readonly users = resource({ loader: () => this.api.invoke(listUsers) });

  protected readonly form = new FormGroup({
    name: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.maxLength(200)],
    }),
    description: new FormControl('', { nonNullable: true, validators: Validators.maxLength(2000) }),
    objectType: new FormControl<ObjectType>('PROPERTY', { nonNullable: true }),
    reference: new FormControl('DATE', { nonNullable: true }),
    steps: new FormArray<StepGroup>([]),
  });
  private readonly objectType = toSignal(this.form.controls.objectType.valueChanges, {
    initialValue: this.form.controls.objectType.value,
  });
  private readonly changes = toSignal(this.form.valueChanges, { initialValue: null });

  protected readonly objectTypes = [...OBJECT_TYPES, 'OWNERSHIP_CHANGE'] as const;
  protected readonly assigneeRules = ASSIGNEE_RULES;
  protected readonly actionKinds = Object.keys(ACTION_KINDS);
  protected readonly references = computed(() => REFERENCES[this.objectType()] ?? ['START']);
  protected readonly canEdit = computed(() => this.currentUser.canEditProcessTemplates());
  protected readonly formatDate = formatDate;

  constructor() {
    effect(() => {
      if (this.template.hasValue()) {
        this.load(this.template.value());
      }
    });
    effect(() => {
      // Read-only without the permission; object type and reference date are chosen only for new templates.
      this.template.value();
      const edit = this.canEdit();
      if (!edit) {
        this.form.disable({ emitEvent: false });
        return;
      }
      this.form.enable({ emitEvent: false });
      if (!this.isNew()) {
        this.form.controls.objectType.disable({ emitEvent: false });
        this.form.controls.reference.disable({ emitEvent: false });
      }
    });
    this.form.controls.objectType.valueChanges.subscribe((type) => {
      const allowed = REFERENCES[type] ?? ['START'];
      if (!allowed.includes(this.form.controls.reference.value)) {
        this.form.controls.reference.setValue(allowed[0]);
      }
    });
  }

  private load(tpl: ProcessTemplateResponse): void {
    this.form.controls.steps.clear({ emitEvent: false });
    tpl.steps.forEach((s) => this.form.controls.steps.push(stepGroup(s), { emitEvent: false }));
    this.form.patchValue({
      name: tpl.name,
      description: tpl.description ?? '',
      objectType: tpl.objectType,
      reference: tpl.reference,
    });
    this.form.markAsPristine();
  }

  protected params(step: StepGroup): readonly string[] {
    return ACTION_KINDS[step.controls.actionKind.value] ?? [];
  }

  /** The deadline of a step for the example date (as reference date and process start). */
  protected due(step: StepGroup): string {
    this.changes();
    return addDays(this.example(), Number(step.controls.offsetDays.value) || 0);
  }

  protected move(event: CdkDragDrop<unknown>): void {
    const steps = this.form.controls.steps;
    const moved = steps.at(event.previousIndex);
    steps.removeAt(event.previousIndex);
    steps.insert(event.currentIndex, moved);
    steps.markAsDirty();
  }

  protected addStep(): void {
    this.form.controls.steps.push(stepGroup());
  }

  protected removeStep(index: number): void {
    this.form.controls.steps.removeAt(index);
    this.form.controls.steps.markAsDirty();
  }

  private request(): ProcessTemplateRequest {
    const v = this.form.getRawValue();
    return {
      objectType: v.objectType,
      reference: v.reference,
      name: v.name.trim(),
      description: v.description.trim() || undefined,
      language: this.language() === 'en' ? 'en' : 'de',
      version: this.template.value()?.version ?? undefined,
      steps: v.steps.map((s, i) => ({
        title: s.title.trim(),
        description: s.description.trim() || undefined,
        offsetDays: Number(s.offsetDays) || 0,
        fromStart: s.fromStart,
        optional: s.optional,
        waits: i > 0 && s.waits,
        assignee: s.assignee,
        ...(s.assignee === 'USER' && s.assigneeId ? { assigneeId: s.assigneeId } : {}),
        ...(s.actionKind
          ? { action: { kind: s.actionKind, ...(s.actionParam ? { param: s.actionParam } : {}) } }
          : {}),
      })),
    };
  }

  protected async save(): Promise<void> {
    if (this.form.invalid) {
      return;
    }
    await this.run(async () => {
      if (this.isNew()) {
        const created = await this.api.invoke(createProcessTemplate, { body: this.request() });
        // Saved: leaving the page needs no question (requirement 138).
        this.form.markAsPristine();
        await this.router.navigate(['/settings/process-templates', created.code]);
      } else {
        this.template.set(
          await this.api.invoke(saveProcessTemplate, { code: this.code(), body: this.request() }),
        );
      }
    });
  }

  protected async reset(): Promise<void> {
    const ok = await confirm(this.dialog, {
      titleKey: 'processes.templates.resetTitle',
      messageKey: 'processes.templates.resetMessage',
      confirmKey: 'processes.templates.reset',
    });
    if (ok) {
      await this.run(async () =>
        this.template.set(
          await this.api.invoke(resetProcessTemplate, {
            code: this.code(),
            language: this.language(),
          }),
        ),
      );
    }
  }

  protected async remove(): Promise<void> {
    const ok = await confirm(this.dialog, {
      titleKey: 'processes.templates.deleteTitle',
      messageKey: 'processes.templates.deleteMessage',
      confirmKey: 'common.delete',
    });
    if (ok) {
      await this.run(async () => {
        await this.api.invoke(deleteProcessTemplate, { code: this.code() });
        await this.router.navigate(['/settings/process-templates']);
      });
    }
  }

  private async run(call: () => Promise<unknown>): Promise<void> {
    this.busy.set(true);
    try {
      await call();
      this.feedback.saved();
    } catch (error) {
      this.feedback.failed(error, this.form, () => this.template.reload());
    } finally {
      this.busy.set(false);
    }
  }
}
