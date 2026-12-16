import { inject } from '@angular/core';
import { Router, Routes } from '@angular/router';
import { withUnsavedChangesGuard } from './core/forms/unsaved-changes';
import { autoLoginPartialRoutesGuard } from 'angular-auth-oidc-client';

import { sessionGuard } from './core/auth/session.guard';
import { NAVIGATION } from './core/navigation';
import { portalHelpAudiences } from './help/portal-help-audiences';

/** Set by the Angular build: `false` in production builds, so code behind it is removed (requirement 197). */
declare const ngDevMode: unknown;

/** Navigation entries with real pages; all others get a placeholder. */
const IMPLEMENTED = new Set([
  'properties',
  'contacts',
  'leases',
  'accounting',
  'reports',
  'documents',
  'tasks',
  'tickets',
  'service-contracts',
  'inspections',
  'listings',
  'calendar',
  'inbox',
  'correspondence',
  'dispatches',
]);

/** All routes; pages with an editing form ask before they are left with unsaved changes (requirement 138). */
export const routes: Routes = withUnsavedChangesGuard([
  // After a logout, without login (requirement 113).
  {
    path: 'signed-out',
    loadComponent: () => import('./pages/auth/signed-out-page').then((m) => m.SignedOutPage),
  },
  // Requirement 180, ADR-054: the public listing page and the applicant's page, without login.
  {
    path: 'listing/:token',
    loadComponent: () =>
      import('./pages/reletting/public-listing-page').then((m) => m.PublicListingPage),
  },
  // Requirement 185, ADR-058: the page of a confirmation link, without login.
  {
    path: 'confirm/:token',
    loadComponent: () =>
      import('./pages/confirmations/public-confirmation-page').then(
        (m) => m.PublicConfirmationPage,
      ),
  },
  // Requirement 184, ADR-058: the contractor's order page, without login.
  {
    path: 'order/:token',
    loadComponent: () => import('./pages/tickets/public-order-page').then((m) => m.PublicOrderPage),
  },
  {
    path: 'application/:token',
    loadComponent: () =>
      import('./pages/reletting/public-application-page').then((m) => m.PublicApplicationPage),
  },
  {
    // Every page requires login; unauthenticated users are redirected to Keycloak.
    path: '',
    canActivateChild: [autoLoginPartialRoutesGuard, sessionGuard],
    children: [
      {
        path: '',
        pathMatch: 'full',
        loadComponent: () =>
          import('./pages/dashboard/dashboard-page').then((m) => m.DashboardPage),
      },
      {
        path: 'properties',
        loadComponent: () =>
          import('./pages/properties/property-list-page').then((m) => m.PropertyListPage),
      },
      {
        path: 'properties/:id',
        loadComponent: () =>
          import('./pages/properties/property-detail-page').then((m) => m.PropertyDetailPage),
      },
      {
        path: 'units/:id',
        loadComponent: () => import('./pages/units/unit-detail-page').then((m) => m.UnitDetailPage),
      },
      {
        path: 'communities/:id',
        loadComponent: () =>
          import('./pages/condominium/community-page').then((m) => m.CommunityPage),
      },
      {
        path: 'budgets/:id',
        loadComponent: () => import('./pages/condominium/budget-page').then((m) => m.BudgetPage),
      },
      {
        path: 'community-statements/:id',
        loadComponent: () =>
          import('./pages/condominium/community-statement-page').then(
            (m) => m.CommunityStatementPage,
          ),
      },
      {
        path: 'meetings/:id',
        loadComponent: () => import('./pages/condominium/meeting-page').then((m) => m.MeetingPage),
      },
      {
        path: 'unit-accounts/:id',
        loadComponent: () =>
          import('./pages/condominium/unit-account-page').then((m) => m.UnitAccountPage),
      },
      {
        path: 'contacts',
        loadComponent: () =>
          import('./pages/contacts/contact-list-page').then((m) => m.ContactListPage),
      },
      {
        path: 'contacts/:id',
        loadComponent: () =>
          import('./pages/contacts/contact-detail-page').then((m) => m.ContactDetailPage),
      },
      {
        path: 'leases',
        loadComponent: () => import('./pages/leases/lease-list-page').then((m) => m.LeaseListPage),
      },
      {
        path: 'leases/adjustments',
        loadComponent: () =>
          import('./pages/leases/rent-adjustments-page').then((m) => m.RentAdjustmentsPage),
      },
      {
        path: 'leases/:id',
        loadComponent: () =>
          import('./pages/leases/lease-detail-page').then((m) => m.LeaseDetailPage),
      },
      {
        path: 'accounting/dunning',
        loadComponent: () => import('./pages/accounting/dunning-page').then((m) => m.DunningPage),
      },
      {
        path: 'tickets/:id',
        loadComponent: () =>
          import('./pages/tickets/ticket-detail-page').then((m) => m.TicketDetailPage),
      },
      {
        path: 'handover-protocols/:id',
        loadComponent: () =>
          import('./pages/handover/handover-editor-page').then((m) => m.HandoverEditorPage),
      },
      {
        path: 'inbox',
        loadComponent: () => import('./pages/mail/inbox-page').then((m) => m.InboxPage),
      },
      {
        path: 'correspondence',
        loadComponent: () => import('./pages/letters/letters-page').then((m) => m.LettersPage),
      },
      // Requirement 159: "Letters" became "Correspondence"; old links still work.
      { path: 'letters', redirectTo: 'correspondence' },
      {
        path: 'dispatches',
        loadComponent: () =>
          import('./pages/dispatches/dispatches-page').then((m) => m.DispatchesPage),
      },
      {
        path: 'tickets',
        loadComponent: () => import('./pages/tickets/tickets-page').then((m) => m.TicketsPage),
      },
      // Calendar (requirement 177).
      {
        path: 'calendar',
        loadComponent: () => import('./pages/calendar/calendar-page').then((m) => m.CalendarPage),
      },
      // Notices of the management in the portal (requirement 178).
      {
        path: 'portal/notices',
        loadComponent: () =>
          import('./pages/portal/portal-notices').then((m) => m.PortalNoticesPage),
      },
      {
        path: 'portal/appointments',
        loadComponent: () =>
          import('./pages/portal/portal-appointments-page').then((m) => m.PortalAppointmentsPage),
      },
      // Requirement 180: re-letting.
      {
        path: 'listings',
        loadComponent: () => import('./pages/reletting/listings-page').then((m) => m.ListingsPage),
      },
      {
        path: 'listings/:id',
        loadComponent: () => import('./pages/reletting/listing-page').then((m) => m.ListingPage),
      },
      // Requirement 179: the walk-through on the phone or tablet; also opens without network (main.ts).
      {
        path: 'site-inspections/:id',
        loadComponent: () =>
          import('./pages/site-inspections/site-inspection-page').then((m) => m.SiteInspectionPage),
      },
      // Inspection plan (requirement 175).
      {
        path: 'inspections',
        loadComponent: () =>
          import('./pages/inspections/inspection-plan-page').then((m) => m.InspectionPlanPage),
      },
      // Service contracts (requirement 174).
      {
        path: 'service-contracts',
        loadComponent: () =>
          import('./pages/contracts/service-contracts-page').then((m) => m.ServiceContractsPage),
      },
      {
        path: 'service-contracts/:id',
        loadComponent: () =>
          import('./pages/contracts/service-contract-page').then((m) => m.ServiceContractPage),
      },
      {
        path: 'requests',
        loadComponent: () => import('./pages/requests/requests-page').then((m) => m.RequestsPage),
      },
      {
        path: 'requests/:id',
        loadComponent: () =>
          import('./pages/requests/request-detail-page').then((m) => m.RequestDetailPage),
      },
      {
        // Requirement 154: the setup assistant of a new organization.
        path: 'setup',
        loadComponent: () => import('./pages/setup/setup-page').then((m) => m.SetupPage),
      },
      {
        path: 'notifications',
        loadComponent: () =>
          import('./pages/notifications/notifications-page').then((m) => m.NotificationsPage),
      },
      {
        path: 'search',
        loadComponent: () => import('./pages/search/search-page').then((m) => m.SearchPage),
      },
      {
        path: 'tasks',
        loadComponent: () => import('./pages/tasks/tasks-page').then((m) => m.TasksPage),
      },
      {
        path: 'processes',
        loadComponent: () =>
          import('./pages/processes/processes-page').then((m) => m.ProcessesPage),
      },
      {
        path: 'sales/:id',
        loadComponent: () => import('./pages/sales/sale-page').then((m) => m.SalePage),
      },
      {
        path: 'processes/:id',
        loadComponent: () =>
          import('./pages/processes/process-detail-page').then((m) => m.ProcessDetailPage),
      },
      {
        path: 'accounting/statements/deadlines',
        loadComponent: () =>
          import('./pages/statements/statement-deadlines-page').then(
            (m) => m.StatementDeadlinesPage,
          ),
      },
      {
        path: 'accounting/statements/:id',
        loadComponent: () =>
          import('./pages/statements/statement-run-page').then((m) => m.StatementRunPage),
      },
      {
        path: 'accounting/direct-debits',
        loadComponent: () =>
          import('./pages/direct-debit/direct-debit-page').then((m) => m.DirectDebitPage),
      },
      {
        path: 'accounting/datev',
        loadComponent: () => import('./pages/datev/datev-page').then((m) => m.DatevPage),
      },
      {
        path: 'accounting/owner-statements/:id',
        loadComponent: () =>
          import('./pages/owner-statements/owner-statement-page').then((m) => m.OwnerStatementPage),
      },
      // Monthly owner reports (requirement 186).
      {
        path: 'accounting/owner-reports',
        loadComponent: () =>
          import('./pages/owner-reports/owner-reports-page').then((m) => m.OwnerReportsPage),
      },
      {
        path: 'accounting/owner-statements',
        loadComponent: () =>
          import('./pages/owner-statements/owner-statements-page').then(
            (m) => m.OwnerStatementsPage,
          ),
      },
      {
        path: 'accounting/statements',
        loadComponent: () =>
          import('./pages/statements/statement-runs-page').then((m) => m.StatementRunsPage),
      },
      // Reports (requirement 068): one route per tab, the filter in the query parameters.
      { path: 'reports', pathMatch: 'full', redirectTo: 'reports/letting' },
      {
        path: 'reports/:tab',
        loadComponent: () => import('./pages/reports/reports-page').then((m) => m.ReportsPage),
      },
      // Loans (requirement 070).
      {
        path: 'accounting/loans',
        loadComponent: () => import('./pages/finance/loans-page').then((m) => m.LoansPage),
      },
      // Deposits (requirement 072).
      {
        path: 'accounting/deposits',
        loadComponent: () => import('./pages/accounting/deposits-page').then((m) => m.DepositsPage),
      },
      // Tax overview (requirement 071).
      {
        path: 'accounting/tax-overview',
        loadComponent: () =>
          import('./pages/finance/tax-overview-page').then((m) => m.TaxOverviewPage),
      },
      {
        path: 'accounting/loans/:id',
        loadComponent: () => import('./pages/finance/loan-page').then((m) => m.LoanPage),
      },
      {
        path: 'accounting/bills',
        loadComponent: () => import('./pages/bills/bills-page').then((m) => m.BillsPage),
      },
      {
        path: 'accounting',
        loadComponent: () => import('./pages/accounting/payments-page').then((m) => m.PaymentsPage),
      },
      // Placeholder for domain areas that are not implemented yet.
      ...NAVIGATION.filter((item) => !IMPLEMENTED.has(item.path)).map((item) => ({
        path: item.path,
        loadComponent: () =>
          import('./pages/placeholder/placeholder-page').then((m) => m.PlaceholderPage),
        data: { titleKey: `nav.${item.path}` },
      })),
      {
        path: 'documents',
        loadComponent: () =>
          import('./pages/documents/documents-page').then((m) => m.DocumentsPage),
      },
      // Requirement 166: the Paperless-ngx inbox is a tab of "Documents"; old links still work.
      {
        path: 'document-inbox',
        redirectTo: () =>
          inject(Router).createUrlTree(['/documents'], { queryParams: { tab: 'inbox' } }),
      },
      {
        path: 'bulk-runs/:id',
        loadComponent: () => import('./pages/bulk/bulk-run-page').then((m) => m.BulkRunPage),
      },
      {
        path: 'bulk-runs',
        loadComponent: () => import('./pages/bulk/bulk-runs-page').then((m) => m.BulkRunsPage),
      },
      // Portal for tenants and owners (requirement 027, ADR-019).
      {
        // Link of the portal invitation email and entry of an access code; works for logins without account.
        path: 'portal/join',
        loadComponent: () =>
          import('./pages/portal/portal-join-page').then((m) => m.PortalJoinPage),
      },
      {
        path: 'portal',
        pathMatch: 'full',
        loadComponent: () =>
          import('./pages/portal/portal-home-page').then((m) => m.PortalHomePage),
      },
      {
        path: 'portal/leases/:id/account',
        loadComponent: () =>
          import('./pages/portal/portal-account-page').then((m) => m.PortalAccountPage),
      },
      {
        path: 'portal/documents',
        loadComponent: () =>
          import('./pages/portal/portal-documents-page').then((m) => m.PortalDocumentsPage),
      },
      {
        path: 'portal/tickets/new',
        loadComponent: () =>
          import('./pages/portal/portal-report-page').then((m) => m.PortalReportPage),
      },
      {
        path: 'portal/tickets/:id',
        loadComponent: () =>
          import('./pages/portal/portal-ticket-page').then((m) => m.PortalTicketPage),
      },
      {
        path: 'portal/confirmations',
        loadComponent: () =>
          import('./pages/portal/portal-confirmations-page').then((m) => m.PortalConfirmationsPage),
      },
      {
        path: 'portal/consumption',
        loadComponent: () =>
          import('./pages/portal/portal-consumption-page').then((m) => m.PortalConsumptionPage),
      },
      {
        path: 'portal/meter-readings',
        loadComponent: () =>
          import('./pages/portal/portal-meter-readings-page').then(
            (m) => m.PortalMeterReadingsPage,
          ),
      },
      {
        path: 'portal/requests/new',
        loadComponent: () =>
          import('./pages/portal/portal-request-new-page').then((m) => m.PortalRequestNewPage),
      },
      {
        path: 'portal/requests/:id',
        loadComponent: () =>
          import('./pages/portal/portal-request-page').then((m) => m.PortalRequestPage),
      },
      {
        path: 'portal/requests',
        loadComponent: () =>
          import('./pages/portal/portal-requests-page').then((m) => m.PortalRequestsPage),
      },
      {
        path: 'portal/tickets',
        loadComponent: () =>
          import('./pages/portal/portal-tickets-page').then((m) => m.PortalTicketsPage),
      },
      // Development of the owner's units (requirement 073).
      {
        path: 'portal/development',
        loadComponent: () =>
          import('./pages/portal/portal-development-page').then((m) => m.PortalDevelopmentPage),
      },
      {
        path: 'portal/ownership',
        loadComponent: () =>
          import('./pages/portal/portal-ownership-page').then((m) => m.PortalOwnershipPage),
      },
      {
        path: 'portal/units/:id',
        loadComponent: () =>
          import('./pages/portal/portal-unit-page').then((m) => m.PortalUnitPage),
      },
      {
        path: 'portal/communities/:id',
        loadComponent: () =>
          import('./pages/portal/portal-community-page').then((m) => m.PortalCommunityPage),
      },
      {
        path: 'portal/unit-accounts/:id',
        loadComponent: () =>
          import('./pages/portal/portal-unit-account-page').then((m) => m.PortalUnitAccountPage),
      },
      {
        path: 'portal/profile',
        loadComponent: () =>
          import('./pages/portal/portal-profile-page').then((m) => m.PortalProfilePage),
      },
      {
        // Help for tenants and owners with their chapters only (requirement 041, decision 117).
        path: 'portal/help',
        loadChildren: () => import('./help/help.routes').then((m) => m.helpRoutes),
        data: { helpArea: 'portal' },
        resolve: { helpAudiences: portalHelpAudiences },
      },
      {
        // Link of the invitation email (requirement 022); works for logins without organization.
        path: 'invitation',
        loadComponent: () =>
          import('./pages/settings/invitation-page').then((m) => m.InvitationPage),
      },
      // Settings as tabs (requirement 109); the pages keep their addresses.
      {
        path: 'settings',
        loadComponent: () => import('./pages/settings/settings-shell').then((m) => m.SettingsShell),
        children: [
          {
            path: 'cost-types',
            loadComponent: () =>
              import('./pages/utility/cost-types-page').then((m) => m.CostTypesPage),
          },
          {
            path: 'audit-log',
            loadComponent: () => import('./pages/audit/audit-log-page').then((m) => m.AuditLogPage),
          },
          {
            path: 'selection-lists',
            loadComponent: () =>
              import('./pages/settings/selection-lists-page').then((m) => m.SelectionListsPage),
          },
          {
            path: 'templates',
            loadComponent: () =>
              import('./pages/settings/document-templates-page').then(
                (m) => m.DocumentTemplatesPage,
              ),
          },
          {
            path: 'templates/:type/:language',
            loadComponent: () =>
              import('./pages/settings/document-template-page').then((m) => m.DocumentTemplatePage),
          },
          {
            path: 'process-templates',
            loadComponent: () =>
              import('./pages/settings/process-templates-page').then((m) => m.ProcessTemplatesPage),
          },
          {
            path: 'process-templates/:code',
            loadComponent: () =>
              import('./pages/settings/process-template-page').then((m) => m.ProcessTemplatePage),
          },
          {
            path: 'checklists',
            loadComponent: () =>
              import('./pages/settings/checklists-page').then((m) => m.ChecklistsPage),
          },
          {
            path: 'letter-layout',
            loadComponent: () =>
              import('./pages/settings/letter-layout-page').then((m) => m.LetterLayoutPage),
          },
          {
            path: 'users',
            loadComponent: () => import('./pages/settings/users-page').then((m) => m.UsersPage),
          },
          {
            path: 'metering',
            loadComponent: () =>
              import('./pages/metering/metering-page').then((m) => m.MeteringPage),
          },
          {
            path: 'backup',
            loadComponent: () =>
              import('./pages/settings/backup-status-page').then((m) => m.BackupStatusPage),
          },
          {
            path: '',
            pathMatch: 'full',
            loadComponent: () =>
              import('./pages/settings/organization-settings-page').then(
                (m) => m.OrganizationSettingsPage,
              ),
          },
        ],
      },
      // Requirement 197, decision 571: every building block on one page, only in development builds.
      ...(typeof ngDevMode === 'undefined' || ngDevMode
        ? [
            {
              path: 'dev/building-blocks',
              loadComponent: () =>
                import('./pages/dev/building-blocks-page').then((m) => m.BuildingBlocksPage),
            },
          ]
        : []),
      // User documentation (requirement 033, ADR-022); ngx-markdown is loaded with it, not at start.
      {
        path: 'help',
        loadChildren: () => import('./help/help.routes').then((m) => m.helpRoutes),
      },
      {
        path: '**',
        loadComponent: () =>
          import('./pages/placeholder/placeholder-page').then((m) => m.PlaceholderPage),
        data: { titleKey: 'notFound.title' },
      },
    ],
  },
]);
