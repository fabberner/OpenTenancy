import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  resource,
  signal,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatAutocompleteModule } from '@angular/material/autocomplete';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatChipsModule } from '@angular/material/chips';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective } from '@jsverse/transloco';

import {
  Api,
  DispatchDetailsResponse,
  RecipientChoiceRequest,
  listProperties,
  listUnits,
  resolveDispatchRecipients,
  sendDispatch,
  uploadContactDocument,
  uploadLeaseDocument,
  uploadPropertyDocument,
} from '../../api';
import { ContactOption, contactName, contactSuggestions } from '../../core/contacts/contact-search';
import { SelectionLists } from '../../core/contacts/selection-lists.service';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { validationMessage } from '../../core/forms/validation-messages';
import { DOCUMENT_ACCEPT } from '../documents/document-files';
import { FieldInfo } from '../../core/forms/field-info';
import { Notice } from '../../core/layout/notice';

/** A document chosen for the dispatch. */
export interface DispatchDocumentOption {
  readonly id: number;
  readonly fileName: string;
}

/** Where the dialog is opened: the documents chosen there and the object they belong to. */
export interface DispatchDialogData {
  readonly documents?: readonly DispatchDocumentOption[];
  readonly propertyId?: number;
  readonly leaseId?: number;
  readonly contact?: ContactOption;
}

/** At most this many documents per dispatch, as the backend. */
const MAX_DOCUMENTS = 50;

/**
 * Sends documents to tenants and owners in the portals (requirement 092): recipients (single contacts, the tenants of
 * a lease, all tenants or owners of a property), the documents (chosen or uploaded), subject, note and tags.
 */
