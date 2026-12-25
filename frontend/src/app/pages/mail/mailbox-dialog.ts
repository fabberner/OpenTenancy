import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  OnInit,
  signal,
} from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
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

import {
  Api,
  MailboxRequest,
  MailboxResponse,
  createMailbox,
  deleteMailbox,
  listMailboxOAuthProviders,
  startMailboxOAuth,
  testMailbox,
  updateMailbox,
} from '../../api';
import { confirm } from '../../core/dialog/confirm-dialog';
import { emailAddress } from '../../core/forms/validation-messages';
import { problemOf } from '../../core/forms/problem';

type Security = MailboxRequest['imapSecurity'];
type OAuthProvider = 'MICROSOFT' | 'GOOGLE';

/** Common providers (requirement 158): their servers, so that only address and password remain. */
export const MAILBOX_PRESETS: readonly {
  readonly key: string;
  readonly imap: readonly [string, number, Security];
  readonly smtp: readonly [string, number, Security];
}[] = [
  { key: 'ionos', imap: ['imap.ionos.de', 993, 'SSL'], smtp: ['smtp.ionos.de', 587, 'STARTTLS'] },
  { key: 'strato', imap: ['imap.strato.de', 993, 'SSL'], smtp: ['smtp.strato.de', 465, 'SSL'] },
  { key: 'webde', imap: ['imap.web.de', 993, 'SSL'], smtp: ['smtp.web.de', 587, 'STARTTLS'] },
  { key: 'gmx', imap: ['imap.gmx.net', 993, 'SSL'], smtp: ['mail.gmx.net', 587, 'STARTTLS'] },
  {
    key: 'tonline',
    imap: ['secureimap.t-online.de', 993, 'SSL'],
    smtp: ['securesmtp.t-online.de', 465, 'SSL'],
  },
  {
    key: 'outlook',
    imap: ['outlook.office365.com', 993, 'SSL'],
    smtp: ['smtp-mail.outlook.com', 587, 'STARTTLS'],
  },
  { key: 'gmail', imap: ['imap.gmail.com', 993, 'SSL'], smtp: ['smtp.gmail.com', 465, 'SSL'] },
];

/** The saved mailbox, or 'deleted' after removing it. */
export type MailboxDialogResult = MailboxResponse | 'deleted';

export interface MailboxDialogData {
  /** The mailbox to change; empty for a new one. */
  readonly mailbox?: MailboxResponse;
  /** Administrators may connect a shared mailbox of the organization. */
  readonly mayShare: boolean;
  /** A new shared mailbox (from the organization settings). */
  readonly shared?: boolean;
}

/**
 * Connects or changes a mailbox (requirement 158): address, provider (fills the servers), user name and password; "Test"
 * signs in to IMAP and SMTP before saving. The stored password is never shown again; empty keeps it.
 */
