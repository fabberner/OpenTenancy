import { ComponentType } from '@angular/cdk/portal';
import { MatMenuModule } from '@angular/material/menu';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  resource,
  signal,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatChipsModule } from '@angular/material/chips';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatTableModule } from '@angular/material/table';
import { MatTooltipModule } from '@angular/material/tooltip';
import { Router, RouterLink } from '@angular/router';
import { TranslocoDirective } from '@jsverse/transloco';
import { RowLink } from '../../core/list/row-link.directive';
import { PageHeader } from '../../core/layout/page-header';
import { firstValueFrom } from 'rxjs';

import {
  AddressResponse,
  Api,
  BankAccountResponse,
  ContactResponse,
  deleteBankAccount,
  deleteContact,
  deleteNote,
  getContactNoteSummary,
  getNote,
  deleteContactAddress,
  getContact,
  listContactOwnerships,
} from '../../api';
import { TaskSection } from '../tasks/task-section';
import { HeldKeys } from '../keys/lease-keys';
import { RequestSection } from '../requests/request-section';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { SelectionLists } from '../../core/contacts/selection-lists.service';
import { ChangeInfo } from '../audit/change-info';
import { NotesCard } from '../communication/notes-card';
import { TabGroup, TabGroups } from '../../core/tabs/tab-groups';
import { TabState } from '../../core/tabs/tab-state';
import { confirm } from '../../core/dialog/confirm-dialog';
import { formatPeriod } from '../../core/format';
import { formatAddress } from '../../core/forms/address-form';
import { mapLink, telLink } from '../../core/contact-links';
import { formatIban } from '../../core/forms/iban';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import {
  BankAccountDialog,
  BankAccountFormData,
  BankAccountFormResult,
} from './bank-account-dialog';
import {
  ContactAddressDialog,
  ContactAddressFormData,
  ContactAddressFormResult,
} from './contact-address-dialog';
import { ConfirmationSection } from '../confirmations/confirmation-section';
import { DocumentSection } from '../documents/document-section';
import { CommunicationTimeline } from '../communication/communication-timeline';
import { PortalAccessSection } from '../portal/portal-access-section';
import { DocumentOwner } from '../documents/document-upload-dialog';
import { LeaseSource, LeaseSummarySection } from '../leases/lease-summary-section';
import { ContactFormData, ContactFormDialog, ContactFormResult } from './contact-form-dialog';
import { LetterActions } from '../letters/letter-actions.service';
import { HelpLink } from '../../help/help-link';
import { Flag } from '../../core/i18n/flag';
import { SectionHeader } from '../../core/layout/section-header';
import { Status } from '../../core/status/status';
import { Notice } from '../../core/layout/notice';

