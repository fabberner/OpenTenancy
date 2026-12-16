import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  resource,
  signal,
} from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatTableModule } from '@angular/material/table';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import {
  Api,
  addProcessSchedule,
  deleteProcessSchedule,
  listProcessSchedules,
  listProcessTemplates,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { formatDate } from '../../core/format';
import { HelpLink } from '../../help/help-link';
import { templatesFor } from './processes';
import { SectionHeader } from '../../core/layout/section-header';

/**
 * Yearly and half-yearly processes of a property (requirement 062, Q20, Q23): the job starts the template 30 days
 * before each date, with the date as reference date.
 */
@Component({
  selector: 'ot-process-schedule-section',
  imports: [
    SectionHeader,
    MatTooltipModule,
    DATE_PICKER,
    HelpLink,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    MatTableModule,
    ReactiveFormsModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrls: ['../properties/property-detail-page.scss'],
  template: `
    <section class="card" data-testid="process-schedules" *transloco="let t; currentLang as lang">
      <ot-section-header>
        <div class="ot-title">
          <h2>{{ t('processes.schedules.title') }}</h2>
          <ot-help-link chapter="processes" anchor="schedules" />
        </div>
      </ot-section-header>
      <p class="hint">{{ t('processes.schedules.hint') }}</p>
      <table mat-table class="table" [dataSource]="schedules.hasValue() ? schedules.value() : []">
        <ng-container matColumnDef="template">
          <th mat-header-cell *matHeaderCellDef>{{ t('processes.fields.template') }}</th>
          <td mat-cell *matCellDef="let s">{{ templateName(s.templateCode) }}</td>
        </ng-container>
        <ng-container matColumnDef="interval">
          <th mat-header-cell *matHeaderCellDef>{{ t('processes.schedules.interval') }}</th>
          <td mat-cell *matCellDef="let s">
            {{ t('processes.schedules.every', { months: s.intervalMonths }) }}
          </td>
        </ng-container>
        <ng-container matColumnDef="nextDate">
          <th mat-header-cell *matHeaderCellDef>{{ t('processes.schedules.nextDate') }}</th>
          <td mat-cell *matCellDef="let s">{{ formatDate(s.nextDate, lang) }}</td>
        </ng-container>
        <ng-container matColumnDef="actions">
          <th mat-header-cell *matHeaderCellDef></th>
          <td mat-cell *matCellDef="let s">
            @if (canEdit()) {
              <button
                matIconButton
                type="button"
                [attr.aria-label]="t('common.delete')"
                [matTooltip]="t('common.delete')"
                [attr.data-testid]="'process-schedule-delete-' + s.id"
                (click)="remove(s.id)"
              >
                <mat-icon>delete</mat-icon>
              </button>
            }
          </td>
        </ng-container>
        <tr mat-header-row *matHeaderRowDef="columns"></tr>
        <tr mat-row *matRowDef="let s; columns: columns"></tr>
        <tr class="mat-row" *matNoDataRow>
          <td class="mat-cell empty" [attr.colspan]="columns.length">
            {{ t('processes.schedules.empty') }}
          </td>
        </tr>
      </table>
      @if (canEdit()) {
        <form class="add" [formGroup]="form" (ngSubmit)="add()">
          <mat-form-field>
            <mat-label>{{ t('processes.fields.template') }}</mat-label>
            <mat-select formControlName="templateCode" data-testid="process-schedule-template">
              @for (tpl of propertyTemplates(); track tpl.code) {
                <mat-option [value]="tpl.code">{{ tpl.name }}</mat-option>
              }
            </mat-select>
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('processes.schedules.firstDate') }}</mat-label>
            <input
              matInput
              [matDatepicker]="pickerFirst"
              formControlName="firstDate"
              data-testid="process-schedule-date"
            />
            <mat-datepicker-toggle matIconSuffix [for]="pickerFirst" />
            <mat-datepicker #pickerFirst />
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('processes.schedules.interval') }}</mat-label>
            <mat-select formControlName="intervalMonths" data-testid="process-schedule-interval">
              <mat-option [value]="12">{{
                t('processes.schedules.every', { months: 12 })
              }}</mat-option>
              <mat-option [value]="6">{{
                t('processes.schedules.every', { months: 6 })
              }}</mat-option>
            </mat-select>
          </mat-form-field>
          <button
            matButton="tonal"
            type="submit"
            [disabled]="busy() || form.invalid"
            data-testid="process-schedule-add"
          >
            <mat-icon>add</mat-icon>{{ t('processes.schedules.add') }}
          </button>
        </form>
      }
    </section>
  `,
  styles: `
    .add {
      display: flex;
      gap: var(--ot-space-3);
      flex-wrap: wrap;
      align-items: baseline;
      margin-top: var(--ot-space-4);
    }
  `,
})
export class ProcessScheduleSection {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly transloco = inject(TranslocoService);
  private readonly currentUser = inject(CurrentUserService);

  readonly propertyId = input.required<number>();
  readonly archived = input(false);

  protected readonly busy = signal(false);
  protected readonly schedules = resource({
    params: () => ({ propertyId: this.propertyId() }),
    loader: ({ params }) => this.api.invoke(listProcessSchedules, params),
  });
  private readonly templates = resource({
    params: () => ({ language: this.transloco.getActiveLang() }),
    loader: ({ params }) => this.api.invoke(listProcessTemplates, params),
  });
  protected readonly propertyTemplates = computed(() =>
    this.templates.hasValue() ? templatesFor(this.templates.value(), 'PROPERTY') : [],
  );
  protected readonly canEdit = computed(
    () => this.currentUser.canEditProcessTemplates() && !this.archived(),
  );
  protected readonly form = new FormGroup({
    templateCode: new FormControl<string | null>(null, Validators.required),
    firstDate: new FormControl<string | null>(null, Validators.required),
    intervalMonths: new FormControl(12, { nonNullable: true }),
  });
  protected readonly columns = ['template', 'interval', 'nextDate', 'actions'];
  protected readonly formatDate = formatDate;

  protected templateName(code: string): string {
    return this.propertyTemplates().find((t) => t.code === code)?.name ?? code;
  }

  protected async add(): Promise<void> {
    const v = this.form.getRawValue();
    if (!v.templateCode || !v.firstDate) {
      return;
    }
    await this.run(async () => {
      await this.api.invoke(addProcessSchedule, {
        propertyId: this.propertyId(),
        body: {
          templateCode: v.templateCode!,
          firstDate: v.firstDate!,
          intervalMonths: v.intervalMonths,
        },
      });
      this.form.reset({ templateCode: null, firstDate: null, intervalMonths: 12 });
    });
  }

  protected remove(scheduleId: number): Promise<void> {
    return this.run(() =>
      this.api.invoke(deleteProcessSchedule, { propertyId: this.propertyId(), scheduleId }),
    );
  }

  private async run(call: () => Promise<unknown>): Promise<void> {
    this.busy.set(true);
    try {
      await call();
      this.feedback.saved();
      this.schedules.reload();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.schedules.reload());
    } finally {
      this.busy.set(false);
    }
  }
}
