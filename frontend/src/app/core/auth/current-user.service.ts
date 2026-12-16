import { Injectable, computed, inject, resource } from '@angular/core';

import { Api } from '../../api/api';
import type { MeResponse } from '../../api/models/me-response';
import { getMe } from '../../api/fn/me/get-me';

export type Role = MeResponse['roles'][number];
export type Permission = MeResponse['permissions'][number];

/**
 * Organization, roles and permissions of the logged-in user from the backend (GET /api/v1/me). Actions are shown
 * by permission (ADR-016); which role has which permission is decided by the backend (requirement 022).
 */
@Injectable({ providedIn: 'root' })
export class CurrentUserService {
  private readonly api = inject(Api);

  private readonly me = resource({ loader: () => this.api.invoke(getMe) });

  /** ID of the user; null while loading, on error or without organization. */
  readonly userId = computed(() => (this.me.hasValue() ? this.me.value().userId : null));

  /** Roles of the user; empty while loading or on error. */
  readonly roles = computed<readonly Role[]>(() =>
    this.me.hasValue() ? this.me.value().roles : [],
  );

  /** Permissions of the user; empty while loading or on error. */
  readonly permissions = computed<ReadonlySet<Permission>>(
    () => new Set(this.me.hasValue() ? this.me.value().permissions : []),
  );

  /** Organization settings. */
  readonly isAdmin = this.can('ORGANIZATION_ADMIN');
  /** Users, roles and invitations. */
  readonly canAdministerUsers = this.can('USER_ADMIN');
  /** Backup and system status of the installation (requirement 083). */
  readonly canSeeInstallationStatus = this.can('INSTALLATION_STATUS_READ');
  /** Properties, units, owners, contacts, meters, components, leases, tickets, protocols. */
  readonly canEditMasterData = this.can('MASTER_DATA_WRITE');
  /** Declare rent increases and record consent or refusal. */
  readonly canApproveLeases = this.can('LEASE_APPROVE');
  /** Charges, payments, imports, bills, dunning proposals. */
  readonly canEditAccounting = this.can('ACCOUNTING_WRITE');
  /** Approve dunning notices; finalize, send and correct statements. */
  readonly canApproveAccounting = this.can('ACCOUNTING_APPROVE');
  /** Create and calculate utility statement runs. */
  readonly canPrepareStatements = this.can('STATEMENT_PREPARE');
  /** Meter readings. */
  readonly canEditMeterReadings = this.can('METER_READING_WRITE');
  /** Own bank accounts and dunning settings. */
  readonly canEditAccountingSettings = this.can('ACCOUNTING_SETTINGS');
  /** DATEV clients, account mapping and export (requirement 024). */
  readonly canExportDatev = this.can('DATEV_EXPORT');
  /** The audit log and the history of records (requirement 025). */
  readonly canReadAuditLog = this.can('AUDIT_READ');
  /** Undo a change of master data from the history (requirement 124): administrators. */
  readonly canUndoAudit = this.can('AUDIT_UNDO');
  /** Decide requests from the portal and approve tenants' meter readings (requirement 059). */
  readonly canDecideRequests = this.can('REQUEST_DECIDE');
  /** Decide requests that are legal declarations of the landlord, e.g. sublease (decision 171). */
  readonly canDecideLegalRequests = this.can('REQUEST_DECIDE_LEGAL');
  /** Confirm the end of a subsidy binding (requirement 048). */
  readonly canConfirmSubsidyEnd = this.can('SUBSIDY_CONFIRM');
  /** Start, stop and retry bulk runs (requirement 026); each kind also needs its single permission. */
  readonly canRunBulk = this.can('BULK_EXECUTE');
  /** Invite contacts to the portal, create access codes and share documents (requirement 027). */
  readonly canInvitePortal = this.can('PORTAL_INVITE');
  /** Deactivate portal accounts (requirement 027). */
  readonly canAdministerPortal = this.can('PORTAL_ADMIN');
  /** WEG community, budgets, unit accounts, meetings (requirements 029–031). */
  readonly canEditCondominium = this.can('CONDOMINIUM_WRITE');
  /** Tasks. */
  readonly canEditTasks = this.can('TASK_WRITE');
  /** Site inspections (requirement 179, decision 499): ADMIN, MANAGER and CLERK. */
  readonly canDoSiteInspections = computed(() => this.canEditTasks() && this.canEditMasterData());
  /** Start, complete, skip and cancel processes (requirement 062). */
  readonly canRunProcesses = this.can('PROCESS_RUN');
  /** Process templates and the schedules of a property (requirement 062). */
  readonly canEditProcessTemplates = this.can('PROCESS_TEMPLATE_WRITE');
  /** Record and undo sales of units and shares (requirement 063). */
  readonly canRecordSales = this.can('SALE_RECORD');
  /** Letters and emails. */
  readonly canWriteLetters = this.can('LETTER_WRITE');
  /** Letter templates. */
  readonly canEditTemplates = this.can('TEMPLATE_WRITE');
  /** Letter layout, image library and document templates (decision 152). */
  readonly canDesignTemplates = this.can('TEMPLATE_DESIGN');
  /** Sensitive personal data and contact documents. */
  readonly canSeePersonalData = this.can('PERSONAL_DATA_READ');
  /** Selection lists of the contact form: salutations, titles, frequent countries. */
  readonly canEditSelectionLists = this.can('SELECTION_LISTS_WRITE');
  readonly canImportContacts = this.can('CONTACT_IMPORT');
  readonly canExportContacts = this.can('CONTACT_EXPORT');
  /** Loans, tax overview and the finance report (requirement 068, decision 236). */
  readonly canReadFinances = this.can('FINANCE_READ');
  /** Excel and CSV exports of reports and lists (requirement 069). */
  readonly canExportReports = this.can('REPORT_EXPORT');
  /** Document inbox from Paperless-ngx (requirement 164). */
  readonly canUseDocumentInbox = this.can('DOCUMENT_INBOX');
  /** The request to support the project with a donation (requirement 205, decision 582). */
  readonly canSeeDonationNotice = this.can('DONATION_NOTICE');

  private can(permission: Permission) {
    return computed(() => this.permissions().has(permission));
  }
}