/** One contact with addresses, bank accounts, what it owns and its documents (requirements 003–005). */
@Component({
  selector: 'ot-contact-detail-page',
  imports: [
    MatMenuModule,
    Notice,
    Status,
    SectionHeader,
    RowLink,
    PageHeader,
    NotesCard,
    TabGroups,
    Flag,
    CommunicationTimeline,
    ChangeInfo,
    HelpLink,
    RouterLink,
    MatButtonModule,
    MatCardModule,
    MatChipsModule,
    MatIconModule,
    MatProgressBarModule,
    MatTableModule,
    MatTooltipModule,
    TranslocoDirective,
    ConfirmationSection,
    DocumentSection,
    LeaseSummarySection,
    PortalAccessSection,
    TaskSection,
    HeldKeys,
    RequestSection,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './contact-detail-page.html',
  styleUrls: [
    '../properties/property-detail-page.scss',
    '../properties/ownership-section.scss',
    './contact-detail-page.scss',
  ],
})
export class ContactDetailPage {
  private readonly letterActions = inject(LetterActions);

  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly router = inject(Router);
  private readonly feedback = inject(SaveFeedback);
  protected readonly currentUser = inject(CurrentUserService);
  private readonly lists = inject(SelectionLists);
  /** Requirement 114: nationality as flag and name. */
  protected readonly countryName = (code: string) => this.lists.countryName(code);

  /** Route parameter, bound via withComponentInputBinding(). */
  readonly id = input.required<string>();

  /** The tabs in groups (requirement 123, decision 356); the history opens from the change info line. */
  protected readonly tabGroups: readonly TabGroup[] = [
    {
      name: 'overview',
      icon: 'dashboard',
      label: 'tabGroups.overview',
      tabs: [{ name: 'overview', icon: 'dashboard', label: 'contacts.tabs.overview' }],
    },
    {
      name: 'relations',
      icon: 'link',
      label: 'contacts.tabs.relations',
      tabs: [
        { name: 'relations', icon: 'link', label: 'contacts.tabs.relations' },
        { name: 'portal', icon: 'web', label: 'contacts.tabs.portal' },
      ],
    },
    {
      name: 'operation',
      icon: 'task_alt',
      label: 'tabGroups.operation',
      tabs: [{ name: 'tasks', icon: 'task_alt', label: 'contacts.tabs.tasks' }],
    },
    {
      name: 'file',
      icon: 'folder',
      label: 'tabGroups.file',
      tabs: [
        { name: 'documents', icon: 'folder', label: 'contacts.tabs.documents' },
        { name: 'communication', icon: 'forum', label: 'communication.tab' },
      ],
    },
  ];

  /** Tabs of the page (requirement 044); documents with sensitive data and the history only for permitted roles. */
  protected readonly tabs = new TabState(
    computed(() => [
      'overview',
      'relations',
      'portal',
      'tasks',
      ...(this.currentUser.canSeePersonalData() ? ['documents', 'communication'] : []),
    ]),
  );

  protected readonly contact = resource({
    params: () => ({ id: Number(this.id()) }),
    loader: ({ params }) => this.api.invoke(getContact, params),
  });
  /** What the contact owns (requirement 004). */
  protected readonly ownerships = resource({
    params: () => ({ contactId: Number(this.id()) }),
    loader: ({ params }) => this.api.invoke(listContactOwnerships, params),
  });
  protected readonly leaseSource = computed<LeaseSource>(() => ({
    kind: 'contact',
    contactId: Number(this.id()),
  }));
  /** Contact documents need the permission to read personal data (requirement 005, decision 71). */
  protected readonly documentOwner = computed<DocumentOwner>(() => ({
    kind: 'contact',
    contactId: Number(this.id()),
  }));
  protected readonly busy = signal(false);

  protected readonly addressColumns = ['type', 'address', 'validity', 'actions'];
  protected readonly bankColumns = ['iban', 'bic', 'accountHolder', 'actions'];
  protected readonly ownershipColumns = ['property', 'scope', 'share', 'period'];
  protected readonly formatAddress = formatAddress;
  protected readonly telLink = telLink;
  protected readonly mapLink = mapLink;
  protected readonly formatIban = formatIban;
  protected readonly formatPeriod = formatPeriod;

  /** "Ms Dr. Erika Musterfrau", leaving out what is not set. */
  protected nameLine(contact: ContactResponse, salutation: string): string {
    return [salutation, contact.academicTitle, contact.firstName, contact.lastName]
      .filter((part) => !!part)
      .join(' ');
  }

  protected async edit(contact: ContactResponse): Promise<void> {
    const result = await this.openDialog<ContactFormDialog, ContactFormData, ContactFormResult>(
      ContactFormDialog,
      { contact },
    );
    if (result === 'reload') {
      this.contact.reload();
    } else if (result) {
      this.contact.set(result);
    }
  }

  protected async editAddress(contact: ContactResponse, address?: AddressResponse): Promise<void> {
    const result = await this.openDialog<
      ContactAddressDialog,
      ContactAddressFormData,
      ContactAddressFormResult
    >(ContactAddressDialog, { contactId: contact.id, address });
    if (result) {
      this.contact.reload();
    }
  }

  protected async editBankAccount(
    contact: ContactResponse,
    account?: BankAccountResponse,
  ): Promise<void> {
    const result = await this.openDialog<
      BankAccountDialog,
      BankAccountFormData,
      BankAccountFormResult
    >(BankAccountDialog, { contactId: contact.id, account });
    if (result) {
      this.contact.reload();
    }
  }

  protected async delete(contact: ContactResponse): Promise<void> {
    if (await this.confirmDelete('contacts.delete', contact.displayName)) {
      // Notes that also concern other objects stay there without the contact, unless deleted too (decision 277).
      const notes = this.currentUser.canSeePersonalData()
        ? await this.api.invoke(getContactNoteSummary, { contactId: contact.id }).catch(() => null)
        : null;
      const shared = notes?.sharedNoteIds ?? [];
      const deleteNotes =
        shared.length > 0 &&
        this.currentUser.canWriteLetters() &&
        (await confirm(this.dialog, {
          titleKey: 'communication.contactDelete.title',
          messageKey: 'communication.contactDelete.message',
          messageParams: { count: shared.length },
          confirmKey: 'communication.contactDelete.delete',
          cancelKey: 'communication.contactDelete.keep',
        }));
      await this.run(async () => {
        await this.api.invoke(deleteContact, { id: contact.id, version: contact.version });
        if (deleteNotes) {
          for (const id of shared) {
            const note = await this.api.invoke(getNote, { id });
            await this.api.invoke(deleteNote, { id, version: note.version });
          }
        }
        await this.router.navigate(['/contacts']);
      });
    }
  }

  protected async deleteAddress(contact: ContactResponse, address: AddressResponse): Promise<void> {
    if (await this.confirmDelete('contacts.addresses.delete', formatAddress(address.address))) {
      await this.run(async () => {
        await this.api.invoke(deleteContactAddress, {
          id: contact.id,
          addressId: address.id,
          version: address.version,
        });
        this.contact.reload();
      });
    }
  }

  protected async deleteBankAccount(
    contact: ContactResponse,
    account: BankAccountResponse,
  ): Promise<void> {
    if (await this.confirmDelete('contacts.bankAccounts.delete', formatIban(account.iban))) {
      await this.run(async () => {
        await this.api.invoke(deleteBankAccount, {
          id: contact.id,
          accountId: account.id,
          version: account.version,
        });
        this.contact.reload();
      });
    }
  }

  private confirmDelete(prefix: string, name: string): Promise<boolean> {
    return confirm(this.dialog, {
      titleKey: `${prefix}.title`,
      messageKey: `${prefix}.message`,
      messageParams: { name },
      confirmKey: 'common.delete',
    });
  }

  private openDialog<C, D, R>(component: ComponentType<C>, data: D): Promise<R | undefined> {
    return firstValueFrom(this.dialog.open<C, D, R>(component, { data }).afterClosed());
  }

  private async run(action: () => Promise<void>): Promise<void> {
    this.busy.set(true);
    try {
      await action();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.contact.reload());
    } finally {
      this.busy.set(false);
    }
  }

  protected async writeLetter(contactId: number): Promise<void> {
    await this.letterActions.write({ contactId });
  }
}
