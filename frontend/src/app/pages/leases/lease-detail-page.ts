import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  resource,
  signal,
} from '@angular/core';
import { MatMenuModule } from '@angular/material/menu';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { ComponentType } from '@angular/cdk/portal';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatTableModule } from '@angular/material/table';
import { MatTooltipModule } from '@angular/material/tooltip';
import { Router, RouterLink } from '@angular/router';
import { TranslocoDirective } from '@jsverse/transloco';
import { PageHeader } from '../../core/layout/page-header';
import { firstValueFrom } from 'rxjs';

import {
  Api,
  LeaseResponse,
  OccupancyResponse,
  PartyResponse,
  RentTermResponse,
  activateLease,
  deleteDeposit,
  deleteLease,
  deleteLeaseParty,
  deleteOccupancy,
  deleteRentTerm,
  getLease,
  listLeaseKeys,
} from '../../api';
import { LeaseMeterSection } from '../meters/lease-meter-section';
import { TaskSection } from '../tasks/task-section';
import { RequestSection } from '../requests/request-section';
import { OccupantSection } from './occupant-section';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { ChangeInfo } from '../audit/change-info';
import { NotesCard } from '../communication/notes-card';
import { TabGroup, TabGroups } from '../../core/tabs/tab-groups';
import { TabState } from '../../core/tabs/tab-state';
import { ProcessSection } from '../processes/process-section';
import { addDays } from '../processes/processes';
import { today } from '../tasks/tasks';

function daysFromToday(days: number): string {
  return addDays(today(), days);
}
import { ConfirmDialogData, confirm } from '../../core/dialog/confirm-dialog';
import { formatDate, formatDecimal, formatMoney, formatPeriod } from '../../core/format';
import { formatIban } from '../../core/forms/iban';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { LeaseAccountSection } from '../accounting/lease-account-section';
import { SepaMandatesSection } from '../direct-debit/sepa-mandates-section';
import { ConfirmationSection } from '../confirmations/confirmation-section';
import { DocumentSection } from '../documents/document-section';
import { CommunicationTimeline } from '../communication/communication-timeline';
import { NoteLinkOption } from '../communication/note-dialog';
import { DocumentOwner } from '../documents/document-upload-dialog';
import { DepositAccount } from './deposit-account';
import { DepositData, DepositDialog } from './deposit-dialog';
import { LeaseFormData, LeaseFormDialog } from './lease-form-dialog';
import { SubsidyCheckSection } from './subsidy-check-section';
import { LeasePartyData, LeasePartyDialog } from './lease-party-dialog';
import { OccupancyData, OccupancyDialog } from './occupancy-dialog';
import { RentIncreaseSection } from './rent-increase-section';
import { RentTermData, RentTermDialog } from './rent-term-dialog';
import { rentDueText } from './rent-due';
import { LetterActions } from '../letters/letter-actions.service';
import { HandoverSection } from '../handover/handover-section';
import { HeldKeys } from '../keys/lease-keys';
import { LeaseOffers } from '../calendar/lease-offers';
import {
  appointmentsCancelledNote,
  currentTenants,
  placeOf,
} from '../calendar/object-appointments';
import { HelpLink } from '../../help/help-link';
import { JurisdictionInfo } from '../../core/jurisdiction/jurisdiction';
import { LeaseContractSection } from './lease-contract-section';
import { SectionHeader } from '../../core/layout/section-header';
import { Status } from '../../core/status/status';
import { Notice } from '../../core/layout/notice';
import { EmptyState } from '../../core/layout/empty-state';

type DialogResult = LeaseResponse | 'reload' | undefined;