@Component({
  selector: 'ot-mailbox-dialog',
  imports: [
    MatButtonModule,
    MatCheckboxModule,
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
    <ng-container *transloco="let t; read: 'mail.mailbox'">
      <h2 mat-dialog-title>{{ data.mailbox ? t('editTitle') : t('newTitle') }}</h2>
      <mat-dialog-content>
        <form class="form" [formGroup]="form">
          <div class="row">
            <mat-form-field>
              <mat-label>{{ t('address') }}</mat-label>
              <input
                matInput
                type="email"
                formControlName="address"
                data-testid="mailbox-address"
              />
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('displayName') }}</mat-label>
              <input matInput formControlName="displayName" data-testid="mailbox-name" />
            </mat-form-field>
          </div>
          @if (data.mayShare && !data.mailbox) {
            <mat-checkbox formControlName="shared" data-testid="mailbox-shared">{{
              t('shared')
            }}</mat-checkbox>
          }
          <!-- Requirement 161: sign in with Microsoft 365 or Google instead of a password. -->
          @if (!data.mailbox && providers().length > 0) {
            <div class="oauth" data-testid="mailbox-oauth">
              <span class="hint">{{ t('oauth.hint') }}</span>
              @for (p of providers(); track p) {
                <button
                  matButton="outlined"
                  type="button"
                  [attr.data-testid]="'mailbox-oauth-' + p"
                  [disabled]="busy()"
                  (click)="signIn(p)"
                >
                  <mat-icon>login</mat-icon>{{ t('oauth.' + p) }}
                </button>
              }
            </div>
          }
          @if (oauthMailbox()) {
            <p class="hint" data-testid="mailbox-oauth-signed-in">
              {{ t('oauth.signedIn.' + data.mailbox!.authKind) }}
            </p>
          }
          <mat-form-field>
            <mat-label>{{ t('provider') }}</mat-label>
            <mat-select (selectionChange)="preset($event.value)" data-testid="mailbox-preset">
              @for (p of presets; track p.key) {
                <mat-option [value]="p.key">{{ t('providers.' + p.key) }}</mat-option>
              }
              <mat-option value="other">{{ t('providers.other') }}</mat-option>
            </mat-select>
          </mat-form-field>
          <div class="row">
            <mat-form-field class="host">
              <mat-label>{{ t('imapHost') }}</mat-label>
              <input matInput formControlName="imapHost" data-testid="mailbox-imap-host" />
            </mat-form-field>
            <mat-form-field class="port">
              <mat-label>{{ t('port') }}</mat-label>
              <input
                matInput
                type="number"
                formControlName="imapPort"
                data-testid="mailbox-imap-port"
              />
            </mat-form-field>
            <mat-form-field class="security">
              <mat-label>{{ t('security') }}</mat-label>
              <mat-select formControlName="imapSecurity" data-testid="mailbox-imap-security">
                @for (s of securities; track s) {
                  <mat-option [value]="s">{{ t('securities.' + s) }}</mat-option>
                }
              </mat-select>
            </mat-form-field>
          </div>
          <div class="row">
            <mat-form-field class="host">
              <mat-label>{{ t('smtpHost') }}</mat-label>
              <input matInput formControlName="smtpHost" data-testid="mailbox-smtp-host" />
            </mat-form-field>
            <mat-form-field class="port">
              <mat-label>{{ t('port') }}</mat-label>
              <input
                matInput
                type="number"
                formControlName="smtpPort"
                data-testid="mailbox-smtp-port"
              />
            </mat-form-field>
            <mat-form-field class="security">
              <mat-label>{{ t('security') }}</mat-label>
              <mat-select formControlName="smtpSecurity" data-testid="mailbox-smtp-security">
                @for (s of securities; track s) {
                  <mat-option [value]="s">{{ t('securities.' + s) }}</mat-option>
                }
              </mat-select>
            </mat-form-field>
          </div>
          @if (!oauthMailbox()) {
            <div class="row">
              <mat-form-field>
                <mat-label>{{ t('username') }}</mat-label>
                <input matInput formControlName="username" data-testid="mailbox-username" />
              </mat-form-field>
              <mat-form-field>
                <mat-label>{{ t('password') }}</mat-label>
                <input
                  matInput
                  type="password"
                  autocomplete="new-password"
                  formControlName="password"
                  data-testid="mailbox-password"
                />
                @if (data.mailbox) {
                  <mat-hint>{{ t('passwordKept') }}</mat-hint>
                } @else {
                  <mat-hint>{{ t('passwordHint') }}</mat-hint>
                }
              </mat-form-field>
            </div>
          }
        </form>
        <div role="status" aria-live="polite" data-testid="mailbox-test-result">
          @if (result(); as r) {
            <p [class]="r === 'OK' ? 'success' : 'warning'">{{ t('results.' + r) }}</p>
          }
        </div>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        @if (data.mailbox) {
          <button
            matButton
            type="button"
            class="remove"
            data-testid="mailbox-delete"
            [disabled]="busy()"
            (click)="remove()"
          >
            {{ t('delete') }}
          </button>
        }
        @if (oauthMailbox()) {
          <button
            matButton="outlined"
            type="button"
            data-testid="mailbox-oauth-again"
            [disabled]="busy()"
            (click)="signIn(providerOf(data.mailbox!.authKind))"
          >
            {{ t('oauth.again') }}
          </button>
        }
        <button matButton type="button" mat-dialog-close>{{ t('cancel') }}</button>
        <button
          matButton="outlined"
          type="button"
          data-testid="mailbox-test"
          [disabled]="form.invalid || busy()"
          (click)="test()"
        >
          {{ t('test') }}
        </button>
        <button
          matButton="filled"
          type="button"
          data-testid="mailbox-save"
          [disabled]="form.invalid || busy()"
          (click)="save()"
        >
          {{ t('save') }}
        </button>
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .form {
      display: flex;
      flex-direction: column;
      min-width: min(40rem, 80vw);
    }
    .row {
      display: flex;
      flex-wrap: wrap;
      gap: var(--ot-space-2);
    }
    .row > mat-form-field {
      flex: 1 1 12rem;
    }
    .row > .port {
      flex: 0 1 7rem;
    }
    .row > .security {
      flex: 0 1 10rem;
    }
    .oauth {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: var(--ot-space-2);
      margin-bottom: var(--ot-space-4);
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
    .remove {
      margin-right: auto;
    }
    .success {
      color: var(--mat-sys-primary);
    }
    .warning {
      color: var(--mat-sys-error);
    }
  `,
})
export class MailboxDialog implements OnInit {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly ref = inject<MatDialogRef<MailboxDialog, MailboxDialogResult>>(MatDialogRef);
  protected readonly data = inject<MailboxDialogData>(MAT_DIALOG_DATA);

  protected readonly presets = MAILBOX_PRESETS;
  protected readonly securities: readonly Security[] = ['SSL', 'STARTTLS', 'NONE'];
  protected readonly busy = signal(false);
  /** The providers the operator registered (requirement 161); without registration no buttons. */
  protected readonly providers = signal<readonly OAuthProvider[]>([]);
  protected readonly oauthMailbox = computed(
    () => !!this.data.mailbox && this.data.mailbox.authKind !== 'PASSWORD',
  );
  protected readonly result = signal<string | null>(null);

  private readonly existing = this.data.mailbox;
  protected readonly form = new FormGroup({
    address: new FormControl(this.existing?.address ?? '', {
      nonNullable: true,
      validators: [Validators.required, emailAddress],
    }),
    displayName: new FormControl(this.existing?.displayName ?? '', { nonNullable: true }),
    shared: new FormControl(this.data.shared ?? false, { nonNullable: true }),
    imapHost: new FormControl(this.existing?.imapHost ?? '', {
      nonNullable: true,
      validators: Validators.required,
    }),
    imapPort: new FormControl<number | null>(this.existing?.imapPort ?? 993, Validators.required),
    imapSecurity: new FormControl<Security>(this.existing?.imapSecurity ?? 'SSL', {
      nonNullable: true,
    }),
    smtpHost: new FormControl(this.existing?.smtpHost ?? '', {
      nonNullable: true,
      validators: Validators.required,
    }),
    smtpPort: new FormControl<number | null>(this.existing?.smtpPort ?? 587, Validators.required),
    smtpSecurity: new FormControl<Security>(this.existing?.smtpSecurity ?? 'STARTTLS', {
      nonNullable: true,
    }),
    username: new FormControl(this.existing?.username ?? '', {
      nonNullable: true,
      validators: Validators.required,
    }),
    password: new FormControl('', {
      nonNullable: true,
      validators: this.existing ? [] : [Validators.required],
    }),
  });

  constructor() {
    if (this.oauthMailbox()) {
      this.form.controls.username.disable();
    }
    // The address is mostly also the user name.
    this.form.controls.address.valueChanges.subscribe((address) => {
      if (!this.existing && !this.form.controls.username.dirty) {
        this.form.controls.username.setValue(address);
      }
    });
  }

  ngOnInit(): void {
    void this.api.invoke(listMailboxOAuthProviders).then(
      (list) => this.providers.set(list ?? []),
      () => this.providers.set([]),
    );
  }

  protected preset(key: string): void {
    const preset = this.presets.find((p) => p.key === key);
    if (preset) {
      this.form.patchValue({
        imapHost: preset.imap[0],
        imapPort: preset.imap[1],
        imapSecurity: preset.imap[2],
        smtpHost: preset.smtp[0],
        smtpPort: preset.smtp[1],
        smtpSecurity: preset.smtp[2],
      });
    }
  }

  protected async test(): Promise<void> {
    this.busy.set(true);
    this.result.set(null);
    try {
      await this.api.invoke(testMailbox, { body: this.request() });
      this.result.set('OK');
    } catch (error) {
      this.result.set(problemOf(error)?.code ?? 'MAIL_ERROR');
    } finally {
      this.busy.set(false);
    }
  }

  protected async save(): Promise<void> {
    this.busy.set(true);
    this.result.set(null);
    try {
      const saved = this.existing
        ? await this.api.invoke(updateMailbox, { id: this.existing.id, body: this.request() })
        : await this.api.invoke(createMailbox, { body: this.request() });
      this.ref.close(saved);
    } catch (error) {
      this.result.set(problemOf(error)?.code ?? 'MAIL_ERROR');
    } finally {
      this.busy.set(false);
    }
  }

  protected providerOf(kind: MailboxResponse['authKind']): OAuthProvider {
    return kind === 'OAUTH_GOOGLE' ? 'GOOGLE' : 'MICROSOFT';
  }

  /** Leaves for the provider's login; the browser comes back to the inbox with the new mailbox. */
  protected async signIn(provider: OAuthProvider): Promise<void> {
    this.busy.set(true);
    this.result.set(null);
    try {
      const v = this.form.getRawValue();
      const { url } = await this.api.invoke(startMailboxOAuth, {
        body: {
          provider,
          shared: this.existing ? this.existing.shared : v.shared,
          ...(v.displayName.trim() ? { displayName: v.displayName.trim() } : {}),
          ...(this.existing ? { mailboxId: this.existing.id } : {}),
        },
      });
      this.navigate(url);
    } catch (error) {
      this.result.set(problemOf(error)?.code ?? 'MAIL_ERROR');
      this.busy.set(false);
    }
  }

  /** Replaced in tests. */
  protected navigate(url: string): void {
    globalThis.location.assign(url);
  }

  protected async remove(): Promise<void> {
    const mailbox = this.existing!;
    const confirmed = await confirm(this.dialog, {
      titleKey: 'mail.mailbox.deleteTitle',
      messageKey: 'mail.mailbox.deleteMessage',
      messageParams: { address: mailbox.address },
      confirmKey: 'mail.mailbox.delete',
    });
    if (!confirmed) {
      return;
    }
    this.busy.set(true);
    try {
      await this.api.invoke(deleteMailbox, { id: mailbox.id, version: mailbox.version });
      this.ref.close('deleted');
    } catch (error) {
      this.result.set(problemOf(error)?.code ?? 'MAIL_ERROR');
    } finally {
      this.busy.set(false);
    }
  }

  private request(): MailboxRequest {
    const v = this.form.getRawValue();
    return {
      address: v.address.trim(),
      displayName: v.displayName.trim() || undefined,
      shared: this.existing ? this.existing.shared : v.shared,
      imapHost: v.imapHost.trim(),
      imapPort: v.imapPort ?? 993,
      imapSecurity: v.imapSecurity,
      smtpHost: v.smtpHost.trim(),
      smtpPort: v.smtpPort ?? 587,
      smtpSecurity: v.smtpSecurity,
      username: v.username.trim(),
      ...(v.password ? { password: v.password } : {}),
      ...(this.existing ? { version: this.existing.version } : {}),
    };
  }
}
