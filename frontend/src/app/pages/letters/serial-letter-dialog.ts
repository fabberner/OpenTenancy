import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  resource,
  signal,
} from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatTooltipModule } from '@angular/material/tooltip';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { toSignal } from '@angular/core/rxjs-interop';
import { TranslocoDirective } from '@jsverse/transloco';

import {
  Api,
  SerialLetterResponse,
  getProperty,
  listLeases,
  listLetterTemplates,
  writeSerialLetters,
} from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { validationMessage } from '../../core/forms/validation-messages';
import { FieldInfo } from '../../core/forms/field-info';
import { EmptyState } from '../../core/layout/empty-state';
import { Notice } from '../../core/layout/notice';
import { germanLegalText } from '../../core/jurisdiction/jurisdiction';

export interface SerialLetterDialogData {
  readonly propertyId: number;
}

const LEASES_SHOWN = 200;

/** One letter to the tenants of each current lease of a property, as PDF or email (decision 64). */
@Component({
  selector: 'ot-serial-letter-dialog',
  imports: [
    MatTooltipModule,
    EmptyState,
    FieldInfo,
    ReactiveFormsModule,
    MatButtonModule,
    MatCheckboxModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    Notice,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: '../leases/lease-dialogs.scss',
  styles: `
    .leases {
      display: flex;
      flex-direction: column;
      margin-bottom: var(--ot-space-4);
    }
  `,
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ t('letters.serial.title') }}</h2>
      <mat-dialog-content class="content">
        <mat-form-field>
          <mat-label>{{ t('letters.fields.template') }}</mat-label>
          <mat-select
            [value]="templateId()"
            (valueChange)="choose($event)"
            data-testid="serial-template"
          >
            @for (template of templates(); track template.id) {
              <mat-option [value]="template.id">{{ template.name }}</mat-option>
            }
          </mat-select>
        </mat-form-field>
        <form [formGroup]="form">
          <mat-form-field>
            <mat-label>{{ t('letters.fields.subject') }}</mat-label>
            <input matInput formControlName="subject" data-testid="serial-subject" />
            @if (message('subject'); as m) {
              <mat-error>{{ t(m.key, m.params) }}</mat-error>
            }
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('letters.fields.body') }}</mat-label>
            <textarea
              matInput
              rows="10"
              formControlName="body"
              data-testid="serial-body"
            ></textarea>
            <mat-hint>{{ t('letters.bodyHint') }}</mat-hint>
            <ot-field-info
              matSuffix
              [text]="t('letters.bodyInfo')"
              [label]="t('fieldInfo.label', { field: t('letters.fields.body') })"
            />
          </mat-form-field>
          @if (germanLegalText()) {
            <ot-notice tone="warning" icon="gavel" data-testid="serial-jurisdiction-warning"
              >{{ t('jurisdictions.letter') }}
            </ot-notice>
          }
        </form>
        <h3>{{ t('letters.serial.leases') }}</h3>
        <div class="leases" data-testid="serial-leases">
          @for (lease of leases(); track lease.id) {
            <mat-checkbox
              [checked]="effectiveSelection().includes(lease.id)"
              (change)="toggle(lease.id)"
              [attr.data-testid]="'serial-lease-' + lease.id"
            >
              {{ lease.reference }} · {{ lease.unitNames.join(', ') }} ·
              {{ lease.tenantNames.join(', ') }}
            </mat-checkbox>
          } @empty {
            <ot-empty-state [text]="t('letters.serial.noLeases')" />
          }
        </div>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
        <button
          matButton
          type="button"
          data-testid="serial-email"
          [disabled]="!ready()"
          disabledInteractive
          [matTooltip]="
            !busy() && (templateId() === null || effectiveSelection().length === 0)
              ? t('letters.serial.chooseFirst')
              : ''
          "
          (click)="write('EMAIL')"
        >
          <mat-icon>mail</mat-icon>
          {{ t('letters.sendEmail') }}
        </button>
        <button
          matButton="filled"
          type="button"
          data-testid="serial-pdf"
          [disabled]="!ready()"
          disabledInteractive
          [matTooltip]="
            !busy() && (templateId() === null || effectiveSelection().length === 0)
              ? t('letters.serial.chooseFirst')
              : ''
          "
          (click)="write('POST')"
        >
          <mat-icon>picture_as_pdf</mat-icon>
          {{ t('letters.createPdf') }}
        </button>
      </mat-dialog-actions>
    </ng-container>
  `,
})
export class SerialLetterDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly dialogRef =
    inject<MatDialogRef<SerialLetterDialog, SerialLetterResponse | undefined>>(MatDialogRef);
  private readonly data = inject<SerialLetterDialogData>(MAT_DIALOG_DATA);

  private readonly all = resource({ loader: () => this.api.invoke(listLetterTemplates) });
  protected readonly templates = computed(() =>
    this.all.hasValue()
      ? this.all
          .value()
          .filter((t) => t.active && (t.category === 'TENANT' || t.category === 'GENERAL'))
      : [],
  );
  private readonly allLeases = resource({
    loader: async () =>
      (
        await this.api.invoke(listLeases, {
          propertyId: [this.data.propertyId],
          size: LEASES_SHOWN,
        })
      ).items,
  });
  /** Current leases: running today, terminated ones until their end. */
  protected readonly leases = computed(() =>
    this.allLeases.hasValue()
      ? this.allLeases.value().filter((l) => l.status === 'ACTIVE' || l.status === 'TERMINATED')
      : [],
  );
  protected readonly selected = signal<ReadonlySet<number>>(new Set());
  private readonly initialized = signal(false);
  protected readonly templateId = signal<number | null>(null);
  protected readonly busy = signal(false);
  protected readonly form = new FormGroup({
    subject: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.maxLength(200)],
    }),
    body: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.maxLength(10000)],
    }),
  });
  /** The property's jurisdiction: outside Germany, a text with "§" gets a warning (decision 202, requirement 217). */
  private readonly property = resource({
    loader: () => this.api.invoke(getProperty, { id: this.data.propertyId }),
  });
  private readonly bodyText = toSignal(this.form.controls.body.valueChanges, { initialValue: '' });
  protected readonly germanLegalText = computed(() =>
    germanLegalText(
      this.property.hasValue() ? this.property.value().jurisdiction : null,
      this.bodyText(),
    ),
  );
  private readonly formValid = signal(false);
  protected readonly ready = computed(
    () =>
      !this.busy() &&
      this.templateId() !== null &&
      this.formValid() &&
      this.effectiveSelection().length > 0,
  );

  constructor() {
    this.form.statusChanges.subscribe((status) => this.formValid.set(status === 'VALID'));
  }

  /** All current leases until the user changes the selection. */
  protected readonly effectiveSelection = computed(() =>
    this.initialized() ? [...this.selected()] : this.leases().map((l) => l.id),
  );

  protected choose(id: number): void {
    const template = this.templates().find((t) => t.id === id);
    if (template) {
      this.templateId.set(id);
      this.form.setValue({ subject: template.subject, body: template.body });
    }
  }

  protected toggle(id: number): void {
    const current = new Set(this.initialized() ? this.selected() : this.leases().map((l) => l.id));
    if (current.has(id)) {
      current.delete(id);
    } else {
      current.add(id);
    }
    this.initialized.set(true);
    this.selected.set(current);
  }

  protected message(field: 'subject' | 'body') {
    return validationMessage(this.form.controls[field].errors);
  }

  protected async write(channel: 'POST' | 'EMAIL'): Promise<void> {
    const v = this.form.getRawValue();
    this.busy.set(true);
    try {
      const result = await this.api.invoke(writeSerialLetters, {
        propertyId: this.data.propertyId,
        body: {
          templateId: this.templateId()!,
          subject: v.subject,
          body: v.body,
          channel,
          leaseIds: this.effectiveSelection(),
        },
      });
      this.dialogRef.close(result);
    } catch (error) {
      this.feedback.failed(error, this.form, () => this.all.reload());
    } finally {
      this.busy.set(false);
    }
  }
}
