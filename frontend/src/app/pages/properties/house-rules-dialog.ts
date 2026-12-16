import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { TextFieldModule } from '@angular/cdk/text-field';
import { FormArray, FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import {
  MAT_DIALOG_DATA,
  MatDialog,
  MatDialogModule,
  MatDialogRef,
} from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective } from '@jsverse/transloco';

import {
  Api,
  HouseRulesDraftResponse,
  HouseRulesForm,
  HouseRulesRequest,
  HouseRulesSection,
  createHouseRules,
  previewHouseRules,
  proposeHouseRules,
} from '../../api';
import { confirm } from '../../core/dialog/confirm-dialog';
import { saveFile } from '../../core/files/save-file';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { validationMessage } from '../../core/forms/validation-messages';
import { Notice } from '../../core/layout/notice';

export interface HouseRulesDialogData {
  readonly propertyId: number;
  readonly form: HouseRulesForm;
  /** The valid-from date of the current version; a new one starts on or after it. */
  readonly currentFrom?: string;
  /** A version to revise (requirement 173): the dialog starts with its text. */
  readonly draft?: HouseRulesDraftResponse;
}

/** As the backend allows (requirement 173). */
const MAX_SECTIONS = 40;

type SectionGroup = FormGroup<{ title: FormControl<string>; text: FormControl<string> }>;

function sectionGroup(section: HouseRulesSection): SectionGroup {
  return new FormGroup({
    title: new FormControl(section.title, {
      nonNullable: true,
      validators: [Validators.required, Validators.pattern(/\S/), Validators.maxLength(200)],
    }),
    text: new FormControl(section.text, {
      nonNullable: true,
      validators: Validators.maxLength(10_000),
    }),
  });
}

const TIME = /^([01]\d|2[0-3]):[0-5]\d$/;

