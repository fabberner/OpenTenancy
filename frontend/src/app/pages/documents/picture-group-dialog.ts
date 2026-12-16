import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  resource,
  signal,
} from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective } from '@jsverse/transloco';

import {
  Api,
  PictureGroupResponse,
  createPictureGroup,
  listBills,
  listTickets,
  updatePictureGroup,
} from '../../api';
import { formatDate, formatMoney } from '../../core/format';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { validationMessage } from '../../core/forms/validation-messages';

export interface PictureGroupDialogData {
  readonly propertyId: number;
  readonly units: readonly { readonly id: number; readonly name: string }[];
  /** A unit group (unit page) or the unit chosen in the gallery. */
  readonly unitId: number | null;
  readonly group?: PictureGroupResponse;
}

/** Title, date or period, description, ticket, bills and portal switch of a picture group (requirement 095). */
@Component({
  selector: 'ot-picture-group-dialog',
  imports: [
    DATE_PICKER,
    MatButtonModule,
    MatCheckboxModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    ReactiveFormsModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      <h2 mat-dialog-title>
        {{ t(data.group ? 'pictureGroups.dialog.editTitle' : 'pictureGroups.dialog.newTitle') }}
      </h2>
      <mat-dialog-content class="content" [formGroup]="form">
        <mat-form-field>
          <mat-label>{{ t('pictureGroups.fields.title') }}</mat-label>
          <input
            matInput
            maxlength="120"
            formControlName="title"
            data-testid="picture-group-title"
          />
          @if (message('title'); as m) {
            <mat-error>{{ t(m.key, m.params) }}</mat-error>
          }
        </mat-form-field>
        <div class="row">
          <mat-form-field>
            <mat-label>{{ t('pictureGroups.fields.dateFrom') }}</mat-label>
            <input
              matInput
              [matDatepicker]="fromPicker"
              formControlName="dateFrom"
              data-testid="picture-group-from"
            />
            <mat-datepicker-toggle matIconSuffix [for]="fromPicker" />
            <mat-datepicker #fromPicker />
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('pictureGroups.fields.dateTo') }}</mat-label>
            <input
              matInput
              [matDatepicker]="toPicker"
              formControlName="dateTo"
              data-testid="picture-group-to"
            />
            <mat-datepicker-toggle matIconSuffix [for]="toPicker" />
            <mat-datepicker #toPicker />
            <mat-hint>{{ t('pictureGroups.dialog.dateToHint') }}</mat-hint>
            @if (message('dateTo'); as m) {
              <mat-error>{{ t(m.key, m.params) }}</mat-error>
            }
          </mat-form-field>
        </div>
        @if (data.units.length > 0) {
          <mat-form-field>
            <mat-label>{{ t('pictureGroups.fields.unit') }}</mat-label>
            <mat-select formControlName="unitId" data-testid="picture-group-unit">
              <mat-option [value]="null">{{ t('pictures.wholeProperty') }}</mat-option>
              @for (u of data.units; track u.id) {
                <mat-option [value]="u.id">{{ u.name }}</mat-option>
              }
            </mat-select>
          </mat-form-field>
        }
        <mat-form-field>
          <mat-label>{{ t('pictureGroups.fields.description') }}</mat-label>
          <textarea
            matInput
            rows="3"
            maxlength="2000"
            formControlName="description"
            data-testid="picture-group-description"
          ></textarea>
        </mat-form-field>
        <mat-form-field>
          <mat-label>{{ t('pictureGroups.fields.ticket') }}</mat-label>
          <mat-select formControlName="ticketId" data-testid="picture-group-ticket">
            <mat-option [value]="null">{{ t('pictureGroups.dialog.noTicket') }}</mat-option>
            @for (ticket of tickets(); track ticket.id) {
              <mat-option [value]="ticket.id"
                >{{ ticket.reference }} · {{ ticket.title }}</mat-option
              >
            }
          </mat-select>
        </mat-form-field>
        <mat-form-field>
          <mat-label>{{ t('pictureGroups.fields.bills') }}</mat-label>
          <mat-select multiple formControlName="billIds" data-testid="picture-group-bills">
            @for (bill of bills(); track bill.id) {
              <mat-option [value]="bill.id">
                {{ bill.vendorName ?? '–' }} · {{ bill.invoiceNumber ?? '' }} ·
                {{ formatDate(bill.invoiceDate, lang) }} · {{ formatMoney(bill.grossAmount, lang) }}
              </mat-option>
            }
          </mat-select>
        </mat-form-field>
        <mat-checkbox formControlName="portalVisible" data-testid="picture-group-portal">{{
          t('pictureGroups.fields.portalVisible')
        }}</mat-checkbox>
        <p class="hint">{{ t('pictureGroups.dialog.portalHint') }}</p>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
        <button
          matButton="filled"
          type="button"
          [disabled]="saving()"
          data-testid="picture-group-save"
          (click)="save()"
        >
          {{ t('common.save') }}
        </button>
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .content {
      display: flex;
      flex-direction: column;
      gap: var(--ot-space-1);
      min-width: min(36rem, 80vw);
    }
    .content > * {
      flex-shrink: 0;
    }
    .row {
      display: flex;
      flex-wrap: wrap;
      gap: 0 var(--ot-space-4);
    }
    .row > mat-form-field {
      flex: 1 1 12rem;
    }
    .hint {
      margin: 0 0 0 2.5rem;
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
    }
  `,
})
export class PictureGroupDialog {
  private readonly api = inject(Api);
  private readonly dialogRef = inject(MatDialogRef<PictureGroupDialog, PictureGroupResponse>);
  private readonly feedback = inject(SaveFeedback);
  protected readonly data = inject<PictureGroupDialogData>(MAT_DIALOG_DATA);
  protected readonly formatDate = formatDate;
  protected readonly formatMoney = formatMoney;
  protected readonly saving = signal(false);

  private readonly group = this.data.group;
  protected readonly form = new FormGroup({
    title: new FormControl(this.group?.title ?? '', {
      nonNullable: true,
      validators: [Validators.required, Validators.maxLength(120)],
    }),
    dateFrom: new FormControl(this.group?.dateFrom ?? new Date().toISOString().slice(0, 10), {
      nonNullable: true,
      validators: Validators.required,
    }),
    dateTo: new FormControl<string | null>(this.group?.dateTo ?? null),
    unitId: new FormControl<number | null>(
      this.group ? (this.group.unitId ?? null) : this.data.unitId,
    ),
    description: new FormControl(this.group?.description ?? '', { nonNullable: true }),
    ticketId: new FormControl<number | null>(this.group?.ticketId ?? null),
    billIds: new FormControl<number[]>(this.group?.bills.map((b) => b.id) ?? [], {
      nonNullable: true,
    }),
    portalVisible: new FormControl(this.group?.portalVisible ?? false, { nonNullable: true }),
  });

  private readonly ticketList = resource({
    loader: () =>
      this.api.invoke(listTickets, { propertyId: this.data.propertyId, size: 100, sort: 'number' }),
  });
  protected readonly tickets = computed(() =>
    this.ticketList.hasValue() ? this.ticketList.value().items : [],
  );
  private readonly billList = resource({
    loader: () => this.api.invoke(listBills, { propertyId: this.data.propertyId, size: 100 }),
  });
  protected readonly bills = computed(() =>
    this.billList.hasValue() ? this.billList.value().items : [],
  );

  protected message(field: 'title' | 'dateTo') {
    return validationMessage(this.form.controls[field].errors);
  }

  protected async save(): Promise<void> {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    const body = {
      title: v.title.trim(),
      dateFrom: v.dateFrom,
      ...(v.dateTo ? { dateTo: v.dateTo } : {}),
      ...(v.unitId !== null ? { unitId: v.unitId } : {}),
      ...(v.description.trim() ? { description: v.description.trim() } : {}),
      ...(v.ticketId !== null ? { ticketId: v.ticketId } : {}),
      billIds: v.billIds,
      portalVisible: v.portalVisible,
    };
    this.saving.set(true);
    try {
      const saved = this.group
        ? await this.api.invoke(updatePictureGroup, {
            id: this.group.id,
            body: { ...body, version: this.group.version },
          })
        : await this.api.invoke(createPictureGroup, { propertyId: this.data.propertyId, body });
      this.feedback.saved();
      this.dialogRef.close(saved);
    } catch (error) {
      this.feedback.failed(error, this.form, () => undefined);
    } finally {
      this.saving.set(false);
    }
  }
}