/** One lease with units, parties, rent, deposit, occupancy and documents (requirement 006). */
@Component({
  selector: 'ot-lease-detail-page',
  imports: [
    MatMenuModule,
    EmptyState,
    Notice,
    Status,
    SectionHeader,
    PageHeader,
    NotesCard,
    TabGroups,
    CommunicationTimeline,
    DepositAccount,
    LeaseContractSection,
    JurisdictionInfo,
    ChangeInfo,
    ProcessSection,
    HelpLink,
    RouterLink,
    MatButtonModule,
    MatCardModule,
    MatIconModule,
    MatProgressBarModule,
    MatTableModule,
    MatTooltipModule,
    TranslocoDirective,
    ConfirmationSection,
    DocumentSection,
    LeaseAccountSection,
    SepaMandatesSection,
    RentIncreaseSection,
    HandoverSection,
    HeldKeys,
    LeaseOffers,
    LeaseMeterSection,
    TaskSection,
    RequestSection,
    OccupantSection,
    SubsidyCheckSection,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './lease-detail-page.html',
  styleUrls: ['../properties/property-detail-page.scss', './lease-detail-page.scss'],
})
export class LeaseDetailPage {
  private readonly letterActions = inject(LetterActions);

  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly router = inject(Router);
  private readonly feedback = inject(SaveFeedback);
  protected readonly currentUser = inject(CurrentUserService);

  /** Route parameter, bound via withComponentInputBinding(). */
  readonly id = input.required<string>();

  protected readonly lease = resource({
    params: () => ({ id: Number(this.id()) }),
    loader: ({ params }) => this.api.invoke(getLease, params),
  });
  protected readonly busy = signal(false);
  /** Tabs of the page (requirement 044); the account only for activated leases, the history for readers of the audit log. */
  /** Objects offered for a note of the lease (requirement 093): its tenants and its property. */
  protected readonly leaseProposals = computed<readonly NoteLinkOption[]>(() => {
    if (!this.lease.hasValue()) {
      return [];
    }
    const lease = this.lease.value();
    return [
      ...lease.parties
        .filter((p) => p.role === 'TENANT')
        .map((p) => ({ link: { contactId: p.contactId }, label: p.contactName })),
      { link: { propertyId: lease.propertyId }, label: lease.propertyName },
    ];
  });
  /** The tabs in groups (requirement 123, decision 356); the history opens from the change info line. */
  protected readonly tabGroups: readonly TabGroup[] = [
    {
      name: 'overview',
      icon: 'dashboard',
      label: 'tabGroups.overview',
      tabs: [
        { name: 'overview', icon: 'dashboard', label: 'leases.tabs.overview' },
        { name: 'parties', icon: 'group', label: 'leases.tabs.parties' },
      ],
    },
    {
      name: 'finances',
      icon: 'euro',
      label: 'tabGroups.finances',
      tabs: [
        { name: 'rent', icon: 'euro', label: 'leases.tabs.rent' },
        { name: 'account', icon: 'account_balance_wallet', label: 'leases.tabs.account' },
      ],
    },
    {
      name: 'operation',
      icon: 'build',
      label: 'tabGroups.operation',
      tabs: [
        { name: 'meters', icon: 'speed', label: 'leases.tabs.meters' },
        { name: 'tasks', icon: 'task_alt', label: 'leases.tabs.tasks' },
        { name: 'processes', icon: 'account_tree', label: 'leases.tabs.processes' },
      ],
    },
    {
      name: 'file',
      icon: 'folder',
      label: 'tabGroups.file',
      tabs: [
        { name: 'documents', icon: 'folder', label: 'leases.tabs.documents' },
        { name: 'communication', icon: 'forum', label: 'communication.tab' },
      ],
    },
  ];

  protected readonly tabs = new TabState(
    computed(() => {
      const draft = this.lease.hasValue() && this.lease.value().status === 'DRAFT';
      return [
        'overview',
        'parties',
        'rent',
        ...(draft ? [] : ['account']),
        'meters',
        'documents',
        ...(this.currentUser.canSeePersonalData() ? ['communication'] : []),
        'processes',
        'tasks',
      ];
    }),
  );
  /**
   * Suggestion of the processes tab (requirement 062, Q20): "termination" once the lease has an end date, "new
   * letting" for an activated lease that started at most 60 days ago.
   */
  protected readonly processSuggestion = computed(() => {
    if (!this.lease.hasValue() || this.lease.value().status === 'DRAFT') {
      return null;
    }
    const l = this.lease.value();
    if (l.endDate) {
      return 'TERMINATION';
    }
    return l.startDate >= daysFromToday(-60) ? 'NEW_LETTING' : null;
  });
  /** "Plan appointment" (requirement 216): everyone who plans tasks, not on archived properties. */
  protected readonly canPlan = computed(
    () =>
      this.currentUser.canEditTasks() &&
      this.lease.hasValue() &&
      !this.lease.value().propertyArchived,
  );
  /** Keys of the register still issued to a lease that ends or ended (requirement 176 line 29, requirement 216). */
  private readonly heldKeys = resource({
    params: () => {
      const l = this.lease.hasValue() ? this.lease.value() : null;
      return l?.endDate && (l.status === 'TERMINATED' || l.status === 'ENDED')
        ? { leaseId: l.id, version: l.version }
        : undefined;
    },
    loader: ({ params }) => this.api.invoke(listLeaseKeys, { leaseId: params.leaseId }),
  });
  protected readonly keysIssued = computed(() =>
    this.heldKeys.hasValue() ? this.heldKeys.value().length : 0,
  );
  protected readonly today = today();
  /** Leases of archived properties are read-only. */
  protected readonly canEdit = computed(
    () =>
      this.currentUser.canEditMasterData() &&
      this.lease.hasValue() &&
      !this.lease.value().propertyArchived,
  );
  protected readonly canApproveIncreases = computed(
    () => this.currentUser.canApproveLeases() && this.canEdit(),
  );
  /** Meter readings are recorded by accountants too. */
  protected readonly canRecord = computed(
    () =>
      this.currentUser.canEditMeterReadings() &&
      this.lease.hasValue() &&
      !this.lease.value().propertyArchived,
  );
  protected readonly documentOwner = computed<DocumentOwner>(() => ({
    kind: 'lease',
    leaseId: Number(this.id()),
  }));

  protected readonly partyColumns = ['name', 'role', 'period', 'actions'];
  protected readonly termColumns = ['period', 'reason', 'components', 'total', 'actions'];
  protected readonly occupancyColumns = ['period', 'persons', 'actions'];
  protected readonly formatDate = formatDate;
  protected readonly formatDecimal = formatDecimal;
  protected readonly formatIban = formatIban;
  protected readonly formatMoney = formatMoney;
  protected readonly formatPeriod = formatPeriod;
  protected readonly rentDueText = rentDueText;

  /** "Schulz, Jonas; Schulz, Mia" – the tenants, guarantors are listed below. */
  protected tenantLine(lease: LeaseResponse): string {
    const tenants = lease.parties.filter((p) => p.role === 'TENANT').map((p) => p.contactName);
    return tenants.join('; ');
  }

  /** Proposed account holder of a SEPA mandate: the first tenant, "Jonas Schulz". */
  protected tenantNames(lease: LeaseResponse): string {
    const name = lease.parties.find((p) => p.role === 'TENANT')?.contactName ?? '';
    const [last, first] = name.split(', ');
    return first ? `${first} ${last}` : name;
  }

  protected async edit(lease: LeaseResponse): Promise<void> {
    await this.openDialog<LeaseFormDialog, LeaseFormData>(LeaseFormDialog, { lease });
  }

  protected async editParty(lease: LeaseResponse, party?: PartyResponse): Promise<void> {
    await this.openDialog<LeasePartyDialog, LeasePartyData>(LeasePartyDialog, {
      leaseId: lease.id,
      party,
    });
  }

  protected async editTerm(lease: LeaseResponse, term?: RentTermResponse): Promise<void> {
    await this.openDialog<RentTermDialog, RentTermData>(RentTermDialog, {
      leaseId: lease.id,
      term,
      template: lease.rentTerms.at(-1),
    });
  }

  protected async editDeposit(lease: LeaseResponse): Promise<void> {
    await this.openDialog<DepositDialog, DepositData>(DepositDialog, {
      leaseId: lease.id,
      deposit: lease.deposit,
    });
  }

  protected async editOccupancy(lease: LeaseResponse, period?: OccupancyResponse): Promise<void> {
    await this.openDialog<OccupancyDialog, OccupancyData>(OccupancyDialog, {
      leaseId: lease.id,
      period,
    });
  }

  protected async activate(lease: LeaseResponse): Promise<void> {
    await this.run(() =>
      this.api.invoke(activateLease, { id: lease.id, body: { version: lease.version } }),
    );
  }

  protected async delete(lease: LeaseResponse): Promise<void> {
    // Requirement 216: the confirmation names the upcoming appointments that are cancelled with the lease.
    const note = await appointmentsCancelledNote(this.api, { leaseId: lease.id });
    if (await this.confirmDelete('leases.delete.title', 'leases.delete.message', undefined, note)) {
      await this.run(async () => {
        await this.api.invoke(deleteLease, { id: lease.id, version: lease.version });
        void this.router.navigate(['/leases']);
      });
    }
  }

  protected async deleteParty(lease: LeaseResponse, party: PartyResponse): Promise<void> {
    if (
      await this.confirmDelete(
        'leases.party.deleteTitle',
        'leases.party.deleteMessage',
        party.contactName,
      )
    ) {
      await this.run(() =>
        this.api.invoke(deleteLeaseParty, {
          id: lease.id,
          partyId: party.id,
          version: party.version,
        }),
      );
    }
  }

  protected async deleteTerm(lease: LeaseResponse, term: RentTermResponse): Promise<void> {
    if (await this.confirmDelete('leases.term.deleteTitle', 'leases.term.deleteMessage')) {
      await this.run(() =>
        this.api.invoke(deleteRentTerm, { id: lease.id, termId: term.id, version: term.version }),
      );
    }
  }

  protected async deleteDeposit(lease: LeaseResponse): Promise<void> {
    if (
      lease.deposit &&
      (await this.confirmDelete('leases.depositDelete.title', 'leases.depositDelete.message'))
    ) {
      const version = lease.deposit.version;
      await this.run(() => this.api.invoke(deleteDeposit, { id: lease.id, version }));
    }
  }

  protected async deleteOccupancy(lease: LeaseResponse, period: OccupancyResponse): Promise<void> {
    if (
      await this.confirmDelete('leases.occupancyDelete.title', 'leases.occupancyDelete.message')
    ) {
      await this.run(() =>
        this.api.invoke(deleteOccupancy, {
          id: lease.id,
          periodId: period.id,
          version: period.version,
        }),
      );
    }
  }

  private async openDialog<C, D>(component: ComponentType<C>, data: D): Promise<void> {
    const result = await firstValueFrom(
      this.dialog.open<C, D, DialogResult>(component, { data }).afterClosed(),
    );
    if (result) {
      this.lease.reload();
    }
  }

  private confirmDelete(
    titleKey: string,
    messageKey: string,
    name?: string,
    extra: Pick<ConfirmDialogData, 'extraKey' | 'extraParams'> = {},
  ): Promise<boolean> {
    return confirm(this.dialog, {
      titleKey,
      messageKey,
      messageParams: name ? { name } : undefined,
      confirmKey: 'common.delete',
      ...extra,
    });
  }

  /**
   * An appointment about the lease (requirement 216, decisions 482, 615): its reference as title, the address and units
   * as place, the current tenants as contacts.
   */
  protected async planAppointment(lease: LeaseResponse): Promise<void> {
    const [{ openAppointmentDialog }, place] = await Promise.all([
      import('../calendar/appointment-dialog'),
      placeOf(this.api, lease.propertyId, ...lease.units.map((u) => u.name)),
    ]);
    openAppointmentDialog(this.dialog, {
      title: lease.reference ?? lease.propertyName,
      place,
      links: {
        leaseId: lease.id,
        propertyId: lease.propertyId,
        ...(lease.units.length === 1 ? { unitId: lease.units[0].id } : {}),
      },
      contacts: currentTenants(lease.parties),
    });
  }

  private async run(action: () => Promise<unknown>): Promise<void> {
    this.busy.set(true);
    try {
      await action();
      this.lease.reload();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.lease.reload());
    } finally {
      this.busy.set(false);
    }
  }

  protected async writeLetter(leaseId: number): Promise<void> {
    await this.letterActions.write({ leaseId });
  }
}
