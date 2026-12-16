import { TextFieldModule } from '@angular/cdk/text-field';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  resource,
  signal,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import {
  Api,
  ConfirmationLinkResponse,
  PartyResponse,
  getHouseRules,
  listContactDocuments,
  listLeaseDocuments,
  listLeaseMandates,
  listRentIncreases,
  sendForConfirmation,
} from '../../api';
import { formatDate, formatMoney } from '../../core/format';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { ValidationMessage, validationMessage } from '../../core/forms/validation-messages';

export type ConfirmationKind = ConfirmationLinkResponse['kind'];

/** The kinds in the order offered (requirement 185, decision 531). */
export const CONFIRMATION_KINDS: readonly ConfirmationKind[] = [
  'HANDOVER',
  'KEY_RECEIPT',
  'HOUSE_RULES',
  'RENT_INCREASE',
  'SEPA_MANDATE',
  'DOCUMENT',
];

/** The kinds a contact (without lease) can be asked to confirm. */
export const CONTACT_KINDS: readonly ConfirmationKind[] = ['KEY_RECEIPT', 'DOCUMENT'];

export interface ConfirmationDialogData {
  readonly leaseId?: number;
  readonly propertyId?: number;
  /** The contacts of the lease; current tenants are preselected. */
  readonly parties?: readonly PartyResponse[];
  readonly contactId?: number;
  readonly contactName?: string;
  /** The kinds the user may send. */
  readonly kinds: readonly ConfirmationKind[];
  /** Preset from a handover protocol, a rent increase or a mandate. */
  readonly kind?: ConfirmationKind;
  readonly documentId?: number;
  readonly subjectId?: number;
}

interface Option {
  readonly id: number;
  readonly label: string;
}

function currentParty(party: PartyResponse, today: string): boolean {
  return (
    (!party.validFrom || party.validFrom <= today) && (!party.validTo || party.validTo >= today)
  );
}

/**
 * Send a document of a lease or contact for confirmation by link (requirement 185, decisions 531–535): the kind sets
 * the text the recipients confirm; a rent increase and a pending SEPA mandate are chosen as subject.
 */
