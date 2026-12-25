import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  inject,
  OnInit,
  resource,
  signal,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatAutocompleteModule } from '@angular/material/autocomplete';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatChipsModule } from '@angular/material/chips';
import {
  MAT_DIALOG_DATA,
  MatDialog,
  MatDialogModule,
  MatDialogRef,
} from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';

import {
  Api,
  LinkDto,
  NoteRequest,
  NoteResponse,
  attachEml,
  createNote,
  createTask,
  getNote,
  listContactLeases,
  listProperties,
  readEml,
  updateNote,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { ContactOption, contactName, contactSuggestions } from '../../core/contacts/contact-search';
import { dialogSize } from '../../core/dialog/dialog-size';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { validationMessage } from '../../core/forms/validation-messages';
import { Notice } from '../../core/layout/notice';

type NoteKind = NoteRequest['kind'];
type Direction = NonNullable<NoteRequest['direction']>;
export const NOTE_KINDS: readonly NoteKind[] = ['CALL', 'EMAIL', 'MEETING', 'OTHER'];

/** An object a note can concern, with its name. */
export interface NoteLinkOption {
  readonly link: LinkDto;
  readonly label: string;
}

export interface NoteDialogData {
  /** The note to change; a new note otherwise. */
  readonly note?: NoteResponse;
  /** Objects of a new note, e.g. the contact of the page. */
  readonly links?: readonly NoteLinkOption[];
  /** Further objects offered, e.g. the tenants and the property of a lease. */
  readonly proposals?: readonly NoteLinkOption[];
  /** An email to take over (requirement 159), e.g. from the inbox; read as if it had been chosen. */
  readonly eml?: File;
  /** One of several emails taken over one after the other (requirement 218): offers "Skip". */
  readonly sequence?: { readonly index: number; readonly count: number };
}

/** What the dialog did: the stored note and the attachments of an email that were not taken over. */
export interface NoteDialogResult {
  readonly note: NoteResponse;
  readonly unsupported: readonly string[];
}

/** In a sequence of emails (requirement 218): saved, skipped, or cancelled (undefined, stops the rest). */
export type NoteSequenceResult = NoteDialogResult | 'skip' | undefined;

/**
 * First and last name from the display name of an email's sender (requirement 218): all words but the last are the
 * first name, the last word is the last name; a single word is the last name. An address is no name.
 */
export function senderName(name: string | undefined | null): {
  firstName?: string;
  lastName?: string;
} {
  const words = (name ?? '')
    .replace(/["']/g, '')
    .trim()
    .split(/\s+/)
    .filter((w) => w.length > 0);
  if (words.length === 0 || words.some((w) => w.includes('@'))) {
    return {};
  }
  const lastName = words.at(-1)!.slice(0, 100);
  return words.length === 1
    ? { lastName }
    : { firstName: words.slice(0, -1).join(' ').slice(0, 100), lastName };
}

/** Two links are equal when they name the same object. */
export function sameLink(a: LinkDto, b: LinkDto): boolean {
  return (
    (a.propertyId ?? null) === (b.propertyId ?? null) &&
    (a.unitId ?? null) === (b.unitId ?? null) &&
    (a.contactId ?? null) === (b.contactId ?? null) &&
    (a.leaseId ?? null) === (b.leaseId ?? null)
  );
}

/** Local date (YYYY-MM-DD) and time (HH:MM) of an instant, for the fields. */
function localParts(instant: Date): { date: string; time: string } {
  const pad = (n: number) => String(n).padStart(2, '0');
  return {
    date: `${instant.getFullYear()}-${pad(instant.getMonth() + 1)}-${pad(instant.getDate())}`,
    time: `${pad(instant.getHours())}:${pad(instant.getMinutes())}`,
  };
}

/**
 * Records a call, email or conversation (requirement 093): kind, direction, time, subject and text, the objects it
 * concerns, optionally a follow-up task; an email can be read from a `.eml` file, which is stored with the note.
 */
@Component({
  selector: 'ot-note-dialog',
  imports: [
    Notice,
    DATE_PICKER,
    MatAutocompleteModule,
    MatButtonModule,
    MatButtonToggleModule,
    MatCheckboxModule,
    MatChipsModule,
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
    <ng-container *transloco="let t">
      <h2 mat-dialog-title data-testid="note-dialog-title">
        @if (data.sequence; as sequence) {
          {{
            t('communication.dialog.sequenceTitle', {
              index: sequence.index,
              count: sequence.count,
            })
          }}
        } @else {
          {{ t(data.note ? 'communication.dialog.editTitle' : 'communication.dialog.newTitle') }}
        }
      </h2>
      <mat-dialog-content class="content" [formGroup]="form">
        @if (!data.note) {
          <div
            class="drop-zone"
            [class.active]="dragging()"
            data-testid="note-eml-drop"
            (dragover)="$event.preventDefault(); dragging.set(true)"
            (dragleave)="dragging.set(false)"
            (drop)="drop($event)"
          >
            <mat-icon>mail</mat-icon>
            <span>{{ emlName() ?? t('communication.dialog.emlHint') }}</span>
            <input
              #emlInput
              type="file"
              hidden
              accept=".eml,message/rfc822"
              data-testid="note-eml-input"
              (change)="chooseEml($any($event.target).files); emlInput.value = ''"
            />
            <button matButton type="button" (click)="emlInput.click()">
              {{ t('communication.dialog.chooseEml') }}
            </button>
          </div>
          @if (existingNote(); as existing) {
            <!-- Requirement 218, decision 621: saving a second time stays possible. -->
            <ot-notice tone="info" role="status" data-testid="note-eml-existing">
              {{ t('communication.dialog.alreadyTakenOver') }}
              <button
                matButton
                type="button"
                data-testid="note-eml-open-existing"
                (click)="openExisting(existing)"
              >
                {{ t('communication.dialog.openEntry') }}
              </button>
            </ot-notice>
          }
          @if (emlError()) {
            <ot-notice tone="error" role="alert" data-testid="note-eml-error">
              {{ t('communication.dialog.emlUnreadable') }}
            </ot-notice>
          }
          @if (emlUnsupported().length > 0) {
            <p class="hint" data-testid="note-eml-unsupported">
              {{
                t('communication.dialog.attachmentsSkipped', { names: emlUnsupported().join(', ') })
              }}
            </p>
          }
        }

        <div class="row">
          <mat-form-field>
            <mat-label>{{ t('communication.fields.kind') }}</mat-label>
            <mat-select formControlName="kind" data-testid="note-kind">
              @for (k of kinds; track k) {
                <mat-option [value]="k" [attr.data-testid]="'note-kind-' + k">{{
                  t('communication.kinds.' + k)
                }}</mat-option>
              }
            </mat-select>
          </mat-form-field>
          @if (hasDirection()) {
            <mat-button-toggle-group
              formControlName="direction"
              [attr.aria-label]="t('communication.fields.direction')"
              data-testid="note-direction"
            >
              <mat-button-toggle value="IN">{{
                t('communication.directions.IN')
              }}</mat-button-toggle>
              <mat-button-toggle value="OUT">{{
                t('communication.directions.OUT')
              }}</mat-button-toggle>
            </mat-button-toggle-group>
          }
        </div>
        <div class="row">
          <mat-form-field>
            <mat-label>{{ t('communication.fields.date') }}</mat-label>
            <input
              matInput
              [matDatepicker]="datePicker"
              formControlName="date"
              data-testid="note-date"
            />
            <mat-datepicker-toggle matIconSuffix [for]="datePicker" />
            <mat-datepicker #datePicker />
          </mat-form-field>
          <mat-form-field class="time">
            <mat-label>{{ t('communication.fields.time') }}</mat-label>
            <input
              matInput
              inputmode="numeric"
              placeholder="HH:MM"
              maxlength="5"
              formControlName="time"
              data-testid="note-time"
            />
            @if (form.controls.time.invalid) {
              <mat-error>{{ t('communication.dialog.timeFormat') }}</mat-error>
            }
          </mat-form-field>
        </div>
        <mat-form-field>
          <mat-label>{{ t('communication.fields.subject') }}</mat-label>
          <input matInput maxlength="200" formControlName="subject" data-testid="note-subject" />
          @if (message('subject'); as m) {
            <mat-error>{{ t(m.key, m.params) }}</mat-error>
          }
        </mat-form-field>
        @if (form.controls.kind.value === 'EMAIL') {
          <div class="row">
            <mat-form-field>
              <mat-label>{{ t('communication.fields.emailFrom') }}</mat-label>
              <input
                matInput
                maxlength="500"
                formControlName="emailFrom"
                data-testid="note-email-from"
              />
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('communication.fields.emailTo') }}</mat-label>
              <input
                matInput
                maxlength="500"
                formControlName="emailTo"
                data-testid="note-email-to"
              />
            </mat-form-field>
          </div>
        }
        <mat-form-field>
          <mat-label>{{ t('communication.fields.body') }}</mat-label>
          <textarea
            matInput
            rows="6"
            maxlength="10000"
            formControlName="body"
            data-testid="note-body"
          ></textarea>
        </mat-form-field>

        <h3>{{ t('communication.dialog.concerns') }}</h3>
        <mat-chip-set
          [attr.aria-label]="t('communication.dialog.concerns')"
          data-testid="note-links"
        >
          @for (l of links(); track $index) {
            <mat-chip (removed)="removeLink(l)">
              {{ l.label }}
              <button
                matChipRemove
                [attr.aria-label]="t('communication.dialog.remove', { name: l.label })"
              >
                <mat-icon>cancel</mat-icon>
              </button>
            </mat-chip>
          }
        </mat-chip-set>
        @if (links().length === 0) {
          <ot-notice tone="error" role="alert">{{ t('communication.dialog.noLinks') }}</ot-notice>
        }
        @if (unknownSender(); as sender) {
          <!-- Requirement 218: an email from an address no contact has. -->
          <ot-notice tone="info" data-testid="note-unknown-sender">
            {{ t('communication.dialog.unknownSender', { address: sender.address }) }}
            @if (currentUser.canEditMasterData()) {
              <button
                matButton
                type="button"
                data-testid="note-create-contact"
                (click)="createContact(sender)"
              >
                <mat-icon>person_add</mat-icon>{{ t('communication.dialog.createContact') }}
              </button>
            }
          </ot-notice>
        }
        @if (offered().length > 0) {
          <p class="hint">{{ t('communication.dialog.alsoConcerns') }}</p>
          <mat-chip-set data-testid="note-proposals">
            @for (p of offered(); track $index) {
              <mat-chip
                class="proposal"
                (click)="addLink(p)"
                [attr.data-testid]="'note-proposal-' + $index"
              >
                <mat-icon matChipAvatar>add</mat-icon>
                {{ p.label }}
              </mat-chip>
            }
          </mat-chip-set>
        }
        <div class="row">
          <mat-form-field>
            <mat-label>{{ t('communication.dialog.addContact') }}</mat-label>
            <input
              matInput
              [formControl]="contactSearch"
              [matAutocomplete]="contactAuto"
              data-testid="note-contact-search"
            />
            <mat-autocomplete
              #contactAuto="matAutocomplete"
              [displayWith]="contactName"
              (optionSelected)="addContact($event.option.value)"
            >
              @for (c of suggestions(); track c.id) {
                <mat-option [value]="c">{{ c.displayName }}</mat-option>
              }
            </mat-autocomplete>
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('communication.dialog.addProperty') }}</mat-label>
            <mat-select (valueChange)="addProperty($event)" data-testid="note-property">
              @for (p of properties(); track p.id) {
                <mat-option [value]="p">{{ p.name }}</mat-option>
              }
            </mat-select>
          </mat-form-field>
        </div>

        @if (!data.note) {
          <mat-checkbox formControlName="followUp" data-testid="note-follow-up">{{
            t('communication.dialog.followUp')
          }}</mat-checkbox>
          @if (form.controls.followUp.value) {
            <div class="row">
              <mat-form-field>
                <mat-label>{{ t('communication.dialog.taskTitle') }}</mat-label>
                <input
                  matInput
                  maxlength="200"
                  formControlName="taskTitle"
                  data-testid="note-task-title"
                />
              </mat-form-field>
              <mat-form-field>
                <mat-label>{{ t('communication.dialog.taskDue') }}</mat-label>
                <input
                  matInput
                  [matDatepicker]="duePicker"
                  formControlName="taskDue"
                  data-testid="note-task-due"
                />
                <mat-datepicker-toggle matIconSuffix [for]="duePicker" />
                <mat-datepicker #duePicker />
              </mat-form-field>
            </div>
          }
        }
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button matButton type="button" mat-dialog-close data-testid="note-cancel">
          {{ t('common.cancel') }}
        </button>
        @if (data.sequence) {
          <button matButton type="button" data-testid="note-skip" (click)="skip()">
            {{ t('communication.dialog.skip') }}
          </button>
        }
        <button
          matButton="filled"
          type="button"
          [disabled]="saving() || links().length === 0"
          data-testid="note-save"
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
      min-width: min(40rem, 80vw);
    }
    .content > * {
      flex-shrink: 0;
    }
    .row {
      display: flex;
      flex-wrap: wrap;
      gap: 0 var(--ot-space-4);
      align-items: baseline;
    }
    .row > mat-form-field {
      flex: 1 1 14rem;
    }
    .row > .time {
      flex: 0 1 9rem;
    }
    h3 {
      margin: var(--ot-space-3) 0 var(--ot-space-1);
      font: var(--mat-sys-title-small);
    }
    .drop-zone {
      display: flex;
      align-items: center;
      gap: var(--ot-space-3);
      padding: var(--ot-space-3) var(--ot-space-4);
      margin-bottom: var(--ot-space-3);
      border: 1px dashed var(--mat-sys-outline);
      border-radius: 0.5rem;
    }
    .drop-zone span {
      flex: 1;
      overflow-wrap: anywhere;
    }
    .drop-zone.active {
      background: var(--mat-sys-surface-container-high);
    }
    .proposal {
      cursor: pointer;
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class NoteDialog implements OnInit {
  private readonly api = inject(Api);
  private readonly dialogRef = inject(MatDialogRef<NoteDialog, NoteDialogResult | 'skip'>);
  private readonly dialog = inject(MatDialog);
  private readonly feedback = inject(SaveFeedback);
  protected readonly currentUser = inject(CurrentUserService);
  protected readonly data = inject<NoteDialogData>(MAT_DIALOG_DATA);

  protected readonly kinds = NOTE_KINDS;
  protected readonly contactName = contactName;
  private readonly start = localParts(
    this.data.note ? new Date(this.data.note.occurredAt) : new Date(),
  );

  protected readonly form = new FormGroup({
    kind: new FormControl<NoteKind>(this.data.note?.kind ?? 'CALL', { nonNullable: true }),
    direction: new FormControl<Direction | null>(this.data.note?.direction ?? 'IN'),
    date: new FormControl(this.start.date, { nonNullable: true, validators: Validators.required }),
    time: new FormControl(this.start.time, {
      nonNullable: true,
      validators: [Validators.required, Validators.pattern(/^([01]?\d|2[0-3]):[0-5]\d$/)],
    }),
    subject: new FormControl(this.data.note?.subject ?? '', {
      nonNullable: true,
      validators: [Validators.required, Validators.maxLength(200)],
    }),
    body: new FormControl(this.data.note?.body ?? '', { nonNullable: true }),
    emailFrom: new FormControl(this.data.note?.emailFrom ?? '', { nonNullable: true }),
    emailTo: new FormControl(this.data.note?.emailTo ?? '', { nonNullable: true }),
    followUp: new FormControl(false, { nonNullable: true }),
    taskTitle: new FormControl('', { nonNullable: true }),
    taskDue: new FormControl('', { nonNullable: true }),
  });
  private readonly kind = toSignal(this.form.controls.kind.valueChanges, {
    initialValue: this.form.controls.kind.value,
  });
  protected readonly hasDirection = computed(
    () => this.kind() === 'CALL' || this.kind() === 'EMAIL',
  );

  protected readonly links = signal<readonly NoteLinkOption[]>(
    this.data.note
      ? this.data.note.links.map((l) => ({ link: l.link, label: l.label }))
      : (this.data.links ?? []),
  );
  protected readonly dragging = signal(false);

  /** Taking over an email: the single matching contact, then its single current lease and property, are chosen. */
  private autoFill = false;

  constructor() {
    if (this.data.eml) {
      this.autoFill = true;
    }
    effect(() => {
      if (!this.autoFill || !this.contactLeases.hasValue() || this.contactLeases.isLoading()) {
        return;
      }
      const options = this.contactLeases.value();
      if (options.length > 0) {
        this.autoFill = false;
        if (options.filter((o) => o.link.leaseId).length === 1) {
          options.forEach((option) => this.addLink(option));
        }
      }
    });
  }

  ngOnInit(): void {
    if (this.data.eml) {
      void this.chooseEml([this.data.eml]);
    }
  }
  protected readonly emlName = signal<string | null>(null);
  private eml: File | null = null;
  protected readonly emlError = signal(false);
  protected readonly emlUnsupported = signal<readonly string[]>([]);
  /** The note that already keeps the chosen email (same Message-ID). */
  protected readonly existingNote = signal<number | null>(null);
  private readonly emailContacts = signal<readonly NoteLinkOption[]>([]);
  /** The sender of the email when no contact has its address (requirement 218). */
  protected readonly unknownSender = signal<{ address: string; name: string | null } | null>(null);
  protected readonly saving = signal(false);

  protected readonly contactSearch = new FormControl<ContactOption | string | null>(null);
  protected readonly suggestions = contactSuggestions(
    toSignal(this.contactSearch.valueChanges, { initialValue: null }),
  );
  private readonly propertyList = resource({
    loader: () => this.api.invoke(listProperties, { size: 100, sort: 'name' }),
  });
  protected readonly properties = computed(() =>
    this.propertyList.hasValue() ? this.propertyList.value().items : [],
  );

  /** The leases of the chosen contacts with their properties, offered as further objects. */
  private readonly contactLeases = resource({
    params: () => ({
      contacts: this.links()
        .map((l) => l.link.contactId)
        .filter((id): id is number => id !== undefined && id !== null),
    }),
    loader: async ({ params }) => {
      const options: NoteLinkOption[] = [];
      for (const contactId of params.contacts.slice(0, 5)) {
        const leases = await this.api.invoke(listContactLeases, { contactId });
        for (const lease of leases.filter((l) => l.status !== 'DRAFT' && l.status !== 'ENDED')) {
          options.push(
            {
              link: { leaseId: lease.id },
              label: `${lease.reference ?? '#' + lease.id} · ${lease.unitNames.join(', ')}`,
            },
            { link: { propertyId: lease.propertyId }, label: lease.propertyName },
          );
        }
      }
      return options;
    },
  });

  /** Proposals not chosen yet: from the page, the contacts of an email and the leases of the contacts. */
  protected readonly offered = computed(() => {
    const all = [
      ...(this.data.proposals ?? []),
      ...this.emailContacts(),
      ...(this.contactLeases.hasValue() ? this.contactLeases.value() : []),
    ];
    const result: NoteLinkOption[] = [];
    for (const option of all) {
      const known = [...this.links(), ...result].some((l) => sameLink(l.link, option.link));
      if (!known) {
        result.push(option);
      }
    }
    return result;
  });

  protected message(field: 'subject') {
    return validationMessage(this.form.controls[field].errors);
  }

  protected addLink(option: NoteLinkOption): void {
    if (!this.links().some((l) => sameLink(l.link, option.link))) {
      this.links.update((list) => [...list, option]);
    }
  }

  protected removeLink(option: NoteLinkOption): void {
    this.links.update((list) => list.filter((l) => !sameLink(l.link, option.link)));
  }

  protected addContact(contact: ContactOption): void {
    this.addLink({ link: { contactId: contact.id }, label: contact.displayName });
    this.contactSearch.setValue(null);
  }

  protected addProperty(property: { id: number; name: string } | null): void {
    if (property) {
      this.addLink({ link: { propertyId: property.id }, label: property.name });
    }
  }

  protected drop(event: DragEvent): void {
    event.preventDefault();
    this.dragging.set(false);
    void this.chooseEml(event.dataTransfer?.files ?? null);
  }

  /** Reads the email and fills the fields; the file is stored with the note when it is saved. */
  protected async chooseEml(files: FileList | readonly File[] | null): Promise<void> {
    const file = files?.[0];
    if (!file) {
      return;
    }
    this.emlError.set(false);
    try {
      const proposal = await this.api.invoke(readEml, { body: { file } });
      this.eml = file;
      this.emlName.set(file.name);
      this.emlUnsupported.set(proposal.unsupported);
      this.existingNote.set(proposal.existingNoteId ?? null);
      this.form.patchValue({
        kind: 'EMAIL',
        direction: 'IN',
        subject: proposal.subject ?? this.form.controls.subject.value,
        body: proposal.text ?? '',
        emailFrom: proposal.fromName
          ? `${proposal.fromName} <${proposal.fromAddress ?? ''}>`
          : (proposal.fromAddress ?? ''),
        emailTo: proposal.to ?? '',
        ...(proposal.sentAt ? localParts(new Date(proposal.sentAt)) : {}),
      });
      this.emailContacts.set(proposal.contacts.map((c) => ({ link: c.link, label: c.label })));
      this.unknownSender.set(
        proposal.contacts.length === 0 && proposal.fromAddress
          ? { address: proposal.fromAddress, name: proposal.fromName ?? null }
          : null,
      );
      if (this.autoFill && this.links().length === 0 && proposal.contacts.length === 1) {
        this.addLink({ link: proposal.contacts[0].link, label: proposal.contacts[0].label });
      } else {
        this.autoFill = false;
      }
    } catch {
      this.eml = null;
      this.emlName.set(null);
      this.emlError.set(true);
    }
  }

  /**
   * Creates the unknown sender as contact (requirement 218) and links it to the note; cancelling changes nothing. A
   * new contact has no leases to propose.
   */
  protected async createContact(sender: { address: string; name: string | null }): Promise<void> {
    const { ContactFormDialog } = await import('../contacts/contact-form-dialog');
    const created = await firstValueFrom(
      this.dialog
        .open(ContactFormDialog, {
          data: {
            prefill: { kind: 'PERSON', email: sender.address, ...senderName(sender.name) },
          },
        })
        .afterClosed(),
    );
    if (!created || created === 'reload') {
      return;
    }
    this.addLink({ link: { contactId: created.id }, label: created.displayName });
    this.unknownSender.set(null);
  }

  /** Shows the entry that already keeps the email (requirement 218), on top of this dialog. */
  protected async openExisting(id: number): Promise<void> {
    try {
      const note = await this.api.invoke(getNote, { id });
      this.dialog.open<NoteDialog, NoteDialogData, NoteDialogResult>(NoteDialog, {
        data: { note },
        ...dialogSize('m'),
      });
    } catch (error) {
      this.feedback.failed(error, undefined, () => undefined);
    }
  }

  /** The next email of the sequence; nothing is saved. */
  protected skip(): void {
    this.dialogRef.close('skip');
  }

  protected async save(): Promise<void> {
    if (this.form.invalid || this.links().length === 0) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    this.saving.set(true);
    try {
      const taskId =
        v.followUp && v.taskDue
          ? await this.createTask(v.taskTitle || v.subject, v.taskDue)
          : undefined;
      const body: NoteRequest = {
        kind: v.kind,
        ...(this.hasDirection() && v.direction ? { direction: v.direction } : {}),
        occurredAt: new Date(`${v.date}T${v.time.padStart(5, '0')}`).toISOString(),
        subject: v.subject.trim(),
        ...(v.body.trim() ? { body: v.body.trim() } : {}),
        ...(v.kind === 'EMAIL' && v.emailFrom.trim() ? { emailFrom: v.emailFrom.trim() } : {}),
        ...(v.kind === 'EMAIL' && v.emailTo.trim() ? { emailTo: v.emailTo.trim() } : {}),
        ...(taskId !== undefined
          ? { taskId }
          : this.data.note?.taskId
            ? { taskId: this.data.note.taskId }
            : {}),
        links: this.links().map((l) => l.link),
        ...(this.data.note ? { version: this.data.note.version } : {}),
      };
      const note = this.data.note
        ? await this.api.invoke(updateNote, { id: this.data.note.id, body })
        : await this.api.invoke(createNote, { body });
      let unsupported: readonly string[] = [];
      if (this.eml) {
        unsupported = (await this.api.invoke(attachEml, { id: note.id, body: { file: this.eml } }))
          .unsupported;
      }
      this.feedback.saved();
      this.dialogRef.close({ note, unsupported });
    } catch (error) {
      this.feedback.failed(error, this.form, () => undefined);
    } finally {
      this.saving.set(false);
    }
  }

  /** The follow-up task at the first contact, lease or property of the note (units need their property). */
  private async createTask(title: string, dueDate: string): Promise<number> {
    const first = this.links().find((l) => !l.link.unitId)?.link ?? {};
    const task = await this.api.invoke(createTask, {
      body: {
        type: this.form.controls.kind.value === 'CALL' ? 'CALL' : 'REMINDER',
        title: title.trim().slice(0, 200),
        dueDate,
        ...(first.contactId ? { contactId: first.contactId } : {}),
        ...(first.leaseId ? { leaseId: first.leaseId } : {}),
        ...(first.propertyId ? { propertyId: first.propertyId } : {}),
      },
    });
    return task.id;
  }
}