@Component({
  selector: 'ot-dispatch-dialog',
  imports: [
    Notice,
    MatTooltipModule,
    FieldInfo,
    MatAutocompleteModule,
    MatButtonModule,
    MatCheckboxModule,
    MatChipsModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatProgressBarModule,
    MatSelectModule,
    ReactiveFormsModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ t('dispatches.dialog.title') }}</h2>
      <mat-dialog-content class="content">
        <h3>{{ t('dispatches.dialog.recipients') }}</h3>
        <mat-form-field>
          <mat-label>{{ t('dispatches.fields.property') }}</mat-label>
          <mat-select
            [value]="propertyId()"
            (valueChange)="chooseProperty($event)"
            data-testid="dispatch-property"
          >
            <mat-option [value]="null">{{ t('dispatches.dialog.noProperty') }}</mat-option>
            @for (p of properties(); track p.id) {
              <mat-option [value]="p.id">{{ p.name }}</mat-option>
            }
          </mat-select>
        </mat-form-field>
        @if (propertyId() !== null) {
          <div class="choices">
            <mat-checkbox
              [checked]="allTenants()"
              (change)="allTenants.set($event.checked)"
              data-testid="dispatch-all-tenants"
              >{{ t('dispatches.dialog.allTenants') }}</mat-checkbox
            >
            @if (allTenants() && units().length > 1) {
              <mat-form-field class="units">
                <mat-label>{{ t('dispatches.dialog.onlyUnits') }}</mat-label>
                <mat-select
                  multiple
                  [value]="unitIds()"
                  (valueChange)="unitIds.set($event)"
                  data-testid="dispatch-units"
                >
                  @for (u of units(); track u.id) {
                    <mat-option [value]="u.id">{{ u.name }}</mat-option>
                  }
                </mat-select>
                <mat-hint>{{ t('dispatches.dialog.onlyUnitsHint') }}</mat-hint>
              </mat-form-field>
            }
            <mat-checkbox
              [checked]="allOwners()"
              (change)="allOwners.set($event.checked)"
              data-testid="dispatch-all-owners"
              >{{ t('dispatches.dialog.allOwners') }}</mat-checkbox
            >
          </div>
        }
        @if (data.leaseId !== undefined) {
          <mat-checkbox
            [checked]="leaseTenants()"
            (change)="leaseTenants.set($event.checked)"
            data-testid="dispatch-lease-tenants"
            >{{ t('dispatches.dialog.leaseTenants') }}</mat-checkbox
          >
        }
        <mat-form-field>
          <mat-label>{{ t('dispatches.dialog.addContact') }}</mat-label>
          <input
            matInput
            [formControl]="contactSearch"
            [matAutocomplete]="contactAuto"
            data-testid="dispatch-contact-search"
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
        @if (contacts().length > 0) {
          <mat-chip-set [attr.aria-label]="t('dispatches.dialog.singleContacts')">
            @for (c of contacts(); track c.id) {
              <mat-chip
                [attr.data-testid]="'dispatch-contact-' + c.id"
                (removed)="removeContact(c)"
              >
                {{ c.displayName }}
                <button
                  matChipRemove
                  [attr.aria-label]="t('dispatches.dialog.remove', { name: c.displayName })"
                >
                  <mat-icon>cancel</mat-icon>
                </button>
              </mat-chip>
            }
          </mat-chip-set>
        }

        @if (recipients.isLoading()) {
          <mat-progress-bar mode="indeterminate" />
        }
        @if (candidates().length > 0) {
          <p class="summary" data-testid="dispatch-recipient-count">
            {{
              t('dispatches.dialog.recipientCount', {
                count: candidates().length,
                portal: withAccess(),
              })
            }}
          </p>
          <ul class="recipients" data-testid="dispatch-recipients">
            @for (c of candidates(); track c.contactId) {
              <li>
                {{ c.name }}
                @if (!c.portalAccess) {
                  <span class="hint">· {{ t('dispatches.dialog.noPortalAccess') }}</span>
                } @else if (!c.email) {
                  <span class="hint">· {{ t('dispatches.dialog.noEmail') }}</span>
                }
              </li>
            }
          </ul>
          @if (withAccess() === 0) {
            <ot-notice tone="warning" role="status" data-testid="dispatch-no-access">
              {{ t('dispatches.dialog.nobodyWithAccess') }}
            </ot-notice>
          }
        }

        <h3>{{ t('dispatches.dialog.documents') }}</h3>
        <ul class="documents" data-testid="dispatch-documents">
          @for (d of documents(); track d.id) {
            <li>
              <mat-icon>description</mat-icon>
              <span class="name">{{ d.fileName }}</span>
              <button
                matIconButton
                type="button"
                [attr.aria-label]="t('dispatches.dialog.remove', { name: d.fileName })"
                [matTooltip]="t('dispatches.dialog.remove', { name: d.fileName })"
                (click)="removeDocument(d)"
              >
                <mat-icon>close</mat-icon>
              </button>
            </li>
          } @empty {
            <li class="hint">{{ t('dispatches.dialog.noDocuments') }}</li>
          }
        </ul>
        <input
          #fileInput
          type="file"
          hidden
          multiple
          [accept]="accept"
          data-testid="dispatch-file"
          (change)="upload($any($event.target).files); fileInput.value = ''"
        />
        <button
          matButton
          type="button"
          [disabled]="uploadTarget() === null || uploading() || documents().length >= maxDocuments"
          data-testid="dispatch-upload"
          (click)="fileInput.click()"
        >
          <mat-icon>upload_file</mat-icon>
          {{ t('dispatches.dialog.upload') }}
        </button>
        @if (uploadTarget() === null) {
          <p class="hint">{{ t('dispatches.dialog.uploadNeedsTarget') }}</p>
        }
        @if (uploadError()) {
          <ot-notice tone="error" role="alert">{{ t('dispatches.dialog.uploadFailed') }}</ot-notice>
        }

        <h3>{{ t('dispatches.dialog.message') }}</h3>
        <mat-form-field>
          <mat-label>{{ t('dispatches.fields.subject') }}</mat-label>
          <input
            matInput
            required
            maxlength="200"
            [formControl]="subject"
            data-testid="dispatch-subject"
          />
          @if (message(subject); as m) {
            <mat-error>{{ t(m.key, m.params) }}</mat-error>
          }
        </mat-form-field>
        <mat-form-field>
          <mat-label>{{ t('dispatches.fields.note') }}</mat-label>
          <textarea
            matInput
            rows="4"
            maxlength="2000"
            [formControl]="note"
            data-testid="dispatch-note"
          ></textarea>
          <mat-hint>{{ t('dispatches.dialog.noteHint') }}</mat-hint>
          <ot-field-info
            matSuffix
            [text]="t('dispatches.dialog.noteInfo')"
            [label]="t('fieldInfo.label', { field: t('dispatches.fields.note') })"
          />
        </mat-form-field>
        <mat-chip-listbox
          multiple
          [attr.aria-label]="t('dispatches.fields.tags')"
          [value]="tags()"
          (change)="tags.set($event.value)"
          data-testid="dispatch-tags"
        >
          @for (tag of tagOptions(); track tag) {
            <mat-chip-option [value]="tag">{{ tag }}</mat-chip-option>
          }
        </mat-chip-listbox>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button matButton type="button" mat-dialog-close>
          {{ t('dispatches.dialog.cancel') }}
        </button>
        <button
          matButton="filled"
          type="button"
          [disabled]="!canSend() || sending()"
          data-testid="dispatch-send"
          (click)="send()"
        >
          <mat-icon>send</mat-icon>
          {{ t('dispatches.dialog.send') }}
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
    /* The dialog scrolls as a whole; its parts keep their height. */
    .content > * {
      flex-shrink: 0;
    }
    .content > button {
      align-self: flex-start;
    }
    h3 {
      margin: var(--ot-space-4) 0 var(--ot-space-1);
      font: var(--mat-sys-title-small);
    }
    .choices {
      display: flex;
      flex-direction: column;
      margin-bottom: var(--ot-space-2);
    }
    .units {
      margin-left: var(--ot-space-6);
    }
    .recipients,
    .documents {
      margin: var(--ot-space-1) 0;
      padding-left: 1.25rem;
      max-height: 10rem;
      overflow: auto;
    }
    .documents {
      list-style: none;
      padding-left: 0;
    }
    .documents li {
      display: flex;
      align-items: center;
      gap: var(--ot-space-2);
    }
    .documents .name {
      flex: 1;
      overflow-wrap: anywhere;
    }
    .hint,
    .summary {
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class DispatchDialog {
  private readonly api = inject(Api);
  private readonly dialogRef = inject(MatDialogRef<DispatchDialog, DispatchDetailsResponse>);
  private readonly feedback = inject(SaveFeedback);
  private readonly selectionLists = inject(SelectionLists);
  protected readonly data = inject<DispatchDialogData>(MAT_DIALOG_DATA);

  protected readonly accept = DOCUMENT_ACCEPT;
  protected readonly maxDocuments = MAX_DOCUMENTS;
  protected readonly contactName = contactName;

  protected readonly propertyId = signal<number | null>(this.data.propertyId ?? null);
  protected readonly allTenants = signal(false);
  protected readonly allOwners = signal(false);
  protected readonly unitIds = signal<readonly number[]>([]);
  protected readonly leaseTenants = signal(this.data.leaseId !== undefined);
  protected readonly contacts = signal<readonly ContactOption[]>(
    this.data.contact ? [this.data.contact] : [],
  );
  protected readonly documents = signal<readonly DispatchDocumentOption[]>(
    this.data.documents ?? [],
  );
  protected readonly tags = signal<readonly string[]>([]);
  protected readonly uploading = signal(false);
  protected readonly uploadError = signal(false);
  protected readonly sending = signal(false);

  protected readonly subject = new FormControl('', {
    nonNullable: true,
    validators: [Validators.required, Validators.maxLength(200)],
  });
  protected readonly note = new FormControl('', {
    nonNullable: true,
    validators: [Validators.maxLength(2000)],
  });
  private readonly subjectValue = toSignal(this.subject.valueChanges, { initialValue: '' });
  protected readonly contactSearch = new FormControl<ContactOption | string | null>(null);
  protected readonly suggestions = contactSuggestions(
    toSignal(this.contactSearch.valueChanges, { initialValue: null }),
    ['TENANT', 'FORMER_TENANT', 'OWNER'],
  );

  private readonly propertyList = resource({
    loader: () => this.api.invoke(listProperties, { size: 100, sort: 'name' }),
  });
  protected readonly properties = computed(() =>
    this.propertyList.hasValue() ? this.propertyList.value().items : [],
  );
  private readonly unitList = resource({
    params: () => this.propertyId() ?? undefined,
    loader: ({ params }) => this.api.invoke(listUnits, { propertyId: params }),
  });
  protected readonly units = computed(() =>
    this.unitList.hasValue() && this.propertyId() !== null ? (this.unitList.value() ?? []) : [],
  );
  protected readonly tagOptions = computed(() => {
    const offered = this.selectionLists.entries('DISPATCH_TAG');
    return [...offered, ...this.tags().filter((tag) => !offered.includes(tag))];
  });

  /** The recipient choice as the API takes it. */
  private readonly choice = computed<RecipientChoiceRequest>(() => {
    const property = this.propertyId();
    return {
      contactIds: this.contacts().map((c) => c.id),
      leaseIds: this.leaseTenants() && this.data.leaseId !== undefined ? [this.data.leaseId] : [],
      ...(property !== null && this.allTenants()
        ? { tenantsOfPropertyId: property, unitIds: [...this.unitIds()] }
        : {}),
      ...(property !== null && this.allOwners() ? { ownersOfPropertyId: property } : {}),
    };
  });
  protected readonly recipients = resource({
    params: () => this.choice(),
    loader: ({ params }) => {
      const empty =
        !params.contactIds?.length &&
        !params.leaseIds?.length &&
        params.tenantsOfPropertyId === undefined &&
        params.ownersOfPropertyId === undefined;
      return empty
        ? Promise.resolve([])
        : this.api.invoke(resolveDispatchRecipients, { body: params });
    },
  });
  protected readonly candidates = computed(() =>
    this.recipients.hasValue() ? this.recipients.value() : [],
  );
  protected readonly withAccess = computed(
    () => this.candidates().filter((c) => c.portalAccess).length,
  );

  /** Uploads belong to the lease, otherwise the property, otherwise the single recipient. */
  protected readonly uploadTarget = computed<
    | { kind: 'lease'; id: number }
    | { kind: 'property'; id: number }
    | { kind: 'contact'; id: number }
    | null
  >(() => {
    if (this.data.leaseId !== undefined) {
      return { kind: 'lease', id: this.data.leaseId };
    }
    const property = this.propertyId();
    if (property !== null) {
      return { kind: 'property', id: property };
    }
    const contacts = this.contacts();
    return contacts.length === 1 ? { kind: 'contact', id: contacts[0].id } : null;
  });

  protected readonly canSend = computed(
    () =>
      this.subjectValue().trim().length > 0 &&
      this.documents().length > 0 &&
      this.candidates().length > 0 &&
      !this.recipients.isLoading(),
  );

  protected chooseProperty(id: number | null): void {
    this.propertyId.set(id);
    this.unitIds.set([]);
    if (id === null) {
      this.allTenants.set(false);
      this.allOwners.set(false);
    }
  }

  protected addContact(contact: ContactOption): void {
    if (!this.contacts().some((c) => c.id === contact.id)) {
      this.contacts.update((list) => [...list, contact]);
    }
    this.contactSearch.setValue(null);
  }

  protected removeContact(contact: ContactOption): void {
    this.contacts.update((list) => list.filter((c) => c.id !== contact.id));
  }

  protected removeDocument(document: DispatchDocumentOption): void {
    this.documents.update((list) => list.filter((d) => d.id !== document.id));
  }

  protected message(control: FormControl): ReturnType<typeof validationMessage> {
    return validationMessage(control.errors);
  }

  /** Stores the files at the upload target, not shared by the portal flag: only the dispatch shows them. */
  protected async upload(files: FileList | null): Promise<void> {
    const target = this.uploadTarget();
    if (!files || target === null) {
      return;
    }
    this.uploading.set(true);
    this.uploadError.set(false);
    try {
      for (const file of Array.from(files).slice(0, MAX_DOCUMENTS - this.documents().length)) {
        const body = { file, category: 'OTHER' as const };
        const stored =
          target.kind === 'lease'
            ? await this.api.invoke(uploadLeaseDocument, { leaseId: target.id, body })
            : target.kind === 'property'
              ? await this.api.invoke(uploadPropertyDocument, { propertyId: target.id, body })
              : await this.api.invoke(uploadContactDocument, { contactId: target.id, body });
        this.documents.update((list) => [...list, { id: stored.id, fileName: stored.fileName }]);
      }
    } catch {
      this.uploadError.set(true);
    } finally {
      this.uploading.set(false);
    }
  }

  protected async send(): Promise<void> {
    this.sending.set(true);
    try {
      const property = this.propertyId();
      const result = await this.api.invoke(sendDispatch, {
        body: {
          ...(property === null ? {} : { propertyId: property }),
          subject: this.subject.value.trim(),
          ...(this.note.value.trim() ? { note: this.note.value.trim() } : {}),
          tags: [...this.tags()],
          documentIds: this.documents().map((d) => d.id),
          recipients: this.choice(),
        },
      });
      this.feedback.saved();
      this.dialogRef.close(result);
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.recipients.reload());
    } finally {
      this.sending.set(false);
    }
  }
}
