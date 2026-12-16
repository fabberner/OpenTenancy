import {
  ChangeDetectionStrategy,
  Component,
  effect,
  inject,
  input,
  resource,
  signal,
} from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatRadioModule } from '@angular/material/radio';
import { MatSelectModule } from '@angular/material/select';
import { RouterLink } from '@angular/router';
import { TranslocoDirective } from '@jsverse/transloco';

import { Api, OrganizationUpdateRequest, getOrganization, updateOrganization } from '../../api';
import { SessionService } from '../../core/auth/session.service';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import {
  emailAddress,
  notBlank,
  validationMessage,
  wholeNumber,
} from '../../core/forms/validation-messages';
import { HelpLink } from '../../help/help-link';
import { MonthField, MonthPicker } from '../../core/forms/month-picker';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';
import { Flag } from '../../core/i18n/flag';
import { FieldInfo } from '../../core/forms/field-info';
import { NotificationPreferences } from '../notifications/notification-preferences';

/** Same limit as the backend (OrganizationController.NAME_MAX_LENGTH). */
export const NAME_MAX_LENGTH = 200;

/**
 * Settings of the own organization: everyone can read, administrators can change the name and the
 * accounting start.
 */
import { EmailSettingsSection } from './email-settings-section';
import { MailboxSettingsSection } from './mailbox-settings-section';
import { PaperlessSettingsSection } from '../paperless/paperless-settings-section';
import { DocumentTextSettingsSection } from '../documents/document-text-settings-section';
import { TransferSection } from './transfer-section';
import { Notice } from '../../core/layout/notice';
import { PageHeader } from '../../core/layout/page-header';
import { Truncated } from '../../core/layout/truncated';

