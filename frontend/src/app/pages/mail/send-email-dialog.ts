import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  resource,
  signal,
} from '@angular/core';
import {
  AbstractControl,
  FormControl,
  FormGroup,
  ReactiveFormsModule,
  ValidationErrors,
  Validators,
} from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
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
import { RouterLink } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';

import {
  Api,
  PlaceDto,
  listCorrespondenceRecipients,
  listMailboxes,
  sendMailboxEmail,
} from '../../api';
import { problemOf } from '../../core/forms/problem';
import { dialogSize } from '../../core/dialog/dialog-size';
import { Notice } from '../../core/layout/notice';
import { EmptyState } from '../../core/layout/empty-state';

const ADDRESS = /^[^@\s]+@([^@\s.]+\.)+[^@\s.]{2,}$/;

/** The addresses of a field, separated by commas, semicolons or spaces. */
export function addresses(value: string): string[] {
  return value
    .split(/[,;\s]+/)
    .map((a) => a.trim())
    .filter((a) => a.length > 0);
}

function addressList(required: boolean) {
  return (control: AbstractControl<string>): ValidationErrors | null => {
    const list = addresses(control.value ?? '');
    if (list.length === 0) {
      return required ? { required: true } : null;
    }
    return list.every((a) => ADDRESS.test(a)) ? null : { email: true };
  };
}

export interface SendEmailDialogData {
  /** The files sent as attachments, e.g. the PDF of a letter. */
  readonly documents?: readonly { readonly id: number; readonly fileName: string }[];
  /** Where the email is kept in the correspondence; empty: at the contacts with a recipient's address. */
  readonly places?: readonly PlaceDto[];
  /** The contact, or the tenants of the lease, proposed as recipients. */
  readonly recipientsOf?: { readonly contactId?: number; readonly leaseId?: number };
  readonly to?: readonly string[];
  readonly subject?: string;
  readonly text?: string;
  /** A reply: the Message-ID of the email answered and the mailbox it came in. */
  readonly inReplyTo?: string;
  readonly mailboxId?: number;
  /** A forwarded email of the mailbox with its attachments, each removable (requirement 218). */
  readonly forward?: {
    readonly folder: string;
    readonly uid: number;
    readonly attachments: readonly { readonly index: number; readonly fileName: string }[];
  };
}

/**
 * Sends letters, documents or a reply by email from a connected mailbox (requirement 160, decision 418): recipients
 * proposed from the contact or lease, the files as attachments; the email is kept in the correspondence.
 */
