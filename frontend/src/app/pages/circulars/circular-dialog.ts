import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  inject,
  resource,
  signal,
} from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatTooltipModule } from '@angular/material/tooltip';
import { toSignal } from '@angular/core/rxjs-interop';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import {
  Api,
  CircularPreviewResponse,
  CircularRequest,
  CircularResponse,
  getProperty,
  listLetterTemplates,
  listProperties,
  listUnits,
  previewCircular,
  sendCircular,
} from '../../api';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { validationMessage } from '../../core/forms/validation-messages';
import { Flag } from '../../core/i18n/flag';
import { HelpLink } from '../../help/help-link';
import { CHANNEL_ICONS, CIRCULAR_CHANNELS, CircularChannel } from './circulars';
import { Notice } from '../../core/layout/notice';
import { germanLegalText } from '../../core/jurisdiction/jurisdiction';
import { Truncated } from '../../core/layout/truncated';

/** Where the circular comes from; the values prefill the dialog (decision 493). */
export interface CircularDialogData {
  readonly propertyId?: number;
  /** Code of the shipped template to choose first, e.g. CIRCULAR_READING. */
  readonly templateCode?: string;
  readonly eventDate?: string;
  readonly fromTime?: string;
  readonly toTime?: string;
  readonly place?: string;
  readonly appointmentId?: number;
  readonly inspectionId?: number;
}

/** The largest page the API returns. */
const PROPERTIES_SHOWN = 100;

/**
 * A circular to the tenants of a property (requirement 178): template, text, the values of the placeholders, the
 * channels and who gets it; the preview shows the text and each household with its channels before sending.
 */