@Component({
  selector: 'ot-organization-settings-page',
  imports: [
    Truncated,
    PageHeader,
    Notice,
    EmailSettingsSection,
    MailboxSettingsSection,
    PaperlessSettingsSection,
    DocumentTextSettingsSection,
    TransferSection,
    MatRadioModule,
    FieldInfo,
    Flag,
    DATE_PICKER,
    MonthField,
    MonthPicker,
    HelpLink,
    ReactiveFormsModule,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatProgressBarModule,
    MatSelectModule,
    RouterLink,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './organization-settings-page.html',
  styleUrl: './organization-settings-page.scss',
})
export class OrganizationSettingsPage {
  /**
   * The setup assistant shows the email settings in a step of their own (requirement 154) and offers the import in
   * its last step. As a routed page the router sets missing inputs to undefined: only false hides.
   */
  readonly showEmail = input<boolean | undefined>(true);
  readonly showTransfer = input<boolean | undefined>(true);
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly session = inject(SessionService);
  protected readonly currentUser = inject(CurrentUserService);

  protected readonly maxLength = NAME_MAX_LENGTH;
  protected readonly organization = resource({
    loader: () => this.api.invoke(getOrganization),
  });
  protected readonly saving = signal(false);

  protected readonly name = new FormControl('', {
    nonNullable: true,
    validators: [Validators.required, notBlank, Validators.maxLength(NAME_MAX_LENGTH)],
  });
  /** Month from which charges are generated (requirement 007), as YYYY-MM; empty: from each lease's start. */
  protected readonly accountingStart = new FormControl('', { nonNullable: true });
  /** Sender name and reply-to address of letters and emails (requirement 019, decision 61). */
  protected readonly senderName = new FormControl('', {
    nonNullable: true,
    validators: Validators.maxLength(NAME_MAX_LENGTH),
  });
  protected readonly replyToEmail = new FormControl('', {
    nonNullable: true,
    validators: [emailAddress, Validators.maxLength(NAME_MAX_LENGTH)],
  });
  /** Language of letters to contacts without their own (requirement 057, decision 161). */
  protected readonly language = new FormControl<'de' | 'en'>('de', { nonNullable: true });
  /** Requirement 073: owners of rented units see charts in the owner portal. */
  protected readonly ownerPortalCharts = new FormControl(true, { nonNullable: true });
  /** Letters appear in the portal of their recipients (requirement 136). */
  protected readonly showLettersInPortal = new FormControl(true, { nonNullable: true });
  /** Requirement 113: minutes without activity until the automatic logout (5-480). */
  protected readonly sessionTimeout = new FormControl<number | null>(30, [
    Validators.required,
    Validators.min(5),
    Validators.max(480),
    wholeNumber,
  ]);
  /** Requirement 126: the scheme, with its primary colour in light and dark mode for the preview. */
  protected readonly colourScheme = new FormControl<string>('BLUE', { nonNullable: true });
  protected readonly schemes = [
    { name: 'BLUE', light: '#3956bc', container: '#dce1ff', dark: '#b7c4ff' },
    { name: 'GREEN', light: '#1b6d24', container: '#a3f69c', dark: '#88d982' },
    { name: 'TEAL', light: '#006b5e', container: '#97f3e2', dark: '#7ad7c6' },
    { name: 'VIOLET', light: '#7045bb', container: '#ebdcff', dark: '#d4bbff' },
    { name: 'BURGUNDY', light: '#a03a56', container: '#ffd9df', dark: '#ffb1c0' },
    { name: 'GRAPHITE', light: '#55606b', container: '#d8e4f1', dark: '#bcc8d5' },
  ] as const;
  protected readonly form = new FormGroup({
    name: this.name,
    accountingStart: this.accountingStart,
    senderName: this.senderName,
    replyToEmail: this.replyToEmail,
    language: this.language,
    ownerPortalCharts: this.ownerPortalCharts,
    showLettersInPortal: this.showLettersInPortal,
    sessionTimeout: this.sessionTimeout,
    colourScheme: this.colourScheme,
  });
  protected readonly validationMessage = validationMessage;

  constructor() {
    effect(() => {
      if (this.organization.hasValue()) {
        const organization = this.organization.value();
        this.form.reset({
          name: organization.name,
          accountingStart: organization.accountingStartDate?.slice(0, 7) ?? '',
          senderName: organization.senderName ?? '',
          replyToEmail: organization.replyToEmail ?? '',
          language: organization.language === 'en' ? 'en' : 'de',
          ownerPortalCharts: organization.ownerPortalCharts,
          showLettersInPortal: organization.showLettersInPortal,
          sessionTimeout: organization.sessionTimeoutMinutes,
          colourScheme: organization.colourScheme,
        });
      }
    });
    effect(() => {
      if (this.currentUser.isAdmin() && !this.saving()) {
        this.form.enable();
      } else {
        this.form.disable();
      }
    });
  }

  private readonly notificationPreferences = inject(NotificationPreferences);

  /** Requirement 143: the organization's defaults of the notification emails. */
  protected notificationDefaults(): void {
    void this.notificationPreferences.edit('defaults');
  }

  protected async save(): Promise<void> {
    if (this.form.invalid || !this.currentUser.isAdmin() || !this.organization.hasValue()) {
      return;
    }
    this.saving.set(true);
    try {
      const saved = await this.api.invoke(updateOrganization, {
        body: {
          name: this.name.value.trim(),
          ...(this.accountingStart.value
            ? { accountingStartDate: `${this.accountingStart.value}-01` }
            : {}),
          ...(this.senderName.value.trim() ? { senderName: this.senderName.value.trim() } : {}),
          ...(this.replyToEmail.value.trim()
            ? { replyToEmail: this.replyToEmail.value.trim() }
            : {}),
          language: this.language.value,
          ownerPortalCharts: this.ownerPortalCharts.value,
          showLettersInPortal: this.showLettersInPortal.value,
          sessionTimeoutMinutes: Number(this.sessionTimeout.value),
          colourScheme: this.colourScheme.value as OrganizationUpdateRequest['colourScheme'],
          version: this.organization.value().version,
        },
      });
      this.organization.set(saved);
      this.session.setColourScheme(saved.colourScheme);
      this.feedback.saved();
    } catch (error) {
      this.feedback.failed(error, this.form, () => this.organization.reload());
    } finally {
      this.saving.set(false);
    }
  }
}