@Component({
  selector: 'ot-send-email-dialog',
  imports: [
    EmptyState,
    Notice,
    MatButtonModule,
    MatChipsModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    ReactiveFormsModule,
    RouterLink,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; read: 'mail.send'">
      <h2 mat-dialog-title>
        {{ data.inReplyTo ? t('replyTitle') : data.forward ? t('forwardTitle') : t('title') }}
      </h2>
      <mat-dialog-content>
        @if (mailboxes.hasValue() && mailboxes.value().length === 0) {
          <ot-empty-state [text]="t('noMailbox')" data-testid="send-no-mailbox" />
          <a matButton="outlined" routerLink="/inbox" mat-dialog-close>{{ t('connect') }}</a>
        } @else {
          <form class="form" [formGroup]="form">
            <mat-form-field>
              <mat-label>{{ t('mailbox') }}</mat-label>
              <mat-select formControlName="mailboxId" data-testid="send-mailbox">
                @for (m of mailboxes.hasValue() ? mailboxes.value() : []; track m.id) {
                  <mat-option [value]="m.id"
                    >{{ m.displayName || m.address }} &lt;{{ m.address }}&gt;</mat-option
                  >
                }
              </mat-select>
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('to') }}</mat-label>
              <input matInput formControlName="to" data-testid="send-to" />
              <mat-hint>{{ t('addressesHint') }}</mat-hint>
              @if (form.controls.to.hasError('email')) {
                <mat-error>{{ t('invalidAddress') }}</mat-error>
              }
            </mat-form-field>
            @if (proposals().length > 0) {
              <mat-chip-set class="proposals" data-testid="send-proposals">
                @for (r of proposals(); track r.address) {
                  <mat-chip (click)="addRecipient(r.address)">
                    <mat-icon matChipAvatar>add</mat-icon>{{ r.name }} &lt;{{ r.address }}&gt;
                  </mat-chip>
                }
              </mat-chip-set>
            }
            <mat-form-field>
              <mat-label>{{ t('cc') }}</mat-label>
              <input matInput formControlName="cc" data-testid="send-cc" />
              @if (form.controls.cc.hasError('email')) {
                <mat-error>{{ t('invalidAddress') }}</mat-error>
              }
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('subject') }}</mat-label>
              <input
                matInput
                formControlName="subject"
                maxlength="200"
                data-testid="send-subject"
              />
            </mat-form-field>
            @if (data.documents?.length) {
              <p class="attachments" data-testid="send-attachments">
                <mat-icon>attach_file</mat-icon>
                {{ fileNames() }}
              </p>
            }
            @if (forwarded().length > 0) {
              <mat-chip-set
                class="forwarded"
                [attr.aria-label]="t('attachments')"
                data-testid="send-forward-attachments"
              >
                @for (a of forwarded(); track a.index) {
                  <mat-chip
                    [attr.data-testid]="'send-forward-attachment-' + a.index"
                    (removed)="removeForwarded(a.index)"
                  >
                    <mat-icon matChipAvatar>attach_file</mat-icon>{{ a.fileName }}
                    <button matChipRemove [attr.aria-label]="t('remove', { name: a.fileName })">
                      <mat-icon>cancel</mat-icon>
                    </button>
                  </mat-chip>
                }
              </mat-chip-set>
            }
            <mat-form-field>
              <mat-label>{{ t('text') }}</mat-label>
              <textarea matInput formControlName="text" rows="5" data-testid="send-text"></textarea>
            </mat-form-field>
          </form>
          @if (problem(); as code) {
            <ot-notice tone="warning" role="alert" data-testid="send-problem">
              {{ t('problems.' + code) }}
            </ot-notice>
          }
        }
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button matButton type="button" mat-dialog-close>{{ t('cancel') }}</button>
        @if (!mailboxes.hasValue() || mailboxes.value().length > 0) {
          <button
            matButton="filled"
            type="button"
            data-testid="send-submit"
            [disabled]="form.invalid || busy()"
            (click)="send()"
          >
            <mat-icon>send</mat-icon>{{ t('send') }}
          </button>
        }
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .form {
      display: flex;
      flex-direction: column;
      min-width: min(36rem, 80vw);
    }
    .proposals {
      margin: -4px 0 var(--ot-space-3);
    }
    .forwarded {
      margin: 0 0 var(--ot-space-3);
    }
    .attachments {
      display: flex;
      align-items: center;
      gap: var(--ot-space-1);
      overflow-wrap: anywhere;
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class SendEmailDialog {
  private readonly api = inject(Api);
  private readonly transloco = inject(TranslocoService);
  private readonly ref = inject<MatDialogRef<SendEmailDialog, boolean>>(MatDialogRef);
  protected readonly data = inject<SendEmailDialogData>(MAT_DIALOG_DATA);

  protected readonly busy = signal(false);
  protected readonly problem = signal<string | null>(null);
  protected readonly form = new FormGroup({
    mailboxId: new FormControl<number | null>(this.data.mailboxId ?? null, Validators.required),
    to: new FormControl((this.data.to ?? []).join(', '), {
      nonNullable: true,
      validators: addressList(true),
    }),
    cc: new FormControl('', { nonNullable: true, validators: addressList(false) }),
    subject: new FormControl(this.data.subject ?? '', {
      nonNullable: true,
      validators: [Validators.required, Validators.maxLength(200)],
    }),
    text: new FormControl(
      this.data.text ??
        this.transloco.translate('mail.send.defaultText', {
          files: (this.data.documents ?? []).map((d) => d.fileName).join(', '),
        }),
      { nonNullable: true },
    ),
  });

  protected readonly mailboxes = resource({
    loader: async () => {
      const list = await this.api.invoke(listMailboxes);
      // The own mailbox first, then the shared ones.
      const sorted = [...list].sort((a, b) => Number(a.shared) - Number(b.shared));
      if (this.form.controls.mailboxId.value === null && sorted.length > 0) {
        this.form.controls.mailboxId.setValue(sorted[0].id);
      }
      return sorted;
    },
  });
  private readonly recipients = resource({
    params: () => this.data.recipientsOf,
    loader: ({ params }) => this.api.invoke(listCorrespondenceRecipients, params),
  });
  private readonly chosen = signal(addresses(this.form.controls.to.value));
  /** Recipients of the contact or lease not chosen yet. */
  protected readonly proposals = computed(() =>
    (this.recipients.hasValue() ? this.recipients.value() : []).filter(
      (r) => !this.chosen().includes(r.address),
    ),
  );
  /** The attachments of a forwarded email still sent along. */
  protected readonly forwarded = signal(this.data.forward?.attachments ?? []);
  protected readonly fileNames = computed(() =>
    (this.data.documents ?? []).map((d) => d.fileName).join(', '),
  );

  constructor() {
    this.form.controls.to.valueChanges.subscribe((value) => this.chosen.set(addresses(value)));
  }

  protected removeForwarded(index: number): void {
    this.forwarded.update((list) => list.filter((a) => a.index !== index));
  }

  protected addRecipient(address: string): void {
    const list = addresses(this.form.controls.to.value);
    if (!list.includes(address)) {
      this.form.controls.to.setValue([...list, address].join(', '));
      this.form.controls.to.markAsDirty();
    }
  }

  protected async send(): Promise<void> {
    const v = this.form.getRawValue();
    this.busy.set(true);
    this.problem.set(null);
    try {
      await this.api.invoke(sendMailboxEmail, {
        id: v.mailboxId!,
        body: {
          to: addresses(v.to),
          ...(addresses(v.cc).length ? { cc: addresses(v.cc) } : {}),
          subject: v.subject.trim(),
          text: v.text,
          documentIds: (this.data.documents ?? []).map((d) => d.id),
          places: [...(this.data.places ?? [])],
          ...(this.data.inReplyTo ? { inReplyTo: this.data.inReplyTo } : {}),
          ...(this.data.forward
            ? {
                forward: {
                  folder: this.data.forward.folder,
                  uid: this.data.forward.uid,
                  attachments: this.forwarded().map((a) => a.index),
                },
              }
            : {}),
        },
      });
      this.ref.close(true);
    } catch (error) {
      const problem = problemOf(error);
      const tooLarge = problem?.errors?.some((e) => e.code === 'AttachmentsTooLarge');
      this.problem.set(tooLarge ? 'TOO_LARGE' : (problem?.code ?? 'MAIL_ERROR'));
    } finally {
      this.busy.set(false);
    }
  }
}

/** Opens the dialog; true once the email was sent. */
export async function openSendEmail(
  dialog: MatDialog,
  data: SendEmailDialogData,
): Promise<boolean> {
  const ref = dialog.open<SendEmailDialog, SendEmailDialogData, boolean>(SendEmailDialog, {
    data,
    ...dialogSize('m'),
  });
  return (await firstValueFrom(ref.afterClosed())) === true;
}

/** A document with its place: the lease, contact, unit or property it belongs to (most specific first). */
export function documentEmail(document: {
  readonly id: number;
  readonly fileName: string;
  readonly propertyId?: number;
  readonly unitId?: number;
  readonly contactId?: number;
  readonly leaseId?: number;
}): SendEmailDialogData {
  const place: PlaceDto | null = document.leaseId
    ? { leaseId: document.leaseId }
    : document.contactId
      ? { contactId: document.contactId }
      : document.unitId
        ? { unitId: document.unitId }
        : document.propertyId
          ? { propertyId: document.propertyId }
          : null;
  return {
    documents: [{ id: document.id, fileName: document.fileName }],
    places: place ? [place] : [],
    ...(document.leaseId
      ? { recipientsOf: { leaseId: document.leaseId } }
      : document.contactId
        ? { recipientsOf: { contactId: document.contactId } }
        : {}),
    subject: document.fileName.replace(/\.[^.]+$/, ''),
  };
}