/** Today as ISO date in local time. */
function today(): string {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

/** The details of the form: blank texts left out. */
export function houseRulesForm(form: HouseRulesForm): HouseRulesForm {
  return Object.fromEntries(
    Object.entries(form).filter(([, v]) => !(typeof v === 'string' && v.trim() === '')),
  ) as unknown as HouseRulesForm;
}

/**
 * House rules of a property (requirements 079, 173): the property's details by topic, then the sample text by section
 * to edit (headings, paragraphs, lists), a PDF preview and a new version. A revised version starts with its text.
 */
@Component({
  selector: 'ot-house-rules-dialog',
  imports: [
    Notice,
    DATE_PICKER,
    ReactiveFormsModule,
    MatButtonModule,
    MatCheckboxModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MatIconModule,
    MatTooltipModule,
    TextFieldModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: '../leases/lease-dialogs.scss',
  template: `
    <ng-container *transloco="let t; read: 'houseRules'">
      <h2 mat-dialog-title>
        {{ t(step() === 'form' ? 'dialogTitle' : 'editTitle') }}
      </h2>
      <mat-dialog-content class="content">
        @if (step() === 'form') {
          <!-- Step 1 (requirement 079): the property's details by topic. -->
          <form [formGroup]="form" id="house-rules-form" (ngSubmit)="next()">
            <p class="hint">{{ t('formHint') }}</p>

            <h3>{{ t('topics.quiet') }}</h3>
            <div class="row">
              <mat-form-field>
                <mat-label>{{ t('fields.quietNightFrom') }}</mat-label>
                <input matInput formControlName="quietNightFrom" data-testid="hr-night-from" />
              </mat-form-field>
              <mat-form-field>
                <mat-label>{{ t('fields.quietNightTo') }}</mat-label>
                <input matInput formControlName="quietNightTo" data-testid="hr-night-to" />
              </mat-form-field>
            </div>
            <mat-checkbox formControlName="middayRest" data-testid="hr-midday">
              {{ t('fields.middayRest') }}
            </mat-checkbox>
            @if (form.controls.middayRest.value) {
              <div class="row">
                <mat-form-field>
                  <mat-label>{{ t('fields.middayFrom') }}</mat-label>
                  <input matInput formControlName="middayFrom" />
                </mat-form-field>
                <mat-form-field>
                  <mat-label>{{ t('fields.middayTo') }}</mat-label>
                  <input matInput formControlName="middayTo" />
                </mat-form-field>
              </div>
            }

            <h3>{{ t('topics.cleaning') }}</h3>
            <div class="row">
              <mat-form-field>
                <mat-label>{{ t('fields.cleaning') }}</mat-label>
                <mat-select formControlName="cleaning" data-testid="hr-cleaning">
                  @for (d of duties; track d) {
                    @if (d !== 'NONE') {
                      <mat-option [value]="d">{{ t('duties.' + d) }}</mat-option>
                    }
                  }
                </mat-select>
              </mat-form-field>
              <mat-form-field>
                <mat-label>{{ t('fields.winterService') }}</mat-label>
                <mat-select formControlName="winterService" data-testid="hr-winter">
                  @for (d of duties; track d) {
                    <mat-option [value]="d">{{ t('winter.' + d) }}</mat-option>
                  }
                </mat-select>
              </mat-form-field>
            </div>

            <h3>{{ t('topics.waste') }}</h3>
            <mat-form-field>
              <mat-label>{{ t('fields.wasteLocation') }}</mat-label>
              <input matInput formControlName="wasteLocation" data-testid="hr-waste" />
            </mat-form-field>
            <mat-checkbox formControlName="wasteSeparation">{{
              t('fields.wasteSeparation')
            }}</mat-checkbox>
            <mat-form-field>
              <mat-label>{{ t('fields.bulkyWaste') }}</mat-label>
              <input matInput formControlName="bulkyWaste" />
            </mat-form-field>

            <h3>{{ t('topics.laundry') }}</h3>
            <div class="row">
              <mat-form-field>
                <mat-label>{{ t('fields.laundryRoom') }}</mat-label>
                <input matInput formControlName="laundryRoom" />
              </mat-form-field>
              <mat-form-field>
                <mat-label>{{ t('fields.dryingRoom') }}</mat-label>
                <input matInput formControlName="dryingRoom" />
              </mat-form-field>
            </div>
            <mat-checkbox formControlName="balconyDrying">{{
              t('fields.balconyDrying')
            }}</mat-checkbox>

            <h3>{{ t('topics.balcony') }}</h3>
            <mat-form-field>
              <mat-label>{{ t('fields.grilling') }}</mat-label>
              <mat-select formControlName="grilling" data-testid="hr-grilling">
                @for (g of grillings; track g) {
                  <mat-option [value]="g">{{ t('grilling.' + g) }}</mat-option>
                }
              </mat-select>
            </mat-form-field>

            <h3>{{ t('topics.places') }}</h3>
            <mat-form-field>
              <mat-label>{{ t('fields.playAreas') }}</mat-label>
              <input matInput formControlName="playAreas" />
            </mat-form-field>
            <div class="row">
              <mat-form-field>
                <mat-label>{{ t('fields.bicycles') }}</mat-label>
                <input matInput formControlName="bicycles" />
              </mat-form-field>
              <mat-form-field>
                <mat-label>{{ t('fields.parking') }}</mat-label>
                <input matInput formControlName="parking" />
              </mat-form-field>
            </div>
            <mat-checkbox formControlName="frontDoorLockedAtNight">
              {{ t('fields.frontDoorLockedAtNight') }}
            </mat-checkbox>

            <h3>{{ t('topics.contacts') }}</h3>
            <p class="hint">{{ t('contactsHint') }}</p>
            <mat-form-field>
              <mat-label>{{ t('fields.caretaker') }}</mat-label>
              <input matInput formControlName="caretaker" data-testid="hr-caretaker" />
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('fields.emergency') }}</mat-label>
              <input matInput formControlName="emergency" />
            </mat-form-field>

            <h3>{{ t('topics.additions') }}</h3>
            <mat-form-field>
              <mat-label>{{ t('fields.additions') }}</mat-label>
              <textarea matInput rows="4" formControlName="additions"></textarea>
            </mat-form-field>

            @if (invalid()) {
              <ot-notice tone="error" role="alert">{{ t('invalid') }}</ot-notice>
            }
          </form>
        } @else {
          <!-- Step 2 (requirement 173): the text by section, to edit; the notes only here (decision 463). -->
          <div class="notes" role="note" data-testid="hr-notes">
            @for (note of notes(); track $index) {
              <p>{{ note }}</p>
            }
          </div>
          <p class="hint">{{ t('editHint') }}</p>
          <form [formGroup]="text" id="house-rules-text" (ngSubmit)="save()">
            <ol class="sections" formArrayName="sections">
              @for (section of text.controls.sections.controls; track section; let i = $index) {
                <li class="section" [formGroupName]="i" [attr.data-testid]="'hr-section-' + i">
                  <div class="section-head">
                    <mat-form-field class="title-field">
                      <mat-label>{{ t('sectionTitle') }}</mat-label>
                      <input
                        matInput
                        formControlName="title"
                        [attr.data-testid]="'hr-section-title-' + i"
                      />
                      @if (section.controls.title.hasError('required')) {
                        <mat-error>{{ t('sectionTitleRequired') }}</mat-error>
                      }
                    </mat-form-field>
                    <button
                      matIconButton
                      type="button"
                      [disabled]="i === 0"
                      [attr.aria-label]="t('moveUp')"
                      [matTooltip]="t('moveUp')"
                      (click)="move(i, -1)"
                    >
                      <mat-icon>arrow_upward</mat-icon>
                    </button>
                    <button
                      matIconButton
                      type="button"
                      [disabled]="i === text.controls.sections.length - 1"
                      [attr.aria-label]="t('moveDown')"
                      [matTooltip]="t('moveDown')"
                      (click)="move(i, 1)"
                    >
                      <mat-icon>arrow_downward</mat-icon>
                    </button>
                    <button
                      matIconButton
                      type="button"
                      [disabled]="text.controls.sections.length === 1"
                      disabledInteractive
                      [attr.aria-label]="t('removeSection')"
                      [matTooltip]="
                        text.controls.sections.length === 1
                          ? t('oneSectionNeeded')
                          : t('removeSection')
                      "
                      (click)="remove(i)"
                      [attr.data-testid]="'hr-section-remove-' + i"
                    >
                      <mat-icon>delete</mat-icon>
                    </button>
                  </div>
                  <mat-form-field>
                    <mat-label>{{ t('sectionText') }}</mat-label>
                    <textarea
                      matInput
                      cdkTextareaAutosize
                      cdkAutosizeMinRows="3"
                      formControlName="text"
                      [attr.data-testid]="'hr-section-text-' + i"
                    ></textarea>
                  </mat-form-field>
                </li>
              }
            </ol>
            <button
              matButton
              type="button"
              [disabled]="text.controls.sections.length >= maxSections"
              disabledInteractive
              [matTooltip]="
                text.controls.sections.length >= maxSections
                  ? t('maxSectionsReached', { max: maxSections })
                  : ''
              "
              (click)="add()"
              data-testid="hr-section-add"
            >
              <mat-icon>add</mat-icon>
              {{ t('addSection') }}
            </button>
            <mat-form-field class="valid-from">
              <mat-label>{{ t('fields.validFrom') }}</mat-label>
              <input
                matInput
                [matDatepicker]="pickerValidFrom"
                formControlName="validFrom"
                data-testid="hr-valid-from"
              />
              <mat-datepicker-toggle matIconSuffix [for]="pickerValidFrom" />
              <mat-datepicker #pickerValidFrom />
              @if (message(); as m) {
                <mat-error *transloco="let tr">{{ tr(m.key, m.params) }}</mat-error>
              }
            </mat-form-field>
            @if (invalid()) {
              <ot-notice tone="error" role="alert">{{ t('invalidText') }}</ot-notice>
            }
          </form>
        }
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        @if (step() === 'form') {
          <button matButton type="button" mat-dialog-close>{{ t('cancel') }}</button>
          <button
            matButton="filled"
            type="submit"
            form="house-rules-form"
            [disabled]="busy()"
            data-testid="hr-next"
          >
            {{ t('next') }}
          </button>
        } @else {
          <button matButton type="button" (click)="back()" data-testid="hr-back">
            {{ t('back') }}
          </button>
          <span class="spacer"></span>
          <button matButton type="button" mat-dialog-close>{{ t('cancel') }}</button>
          <button
            matButton
            type="button"
            [disabled]="busy()"
            (click)="preview()"
            data-testid="hr-preview"
          >
            {{ t('preview') }}
          </button>
          <button
            matButton="filled"
            type="submit"
            form="house-rules-text"
            [disabled]="busy()"
            data-testid="hr-save"
          >
            {{ t('save') }}
          </button>
        }
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    h3 {
      font: var(--mat-sys-title-small);
      margin: var(--ot-space-3) 0 var(--ot-space-1);
    }
    .notes {
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: 8px;
      padding: var(--ot-space-2) var(--ot-space-3);
      margin-bottom: var(--ot-space-2);
      font: var(--mat-sys-body-small);
      color: var(--mat-sys-on-surface-variant);
    }
    .notes p {
      margin: 0 0 var(--ot-space-1);
    }
    .sections {
      list-style: none;
      margin: 0;
      padding: 0;
    }
    .section {
      display: flex;
      flex-direction: column;
      padding: var(--ot-space-2) 0;
      border-bottom: 1px solid var(--mat-sys-outline-variant);
    }
    .section-head {
      display: flex;
      align-items: flex-start;
      gap: var(--ot-space-1);
    }
    .title-field {
      flex: 1;
      min-width: 0;
    }
    .valid-from {
      margin-top: var(--ot-space-3);
    }
    .spacer {
      flex: 1;
    }
  `,
})
export class HouseRulesDialog {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly feedback = inject(SaveFeedback);
  private readonly ref = inject<MatDialogRef<HouseRulesDialog, boolean>>(MatDialogRef);
  protected readonly data = inject<HouseRulesDialogData>(MAT_DIALOG_DATA);

  protected readonly duties = ['SERVICE', 'ROTA', 'NONE'] as const;
  protected readonly grillings = ['ELECTRIC_ONLY', 'ALLOWED', 'NOT_ALLOWED'] as const;
  protected readonly maxSections = MAX_SECTIONS;
  protected readonly busy = signal(false);
  protected readonly invalid = signal(false);
  /** The details first; a revised version starts with its text (requirement 173). */
  protected readonly step = signal<'form' | 'text'>(this.data.draft ? 'text' : 'form');
  protected readonly notes = signal<readonly string[]>(this.data.draft?.notes ?? []);

  private readonly f = this.data.draft?.form ?? this.data.form;
  private readonly time = [Validators.required, Validators.pattern(TIME)];
  protected readonly form = new FormGroup({
    quietNightFrom: new FormControl(this.f.quietNightFrom, {
      nonNullable: true,
      validators: this.time,
    }),
    quietNightTo: new FormControl(this.f.quietNightTo, {
      nonNullable: true,
      validators: this.time,
    }),
    middayRest: new FormControl(this.f.middayRest, { nonNullable: true }),
    middayFrom: new FormControl(this.f.middayFrom ?? '13:00', {
      nonNullable: true,
      validators: Validators.pattern(TIME),
    }),
    middayTo: new FormControl(this.f.middayTo ?? '15:00', {
      nonNullable: true,
      validators: Validators.pattern(TIME),
    }),
    cleaning: new FormControl(this.f.cleaning, { nonNullable: true }),
    winterService: new FormControl(this.f.winterService, { nonNullable: true }),
    wasteLocation: new FormControl(this.f.wasteLocation ?? '', { nonNullable: true }),
    wasteSeparation: new FormControl(this.f.wasteSeparation, { nonNullable: true }),
    bulkyWaste: new FormControl(this.f.bulkyWaste ?? '', { nonNullable: true }),
    laundryRoom: new FormControl(this.f.laundryRoom ?? '', { nonNullable: true }),
    dryingRoom: new FormControl(this.f.dryingRoom ?? '', { nonNullable: true }),
    balconyDrying: new FormControl(this.f.balconyDrying, { nonNullable: true }),
    grilling: new FormControl(this.f.grilling, { nonNullable: true }),
    playAreas: new FormControl(this.f.playAreas ?? '', { nonNullable: true }),
    bicycles: new FormControl(this.f.bicycles ?? '', { nonNullable: true }),
    parking: new FormControl(this.f.parking ?? '', { nonNullable: true }),
    frontDoorLockedAtNight: new FormControl(this.f.frontDoorLockedAtNight, { nonNullable: true }),
    caretaker: new FormControl(this.f.caretaker ?? '', { nonNullable: true }),
    emergency: new FormControl(this.f.emergency ?? '', { nonNullable: true }),
    additions: new FormControl(this.f.additions ?? '', { nonNullable: true }),
  });

  protected readonly text = new FormGroup({
    sections: new FormArray<SectionGroup>((this.data.draft?.sections ?? []).map(sectionGroup)),
    validFrom: new FormControl(
      this.data.currentFrom && this.data.currentFrom > today() ? this.data.currentFrom : today(),
      { nonNullable: true, validators: Validators.required },
    ),
  });

  protected message() {
    return validationMessage(this.text.controls.validFrom.errors);
  }

  private formValue(): HouseRulesForm {
    return houseRulesForm(this.form.getRawValue() as HouseRulesForm);
  }

  /** Step 1 → 2: the sample text of the details, by section. */
  protected async next(): Promise<void> {
    this.invalid.set(this.form.invalid);
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    this.busy.set(true);
    try {
      const proposal = await this.api.invoke(proposeHouseRules, {
        propertyId: this.data.propertyId,
        body: { form: this.formValue() },
      });
      const sections = this.text.controls.sections;
      sections.clear();
      proposal.sections.forEach((section) => sections.push(sectionGroup(section)));
      this.notes.set(proposal.notes);
      this.text.markAsPristine();
      this.step.set('text');
    } catch (error) {
      this.feedback.failed(error, this.form, () => this.ref.close(true));
    } finally {
      this.busy.set(false);
    }
  }

  /** Step 2 → 1: the edited text is replaced by a new sample on "Next", so ask first (decision 464). */
  protected async back(): Promise<void> {
    if (
      this.text.controls.sections.dirty &&
      !(await confirm(this.dialog, {
        titleKey: 'houseRules.backTitle',
        messageKey: 'houseRules.backMessage',
        confirmKey: 'houseRules.backConfirm',
      }))
    ) {
      return;
    }
    this.invalid.set(false);
    this.step.set('form');
  }

  protected add(): void {
    const sections = this.text.controls.sections;
    sections.push(sectionGroup({ title: '', text: '' }));
    sections.markAsDirty();
  }

  protected remove(index: number): void {
    const sections = this.text.controls.sections;
    sections.removeAt(index);
    sections.markAsDirty();
  }

  protected move(index: number, by: -1 | 1): void {
    const sections = this.text.controls.sections;
    const section = sections.at(index);
    sections.removeAt(index);
    sections.insert(index + by, section);
    sections.markAsDirty();
  }

  private request(): HouseRulesRequest | null {
    this.invalid.set(this.text.invalid);
    if (this.text.invalid) {
      this.text.markAllAsTouched();
      return null;
    }
    const { validFrom, sections } = this.text.getRawValue();
    return {
      form: this.formValue(),
      sections: sections.map(({ title, text }) => ({ title: title.trim(), text: text.trim() })),
      validFrom,
    };
  }

  protected async preview(): Promise<void> {
    const body = this.request();
    if (!body) {
      return;
    }
    this.busy.set(true);
    try {
      const pdf = await this.api.invoke(previewHouseRules, {
        propertyId: this.data.propertyId,
        body,
      });
      saveFile(pdf as Blob, 'Hausordnung-Vorschau.pdf');
    } catch (error) {
      this.feedback.failed(error, this.text, () => this.ref.close(true));
    } finally {
      this.busy.set(false);
    }
  }

  protected async save(): Promise<void> {
    const body = this.request();
    if (!body) {
      return;
    }
    this.busy.set(true);
    try {
      await this.api.invoke(createHouseRules, { propertyId: this.data.propertyId, body });
      this.feedback.saved();
      this.ref.close(true);
    } catch (error) {
      this.feedback.failed(error, this.text, () => this.ref.close(true));
    } finally {
      this.busy.set(false);
    }
  }
}