@Component({
  selector: 'ot-confirmation-dialog',
  imports: [
    MatButtonModule,
    MatCheckboxModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    ReactiveFormsModule,
    TextFieldModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: '../leases/lease-dialogs.scss',
  styles: `
    .recipients {
      display: flex;
      flex-direction: column;
      margin: 0 0 var(--ot-space-3);
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
    }
  `,
  template: `
    <ng-container *transloco="let t; read: 'confirmations'">
      <h2 mat-dialog-title>{{ t('dialog.title') }}</h2>
      <form [formGroup]="form" (ngSubmit)="send()">
        <mat-dialog-content class="content">
          <mat-form-field>
            <mat-label>{{ t('dialog.kind') }}</mat-label>
            <mat-select formControlName="kind" data-testid="confirmation-kind">
              @for (k of data.kinds; track k) {
                <mat-option [value]="k">{{ t('kinds.' + k) }}</mat-option>
              }
            </mat-select>
            <mat-hint>{{ t('kindHints.' + kind()) }}</mat-hint>
          </mat-form-field>

          @if (kind() === 'HOUSE_RULES') {
            <p data-testid="confirmation-house-rules">
              @if (houseRules.hasValue() ? houseRules.value() : null; as rules) {
                {{ rules.label }}
              } @else if (houseRules.hasValue()) {
                <span class="hint">{{ t('dialog.noHouseRules') }}</span>
              }
            </p>
          } @else if (kind() !== 'SEPA_MANDATE') {
            <mat-form-field>
              <mat-label>{{ t('dialog.document') }}</mat-label>
              <mat-select formControlName="documentId" data-testid="confirmation-document">
                @for (d of documents.hasValue() ? documents.value().options : []; track d.id) {
                  <mat-option [value]="d.id">{{ d.label }}</mat-option>
                }
              </mat-select>
              <mat-hint>{{ t('dialog.documentHint') }}</mat-hint>
              @if (documentError(); as m) {
                <mat-error *transloco="let g">{{ g(m.key, m.params) }}</mat-error>
              }
            </mat-form-field>
            @if (documents.hasValue() && documents.value().leaseContractsLeftOut) {
              <p class="hint" data-testid="confirmation-lease-contract-hint">
                {{ t('dialog.leaseContractHint') }}
              </p>
            }
          }

          @if (kind() === 'RENT_INCREASE') {
            <mat-form-field>
              <mat-label>{{ t('dialog.increase') }}</mat-label>
              <mat-select formControlName="subjectId" data-testid="confirmation-increase">
                @for (o of increases.hasValue() ? increases.value() : []; track o.id) {
                  <mat-option [value]="o.id">{{ o.label }}</mat-option>
                }
              </mat-select>
              @if (increases.hasValue() && increases.value().length === 0) {
                <mat-hint>{{ t('dialog.noIncrease') }}</mat-hint>
              }
            </mat-form-field>
          }
          @if (kind() === 'SEPA_MANDATE') {
            <mat-form-field>
              <mat-label>{{ t('dialog.mandate') }}</mat-label>
              <mat-select formControlName="subjectId" data-testid="confirmation-mandate">
                @for (o of mandates.hasValue() ? mandates.value() : []; track o.id) {
                  <mat-option [value]="o.id">{{ o.label }}</mat-option>
                }
              </mat-select>
              <mat-hint>{{
                t(
                  mandates.hasValue() && mandates.value().length === 0
                    ? 'dialog.noMandate'
                    : 'dialog.mandateHint'
                )
              }}</mat-hint>
            </mat-form-field>
          }

          <p class="hint">
            {{ t(kind() === 'SEPA_MANDATE' ? 'dialog.oneRecipient' : 'dialog.recipients') }}
          </p>
          <div class="recipients" data-testid="confirmation-recipients">
            @for (r of candidates(); track r.id) {
              <mat-checkbox
                [checked]="chosen().has(r.id)"
                [attr.data-testid]="'confirmation-recipient-' + r.id"
                (change)="toggle(r.id, $event.checked)"
                >{{ r.label }}</mat-checkbox
              >
            }
          </div>

          <mat-form-field>
            <mat-label>{{ t('dialog.message') }}</mat-label>
            <textarea
              matInput
              cdkTextareaAutosize
              cdkAutosizeMinRows="2"
              formControlName="message"
              data-testid="confirmation-message"
            ></textarea>
          </mat-form-field>
          <p class="hint">{{ t('dialog.validity') }}</p>
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          <button matButton type="button" mat-dialog-close>{{ t('dialog.cancel') }}</button>
          <button
            matButton="filled"
            type="submit"
            data-testid="confirmation-send"
            [disabled]="busy() || !ready()"
          >
            {{ t('dialog.send') }}
          </button>
        </mat-dialog-actions>
      </form>
    </ng-container>
  `,
})
export class ConfirmationDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly transloco = inject(TranslocoService);
  private readonly dialogRef = inject(MatDialogRef<ConfirmationDialog, ConfirmationLinkResponse>);
  protected readonly data = inject<ConfirmationDialogData>(MAT_DIALOG_DATA);

  private readonly today = new Date().toISOString().slice(0, 10);
  protected readonly busy = signal(false);
  protected readonly form = new FormGroup({
    kind: new FormControl<ConfirmationKind>(this.data.kind ?? this.data.kinds[0], {
      nonNullable: true,
    }),
    documentId: new FormControl<number | null>(this.data.documentId ?? null),
    subjectId: new FormControl<number | null>(this.data.subjectId ?? null),
    message: new FormControl('', { nonNullable: true, validators: Validators.maxLength(2000) }),
  });
  protected readonly kind = toSignal(this.form.controls.kind.valueChanges, {
    initialValue: this.form.controls.kind.value,
  });
  private readonly documentId = toSignal(this.form.controls.documentId.valueChanges, {
    initialValue: this.form.controls.documentId.value,
  });
  private readonly subjectId = toSignal(this.form.controls.subjectId.valueChanges, {
    initialValue: this.form.controls.subjectId.value,
  });

  protected readonly candidates = computed<Option[]>(() =>
    this.data.contactId
      ? [{ id: this.data.contactId, label: this.data.contactName ?? '' }]
      : (this.data.parties ?? [])
          .filter((p) => currentParty(p, this.today))
          .map((p) => ({
            id: p.contactId,
            label:
              p.role === 'TENANT'
                ? p.contactName
                : `${p.contactName} (${this.transloco.translate('confirmations.guarantor')})`,
          }))
          .filter((o, i, all) => all.findIndex((x) => x.id === o.id) === i),
  );
  protected readonly chosen = signal<ReadonlySet<number>>(
    new Set(
      this.data.contactId
        ? [this.data.contactId]
        : (this.data.parties ?? [])
            .filter((p) => p.role === 'TENANT' && currentParty(p, this.today))
            .map((p) => p.contactId)
            .slice(0, this.data.kind === 'SEPA_MANDATE' ? 1 : 10),
    ),
  );

  protected readonly documents = resource({
    params: () => ({ leaseId: this.data.leaseId, contactId: this.data.contactId }),
    loader: async ({ params }) => {
      const page = params.leaseId
        ? await this.api.invoke(listLeaseDocuments, { leaseId: params.leaseId, size: 100 })
        : await this.api.invoke(listContactDocuments, { contactId: params.contactId!, size: 100 });
      const pdfs = page.items.filter((d) => d.mimeType === 'application/pdf');
      // A lease contract needs the written form (§ 550 BGB) and is not offered (requirement 185, decision 628).
      const offered = params.leaseId ? pdfs.filter((d) => d.category !== 'CONTRACT') : pdfs;
      return {
        options: offered.map((d) => ({
          id: d.id,
          label: d.description ? `${d.fileName} – ${d.description}` : d.fileName,
        })),
        leaseContractsLeftOut: offered.length < pdfs.length,
      };
    },
  });

  /** The server's answer for the chosen document, e.g. a signed lease contract of another category. */
  protected documentError(): ValidationMessage | null {
    return validationMessage(this.form.controls.documentId.errors);
  }

  protected readonly houseRules = resource({
    params: () =>
      this.kind() === 'HOUSE_RULES' && this.data.propertyId
        ? { propertyId: this.data.propertyId }
        : undefined,
    loader: async ({ params }) => {
      const rules = await this.api.invoke(getHouseRules, params);
      const current = rules.versions.find((v) => v.current && v.documentId);
      return current
        ? {
            id: current.documentId!,
            label: `${current.fileName ?? ''} (${formatDate(current.validFrom, this.lang())})`,
          }
        : null;
    },
  });

  protected readonly increases = resource({
    params: () =>
      this.kind() === 'RENT_INCREASE' && this.data.leaseId
        ? { leaseId: this.data.leaseId }
        : undefined,
    loader: async ({ params }) =>
      (await this.api.invoke(listRentIncreases, params))
        .filter((i) => i.kind === 'COMPARATIVE_RENT' && i.status === 'DECLARED')
        .map((i) => ({
          id: i.id,
          label: this.transloco.translate('confirmations.dialog.increaseOption', {
            rent: formatMoney(i.newBaseRent, this.lang()),
            date: i.effectiveDate ? formatDate(i.effectiveDate, this.lang()) : '–',
          }),
        })),
  });

  protected readonly mandates = resource({
    params: () =>
      this.kind() === 'SEPA_MANDATE' && this.data.leaseId
        ? { leaseId: this.data.leaseId }
        : undefined,
    loader: async ({ params }) =>
      (await this.api.invoke(listLeaseMandates, params))
        .filter((m) => m.status === 'PENDING')
        .map((m) => ({ id: m.id, label: `${m.reference} · ${m.debtorName}` })),
  });

  protected readonly ready = computed(() => {
    const kind = this.kind();
    const recipients = this.chosen().size;
    if (recipients === 0 || (kind === 'SEPA_MANDATE' && recipients !== 1)) {
      return false;
    }
    if (kind === 'HOUSE_RULES') {
      return this.houseRules.hasValue() && !!this.houseRules.value();
    }
    if (kind !== 'SEPA_MANDATE' && !this.documentId()) {
      return false;
    }
    return (kind !== 'RENT_INCREASE' && kind !== 'SEPA_MANDATE') || !!this.subjectId();
  });

  private lang(): string {
    return this.transloco.getActiveLang();
  }

  protected toggle(id: number, checked: boolean): void {
    const next = new Set(this.kind() === 'SEPA_MANDATE' && checked ? [] : this.chosen());
    if (checked) {
      next.add(id);
    } else {
      next.delete(id);
    }
    this.chosen.set(next);
  }

  protected async send(): Promise<void> {
    const kind = this.kind();
    this.busy.set(true);
    try {
      const sent = await this.api.invoke(sendForConfirmation, {
        body: {
          kind,
          documentId:
            kind === 'SEPA_MANDATE'
              ? undefined
              : kind === 'HOUSE_RULES'
                ? this.houseRules.value()!.id
                : this.documentId()!,
          leaseId: this.data.leaseId,
          contactId: this.data.leaseId ? undefined : this.data.contactId,
          subjectId:
            kind === 'RENT_INCREASE' || kind === 'SEPA_MANDATE' ? this.subjectId()! : undefined,
          recipientContactIds: [...this.chosen()],
          message: this.form.controls.message.value.trim() || undefined,
        },
      });
      this.dialogRef.close(sent);
    } catch (error) {
      this.feedback.failed(error, this.form, () => this.documents.reload());
    } finally {
      this.busy.set(false);
    }
  }
}