@Component({
  selector: 'ot-circular-dialog',
  imports: [
    Truncated,
    Notice,
    DATE_PICKER,
    HelpLink,
    Flag,
    MatButtonModule,
    MatCheckboxModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    MatTooltipModule,
    ReactiveFormsModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styles: `
    .fields {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(12rem, 1fr));
      column-gap: var(--ot-space-4);
    }
    .wide {
      grid-column: 1 / -1;
    }
    .channels {
      display: flex;
      flex-wrap: wrap;
      gap: var(--ot-space-1) var(--ot-space-4);
      margin-bottom: var(--ot-space-2);
    }
    .preview {
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: 8px;
      padding: var(--ot-space-3) var(--ot-space-4);
      margin: var(--ot-space-2) 0 var(--ot-space-4);
    }
    .preview p {
      white-space: pre-line;
    }
    .households {
      width: 100%;
      border-collapse: collapse;
    }
    .households td {
      padding: var(--ot-space-1) var(--ot-space-2) var(--ot-space-1) 0;
      border-bottom: 1px solid var(--mat-sys-outline-variant);
      vertical-align: top;
    }
    .channel-icon {
      font-size: 18px;
      width: 18px;
      height: 18px;
      vertical-align: middle;
      margin-right: var(--ot-space-1);
    }
    .warning {
      color: var(--mat-sys-error);
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
  `,
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>
        {{ t('circulars.create') }} <ot-help-link chapter="circulars" anchor="create" />
      </h2>
      <mat-dialog-content>
        <form [formGroup]="form" class="fields">
          @if (!data.propertyId) {
            <mat-form-field class="wide">
              <mat-label>{{ t('circulars.fields.property') }}</mat-label>
              <mat-select formControlName="propertyId" data-testid="circular-property">
                @for (p of properties(); track p.id) {
                  <mat-option [value]="p.id">{{ p.name }}</mat-option>
                }
              </mat-select>
            </mat-form-field>
          }
          <mat-form-field class="wide">
            <mat-label>{{ t('circulars.fields.template') }}</mat-label>
            <mat-select
              [value]="templateId()"
              (valueChange)="choose($event)"
              data-testid="circular-template"
            >
              <mat-select-trigger>
                @if (chosenTemplate(); as tpl) {
                  <span class="ot-flag-value"
                    ><ot-flag [language]="tpl.language" /><span class="ot-flag-name" otTruncated>{{
                      tpl.name
                    }}</span></span
                  >
                }
              </mat-select-trigger>
              @for (tpl of templates(); track tpl.id) {
                <mat-option [value]="tpl.id"
                  ><ot-flag [language]="tpl.language" /><span class="ot-flag-name" otTruncated>{{
                    tpl.name
                  }}</span></mat-option
                >
              }
            </mat-select>
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('circulars.fields.eventDate') }}</mat-label>
            <input
              matInput
              [matDatepicker]="pickerEvent"
              formControlName="eventDate"
              data-testid="circular-event-date"
            />
            <mat-datepicker-toggle matIconSuffix [for]="pickerEvent" />
            <mat-datepicker #pickerEvent />
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('circulars.fields.fromTime') }}</mat-label>
            <input matInput type="time" formControlName="fromTime" data-testid="circular-from" />
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('circulars.fields.toTime') }}</mat-label>
            <input matInput type="time" formControlName="toTime" data-testid="circular-to" />
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('circulars.fields.place') }}</mat-label>
            <input matInput formControlName="place" data-testid="circular-place" />
          </mat-form-field>
          <mat-form-field class="wide">
            <mat-label>{{ t('circulars.fields.subject') }}</mat-label>
            <input matInput formControlName="subject" data-testid="circular-subject" />
            @if (message('subject'); as m) {
              <mat-error>{{ t(m.key, m.params) }}</mat-error>
            }
          </mat-form-field>
          <mat-form-field class="wide">
            <mat-label>{{ t('circulars.fields.body') }}</mat-label>
            <textarea
              matInput
              rows="10"
              formControlName="body"
              data-testid="circular-body"
            ></textarea>
            <mat-hint>{{ t('circulars.bodyHint') }}</mat-hint>
            @if (message('body'); as m) {
              <mat-error>{{ t(m.key, m.params) }}</mat-error>
            }
          </mat-form-field>
        </form>
        @if (germanLegalText()) {
          <ot-notice tone="warning" icon="gavel" data-testid="circular-jurisdiction-warning"
            >{{ t('jurisdictions.letter') }}
          </ot-notice>
        }

        <h3>{{ t('circulars.fields.channels') }}</h3>
        <div class="channels">
          @for (c of channelList; track c) {
            <mat-checkbox
              [checked]="channels().has(c)"
              (change)="toggleChannel(c)"
              [attr.data-testid]="'circular-channel-' + c"
            >
              <mat-icon class="channel-icon">{{ icons[c] }}</mat-icon>
              {{ t('circulars.channels.' + c) }}
            </mat-checkbox>
          }
        </div>
        <p class="hint">{{ t('circulars.channelHint') }}</p>

        <h3>{{ t('circulars.recipients') }}</h3>
        <form [formGroup]="form" class="fields">
          <mat-form-field>
            <mat-label>{{ t('circulars.fields.buildings') }}</mat-label>
            <mat-select formControlName="buildingIds" multiple data-testid="circular-buildings">
              @for (b of buildings(); track b.id) {
                <mat-option [value]="b.id">{{ b.name }}</mat-option>
              }
            </mat-select>
            <mat-hint>{{ t('circulars.scopeHint') }}</mat-hint>
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('circulars.fields.units') }}</mat-label>
            <mat-select formControlName="unitIds" multiple data-testid="circular-units">
              @for (u of units(); track u.id) {
                <mat-option [value]="u.id">{{ u.name }}</mat-option>
              }
            </mat-select>
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('circulars.fields.referenceDate') }}</mat-label>
            <input
              matInput
              [matDatepicker]="pickerReference"
              formControlName="referenceDate"
              data-testid="circular-reference-date"
            />
            <mat-datepicker-toggle matIconSuffix [for]="pickerReference" />
            <mat-datepicker #pickerReference />
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('circulars.fields.visibleFrom') }}</mat-label>
            <input
              matInput
              [matDatepicker]="pickerFrom"
              formControlName="visibleFrom"
              data-testid="circular-visible-from"
            />
            <mat-datepicker-toggle matIconSuffix [for]="pickerFrom" />
            <mat-datepicker #pickerFrom />
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('circulars.fields.visibleTo') }}</mat-label>
            <input
              matInput
              [matDatepicker]="pickerTo"
              formControlName="visibleTo"
              data-testid="circular-visible-to"
            />
            <mat-datepicker-toggle matIconSuffix [for]="pickerTo" />
            <mat-datepicker #pickerTo />
            <mat-hint>{{ t('circulars.visibleHint') }}</mat-hint>
          </mat-form-field>
          <mat-checkbox formControlName="includeOwners" data-testid="circular-owners">
            {{ t('circulars.fields.includeOwners') }}
          </mat-checkbox>
        </form>

        @if (preview(); as p) {
          <h3>{{ t('circulars.preview') }}</h3>
          <div class="preview" data-testid="circular-preview">
            <strong>{{ p.subject }}</strong>
            @for (paragraph of p.paragraphs; track $index) {
              <p>
                @for (span of paragraph.spans; track $index) {
                  @if (span.bold) {
                    <strong>{{ span.text }}</strong>
                  } @else {
                    {{ span.text }}
                  }
                }
              </p>
            }
          </div>
          @if (p.missing.length > 0) {
            <ot-notice tone="warning" data-testid="circular-missing">
              {{ t('circulars.missing', { names: p.missing.join(', ') }) }}
            </ot-notice>
          }
          <table class="households" data-testid="circular-households">
            @for (h of p.households; track $index) {
              <tr>
                <td>{{ h.name }} <ot-flag [language]="h.language" /></td>
                <td>
                  @for (c of h.channels; track c) {
                    <span [matTooltip]="t('circulars.channels.' + c)">
                      <mat-icon class="channel-icon">{{ icons[c] }}</mat-icon>
                    </span>
                  } @empty {
                    <span class="warning">{{ t('circulars.nothing') }}</span>
                  }
                </td>
              </tr>
            } @empty {
              <tr>
                <td class="warning">{{ t('circulars.noHouseholds') }}</td>
              </tr>
            }
          </table>
          @if (p.buildings.length > 0) {
            <p class="hint">{{ t('circulars.notices', { buildings: p.buildings.join(', ') }) }}</p>
          }
        }
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
        <button
          matButton
          type="button"
          data-testid="circular-preview-button"
          [disabled]="!ready()"
          disabledInteractive
          [matTooltip]="!busy() && !ready() ? t('circulars.chooseFirst') : ''"
          (click)="showPreview()"
        >
          <mat-icon>visibility</mat-icon>
          {{ t('circulars.showPreview') }}
        </button>
        <button
          matButton="filled"
          type="button"
          data-testid="circular-send"
          [disabled]="!ready()"
          disabledInteractive
          [matTooltip]="!busy() && !ready() ? t('circulars.chooseFirst') : ''"
          (click)="send()"
        >
          <mat-icon>send</mat-icon>
          {{ t('circulars.send') }}
        </button>
      </mat-dialog-actions>
    </ng-container>
  `,
})
export class CircularDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly transloco = inject(TranslocoService);
  private readonly dialogRef =
    inject<MatDialogRef<CircularDialog, CircularResponse | undefined>>(MatDialogRef);
  protected readonly data = inject<CircularDialogData>(MAT_DIALOG_DATA);

  protected readonly channelList = CIRCULAR_CHANNELS;
  protected readonly icons = CHANNEL_ICONS;
  protected readonly channels = signal<ReadonlySet<CircularChannel>>(new Set(CIRCULAR_CHANNELS));
  protected readonly templateId = signal<number | null>(null);
  protected readonly preview = signal<CircularPreviewResponse | null>(null);
  protected readonly busy = signal(false);

  protected readonly form = new FormGroup({
    propertyId: new FormControl<number | null>(this.data.propertyId ?? null, Validators.required),
    subject: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.maxLength(200)],
    }),
    body: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.maxLength(10000)],
    }),
    eventDate: new FormControl<string | null>(this.data.eventDate ?? null),
    fromTime: new FormControl(this.data.fromTime ?? '', { nonNullable: true }),
    toTime: new FormControl(this.data.toTime ?? '', { nonNullable: true }),
    place: new FormControl(this.data.place ?? '', {
      nonNullable: true,
      validators: Validators.maxLength(200),
    }),
    buildingIds: new FormControl<number[]>([], { nonNullable: true }),
    unitIds: new FormControl<number[]>([], { nonNullable: true }),
    referenceDate: new FormControl<string | null>(null),
    visibleFrom: new FormControl<string | null>(null),
    visibleTo: new FormControl<string | null>(null),
    includeOwners: new FormControl(false, { nonNullable: true }),
  });
  private readonly status = toSignal(this.form.statusChanges, { initialValue: this.form.status });
  private readonly propertyId = toSignal(this.form.controls.propertyId.valueChanges, {
    initialValue: this.form.controls.propertyId.value,
  });
  protected readonly ready = computed(
    () => !this.busy() && this.status() === 'VALID' && this.channels().size > 0,
  );

  private readonly allTemplates = resource({
    loader: () => this.api.invoke(listLetterTemplates),
  });
  /** The chosen template, for the field with its language flag. */
  protected readonly chosenTemplate = computed(() =>
    this.templates().find((tpl) => tpl.id === this.templateId()),
  );
  protected readonly templates = computed(() =>
    this.allTemplates.hasValue()
      ? this.allTemplates.value().filter((tpl) => tpl.active && tpl.category === 'CIRCULAR')
      : [],
  );
  private readonly propertyList = resource({
    loader: async () =>
      this.data.propertyId
        ? []
        : (await this.api.invoke(listProperties, { size: PROPERTIES_SHOWN, sort: 'name,asc' }))
            .items,
  });
  protected readonly properties = computed(() =>
    this.propertyList.hasValue() ? this.propertyList.value() : [],
  );
  private readonly unitList = resource({
    params: () => this.propertyId() ?? undefined,
    loader: ({ params }) => this.api.invoke(listUnits, { propertyId: params }),
  });
  protected readonly units = computed(() =>
    this.unitList.hasValue() ? this.unitList.value() : [],
  );
  private readonly property = resource({
    params: () => this.propertyId() ?? undefined,
    loader: ({ params }) => this.api.invoke(getProperty, { id: params }),
  });
  protected readonly buildings = computed(() =>
    this.property.hasValue() ? this.property.value().buildings : [],
  );
  private readonly bodyText = toSignal(this.form.controls.body.valueChanges, {
    initialValue: this.form.controls.body.value,
  });
  /** A text with "§" for a property outside Germany (decision 202, requirement 217). */
  protected readonly germanLegalText = computed(() =>
    germanLegalText(
      this.property.hasValue() ? this.property.value().jurisdiction : null,
      this.bodyText(),
    ),
  );

  constructor() {
    // The template of the request (or the general one) in the UI language, once the templates are there.
    effect(() => {
      const list = this.templates();
      if (list.length === 0 || this.templateId() !== null) {
        return;
      }
      const code = this.data.templateCode ?? 'CIRCULAR_GENERAL';
      const lang = this.transloco.getActiveLang();
      const chosen =
        list.find((tpl) => tpl.code === code && tpl.language === lang) ??
        list.find((tpl) => tpl.code === code) ??
        list[0];
      this.choose(chosen.id);
    });
    this.form.valueChanges.subscribe(() => this.preview.set(null));
  }

  protected choose(id: number): void {
    const template = this.templates().find((tpl) => tpl.id === id);
    if (template) {
      this.templateId.set(id);
      this.form.patchValue({ subject: template.subject, body: template.body });
    }
  }

  protected toggleChannel(channel: CircularChannel): void {
    const next = new Set(this.channels());
    if (next.has(channel)) {
      next.delete(channel);
    } else {
      next.add(channel);
    }
    this.channels.set(next);
    this.preview.set(null);
  }

  protected message(field: 'subject' | 'body') {
    return validationMessage(this.form.controls[field].errors);
  }

  private request(): CircularRequest {
    const v = this.form.getRawValue();
    return {
      propertyId: v.propertyId!,
      templateId: this.templateId() ?? undefined,
      subject: v.subject,
      body: v.body,
      eventDate: v.eventDate ?? undefined,
      fromTime: v.fromTime || undefined,
      toTime: v.toTime || undefined,
      place: v.place || undefined,
      referenceDate: v.referenceDate ?? undefined,
      visibleFrom: v.visibleFrom ?? undefined,
      visibleTo: v.visibleTo ?? undefined,
      channels: CIRCULAR_CHANNELS.filter((c) => this.channels().has(c)),
      includeOwners: v.includeOwners,
      buildingIds: v.buildingIds,
      unitIds: v.unitIds,
      appointmentId: this.data.appointmentId,
      inspectionId: this.data.inspectionId,
    };
  }

  protected async showPreview(): Promise<void> {
    this.busy.set(true);
    try {
      this.preview.set(await this.api.invoke(previewCircular, { body: this.request() }));
    } catch (error) {
      this.feedback.failed(error, this.form, () => this.allTemplates.reload());
    } finally {
      this.busy.set(false);
    }
  }

  protected async send(): Promise<void> {
    this.busy.set(true);
    try {
      const sent = await this.api.invoke(sendCircular, { body: this.request() });
      this.feedback.saved();
      this.dialogRef.close(sent);
    } catch (error) {
      this.feedback.failed(error, this.form, () => this.allTemplates.reload());
    } finally {
      this.busy.set(false);
    }
  }
}
