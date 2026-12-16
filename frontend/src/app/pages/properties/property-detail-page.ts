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
import { MatMenuModule } from '@angular/material/menu';
import { MatTooltipModule } from '@angular/material/tooltip';
import { Router, RouterLink } from '@angular/router';
import { TranslocoDirective } from '@jsverse/transloco';
import { RowLink } from '../../core/list/row-link.directive';
import { firstValueFrom } from 'rxjs';

import {
  Api,
  BuildingResponse,
  PropertyResponse,
  UnitResponse,
  archiveProperty,
  confirmSubsidyEnd,
  deleteBuilding,
  deleteProperty,
  deleteUnit,
  getProperty,
  listUnits,
  restoreProperty,
  listManagedBankAccounts,
} from '../../api';
import { formatIban } from '../../core/forms/iban';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { ChangeInfo } from '../audit/change-info';
import { PageHeader } from '../../core/layout/page-header';
import { NotesCard } from '../communication/notes-card';
import { TabGroup, TabGroups } from '../../core/tabs/tab-groups';
import { TabState } from '../../core/tabs/tab-state';
import { confirm } from '../../core/dialog/confirm-dialog';
import { formatDate, formatDecimal } from '../../core/format';
import { formatAddress } from '../../core/forms/address-form';
import { appointmentsCancelledNote } from '../calendar/object-appointments';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { BuildingFormData, BuildingFormDialog, BuildingFormResult } from './building-form-dialog';
import { DocumentSection } from '../documents/document-section';
import { CommunicationTimeline } from '../communication/communication-timeline';
import { DocumentOwner } from '../documents/document-upload-dialog';
import { LeaseSource, LeaseSummarySection } from '../leases/lease-summary-section';
import { MeterSection } from '../meters/meter-section';
import { PropertyConsumptionSection } from '../metering/property-consumption-section';
import { ReadingRequestSection } from '../meters/reading-request-section';
import { OwnerAccountingSection } from '../owner-statements/owner-accounting-section';
import { ComponentSection } from '../tasks/component-section';
import { TaskSection } from '../tasks/task-section';
import { TicketSection } from '../tickets/ticket-section';
import { AllocationSection } from '../utility/allocation-section';
import { PropertyStatementPositions } from '../utility/property-statement-positions';
import { HouseRulesSection } from './house-rules-section';
import { CommunitySection } from '../condominium/community-section';
import { HeatingSection } from '../heating/heating-section';
import { OwnershipSection } from './ownership-section';
import { PropertyFormData, PropertyFormDialog, PropertyFormResult } from './property-form-dialog';
import { SubsidyEndData, SubsidyEndDialog } from './subsidy-end-dialog';
import { UnitFormData, UnitFormDialog, UnitFormResult } from './unit-form-dialog';
import { LetterActions } from '../letters/letter-actions.service';
import { HelpLink } from '../../help/help-link';
import { ServiceContractList } from '../contracts/service-contract-list';
import { InspectionList } from '../inspections/inspection-list';
import { SiteInspectionList } from '../site-inspections/site-inspection-list';
import { KeyRegister } from '../keys/key-register';
import { PictureGallery } from '../documents/picture-gallery';
import { Thumbnail } from '../documents/thumbnail';

import { LoanList } from '../finance/loan-list';
/** One property with its buildings, units and owners (requirements 001, 002, 004). */
import { ProcessScheduleSection } from '../processes/process-schedule-section';
import { ProcessSection } from '../processes/process-section';
import { SaleSection } from '../sales/sale-section';
import { JurisdictionInfo } from '../../core/jurisdiction/jurisdiction';
import { Flag } from '../../core/i18n/flag';
import { openCircular } from '../circulars/circular-list';
import { SectionHeader } from '../../core/layout/section-header';
import { Status } from '../../core/status/status';
import { Notice } from '../../core/layout/notice';
import { PhoneCards } from '../../core/layout/phone-cards';
@Component({
  selector: 'ot-property-detail-page',
  imports: [
    PhoneCards,
    Notice,
    Status,
    SectionHeader,
    RowLink,
    NotesCard,
    TabGroups,
    Flag,
    CommunicationTimeline,
    LoanList,
    ServiceContractList,
    InspectionList,
    SiteInspectionList,
    KeyRegister,
    JurisdictionInfo,
    PictureGallery,
    ProcessScheduleSection,
    SaleSection,
    ProcessSection,
    Thumbnail,
    ChangeInfo,
    PageHeader,
    HelpLink,
    RouterLink,
    MatButtonModule,
    MatCardModule,
    MatChipsModule,
    MatIconModule,
    MatProgressBarModule,
    MatTableModule,
    MatMenuModule,
    MatTooltipModule,
    TranslocoDirective,
    OwnershipSection,
    OwnerAccountingSection,
    AllocationSection,
    PropertyStatementPositions,
    HouseRulesSection,
    CommunitySection,
    HeatingSection,
    MeterSection,
    PropertyConsumptionSection,
    ReadingRequestSection,
    ComponentSection,
    TaskSection,
    TicketSection,
    DocumentSection,
    LeaseSummarySection,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './property-detail-page.html',
  styleUrl: './property-detail-page.scss',
})
export class PropertyDetailPage {
  private readonly letterActions = inject(LetterActions);

  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly router = inject(Router);
  private readonly feedback = inject(SaveFeedback);
  protected readonly currentUser = inject(CurrentUserService);

  /** Route parameter, bound via withComponentInputBinding(). */
  readonly id = input.required<string>();

  /** The tabs in groups (requirement 123, decision 356); the history opens from the change info line. */
  protected readonly tabGroups: readonly TabGroup[] = [
    {
      name: 'overview',
      icon: 'dashboard',
      label: 'tabGroups.overview',
      tabs: [{ name: 'overview', icon: 'dashboard', label: 'properties.tabs.overview' }],
    },
    {
      name: 'letting',
      icon: 'description',
      label: 'tabGroups.letting',
      tabs: [{ name: 'leases', icon: 'description', label: 'properties.tabs.leases' }],
    },
    {
      name: 'finances',
      icon: 'euro',
      label: 'tabGroups.finances',
      tabs: [
        { name: 'owners', icon: 'groups', label: 'properties.tabs.owners' },
        { name: 'costs', icon: 'local_fire_department', label: 'properties.tabs.costs' },
        { name: 'financing', icon: 'account_balance', label: 'properties.tabs.financing' },
        { name: 'weg', icon: 'apartment', label: 'properties.tabs.weg' },
      ],
    },
    {
      name: 'operation',
      icon: 'build',
      label: 'tabGroups.operation',
      tabs: [
        { name: 'meters', icon: 'speed', label: 'properties.tabs.meters' },
        { name: 'tickets', icon: 'build', label: 'properties.tabs.tickets' },
        { name: 'contracts', icon: 'handshake', label: 'properties.tabs.contracts' },
        { name: 'inspections', icon: 'fact_check', label: 'properties.tabs.inspections' },
        { name: 'keys', icon: 'key', label: 'properties.tabs.keys' },
        { name: 'processes', icon: 'account_tree', label: 'properties.tabs.processes' },
      ],
    },
    {
      name: 'file',
      icon: 'folder',
      label: 'tabGroups.file',
      tabs: [
        { name: 'pictures', icon: 'photo_library', label: 'properties.tabs.pictures' },
        { name: 'documents', icon: 'folder', label: 'properties.tabs.documents' },
        { name: 'communication', icon: 'forum', label: 'communication.tab' },
      ],
    },
  ];

  /** Tabs of the page (requirement 044); the history only for readers of the audit log. */
  protected readonly tabs = new TabState(
    computed(() => [
      'overview',
      'owners',
      'costs',
      ...(this.currentUser.canReadFinances() ? ['financing'] : []),
      'weg',
      'meters',
      'tickets',
      'contracts',
      'inspections',
      'keys',
      'leases',
      'pictures',
      'documents',
      ...(this.currentUser.canSeePersonalData() ? ['communication'] : []),
      'processes',
    ]),
  );

  protected readonly property = resource({
    params: () => ({ id: Number(this.id()) }),
    loader: ({ params }) => this.api.invoke(getProperty, params),
  });
  /** Requirement 115: the bank accounts used for this property (set in Accounting › Payments). */
  private readonly bankAccounts = resource({
    loader: () => this.api.invoke(listManagedBankAccounts),
  });
  protected readonly propertyAccounts = computed(() =>
    this.bankAccounts.hasValue()
      ? this.bankAccounts.value().filter((a) => a.propertyIds.includes(Number(this.id())))
      : [],
  );
  protected readonly formatIbanOf = formatIban;
  protected readonly units = resource({
    params: () => ({ propertyId: Number(this.id()) }),
    loader: ({ params }) => this.api.invoke(listUnits, params),
  });
  protected readonly busy = signal(false);

  protected readonly archived = computed(
    () => this.property.hasValue() && this.property.value().archivedAt != null,
  );
  /** Changes are possible for editors as long as the property is not archived. */
  protected readonly canEdit = computed(
    () => this.currentUser.canEditMasterData() && !this.archived(),
  );
  /** Heating setup and fuel stocks (requirement 028). */
  protected readonly canConfirmSubsidyEnd = computed(
    () => this.currentUser.canConfirmSubsidyEnd() && !this.archived(),
  );
  protected readonly canEditHeating = computed(
    () => this.currentUser.canPrepareStatements() && !this.archived(),
  );
  /** WEG community, co-ownership shares (requirement 029). */
  protected readonly canEditCondominium = computed(
    () => this.currentUser.canEditCondominium() && !this.archived(),
  );
  /** Management fees and payouts to owners (requirement 023). */
  protected readonly canEditOwnerAccounting = computed(
    () => this.currentUser.canEditAccounting() && !this.archived(),
  );
  /** Readings are recorded by accountants too. */
  protected readonly canRecord = computed(
    () => this.currentUser.canEditMeterReadings() && !this.archived(),
  );
  protected readonly leaseSource = computed<LeaseSource>(() => ({
    kind: 'property',
    propertyId: Number(this.id()),
  }));
  /** Documents of the property and its units; units are labelled with their building if there are several. */
  protected readonly documentOwner = computed<DocumentOwner | null>(() => {
    if (!this.property.hasValue()) {
      return null;
    }
    const property = this.property.value();
    const units = this.units.hasValue() ? this.units.value() : [];
    return {
      kind: 'property',
      propertyId: property.id,
      units: units.map((unit) => ({
        id: unit.id,
        label:
          property.buildings.length > 1
            ? `${unit.name} (${property.buildings.find((b) => b.id === unit.buildingId)?.name ?? ''})`
            : unit.name,
      })),
    };
  });
  /** With one building its data is shown as part of the property (decision 12). */
  protected readonly singleBuilding = computed(() => {
    const buildings = this.property.hasValue() ? this.property.value().buildings : [];
    return buildings.length === 1 ? buildings[0] : null;
  });

  protected readonly buildingColumns = [
    'name',
    'address',
    'yearOfConstruction',
    'residentialAreaSqm',
    'commercialAreaSqm',
    'numberOfFloors',
    'actions',
  ];
  /** The building column is shown only with more than one building. */
  /** Units for the picture gallery (filter and upload). */
  protected readonly unitOptions = computed(() =>
    (this.units.hasValue() ? this.units.value() : []).map(({ id, name }) => ({ id, name })),
  );
  protected readonly unitColumns = computed(() => {
    const several = this.property.hasValue() && this.property.value().buildings.length > 1;
    return [
      'name',
      'type',
      ...(several ? ['building'] : []),
      'floor',
      'areaSqm',
      'numberOfRooms',
      'actions',
    ];
  });
  protected readonly formatAddress = formatAddress;
  protected readonly formatDate = formatDate;
  protected readonly formatDecimal = formatDecimal;

  /** Area with unit, or a dash if unknown. */
  protected formatArea(value: number | null | undefined, language: string): string {
    return value === null || value === undefined ? '–' : `${formatDecimal(value, language)} m²`;
  }

  protected async edit(property: PropertyResponse): Promise<void> {
    const result = await firstValueFrom(
      this.dialog
        .open<PropertyFormDialog, PropertyFormData, PropertyFormResult>(PropertyFormDialog, {
          data: { property },
        })
        .afterClosed(),
    );
    this.applyResult(result);
  }

  protected async editBuilding(
    property: PropertyResponse,
    building?: BuildingResponse,
  ): Promise<void> {
    const result = await firstValueFrom(
      this.dialog
        .open<BuildingFormDialog, BuildingFormData, BuildingFormResult>(BuildingFormDialog, {
          data: { propertyId: property.id, building },
        })
        .afterClosed(),
    );
    if (result) {
      this.property.reload();
    }
  }

  protected async setArchived(property: PropertyResponse, archive: boolean): Promise<void> {
    await this.run(async () => {
      const params = { id: property.id, body: { version: property.version } };
      const saved = archive
        ? await this.api.invoke(archiveProperty, params)
        : await this.api.invoke(restoreProperty, params);
      this.property.set(saved);
      this.feedback.saved();
    });
  }

  /** An appointment about the property (requirement 216, decision 482): its name as title, its address as place. */
  protected async planAppointment(property: PropertyResponse): Promise<void> {
    const { openAppointmentDialog } = await import('../calendar/appointment-dialog');
    openAppointmentDialog(this.dialog, {
      title: property.name,
      place: formatAddress(property.address),
      links: { propertyId: property.id },
    });
  }

  protected async delete(property: PropertyResponse): Promise<void> {
    // Requirement 216: the confirmation names the upcoming appointments that are cancelled with the property.
    const note = await appointmentsCancelledNote(this.api, { propertyId: property.id });
    const confirmed = await confirm(this.dialog, {
      titleKey: 'properties.delete.title',
      messageKey: 'properties.delete.message',
      messageParams: { name: property.name },
      confirmKey: 'common.delete',
      ...note,
    });
    if (!confirmed) {
      return;
    }
    await this.run(async () => {
      await this.api.invoke(deleteProperty, { id: property.id, version: property.version });
      await this.router.navigate(['/properties']);
    });
  }

  protected async deleteBuilding(
    property: PropertyResponse,
    building: BuildingResponse,
  ): Promise<void> {
    const confirmed = await confirm(this.dialog, {
      titleKey: 'buildings.delete.title',
      messageKey: 'buildings.delete.message',
      messageParams: { name: building.name },
      confirmKey: 'common.delete',
    });
    if (!confirmed) {
      return;
    }
    await this.run(async () => {
      await this.api.invoke(deleteBuilding, {
        id: property.id,
        buildingId: building.id,
        version: building.version,
      });
      this.property.reload();
    });
  }

  protected buildingName(property: PropertyResponse, buildingId: number): string {
    return property.buildings.find((building) => building.id === buildingId)?.name ?? '';
  }

  protected async editUnit(property: PropertyResponse, unit?: UnitResponse): Promise<void> {
    const result = await firstValueFrom(
      this.dialog
        .open<UnitFormDialog, UnitFormData, UnitFormResult>(UnitFormDialog, {
          data: {
            propertyId: property.id,
            buildings: property.buildings.map(({ id, name }) => ({ id, name })),
            jurisdiction: property.jurisdiction,
            unit,
          },
        })
        .afterClosed(),
    );
    if (result) {
      this.units.reload();
    }
  }

  /** The binding of a subsidized unit ended: confirm the end or its extension (requirement 048). */
  protected async confirmSubsidyEnd(property: PropertyResponse, unit: UnitResponse): Promise<void> {
    const confirmed = await firstValueFrom(
      this.dialog
        .open<SubsidyEndDialog, SubsidyEndData, boolean>(SubsidyEndDialog, {
          data: {
            unitName: unit.name,
            bindingUntil: unit.subsidyBindingUntil ?? '',
            version: unit.version,
            confirm: (body) =>
              this.api.invoke(confirmSubsidyEnd, {
                propertyId: property.id,
                unitId: unit.id,
                body,
              }),
          },
        })
        .afterClosed(),
    );
    if (confirmed) {
      this.units.reload();
    }
  }

  protected async deleteUnit(property: PropertyResponse, unit: UnitResponse): Promise<void> {
    const note = await appointmentsCancelledNote(this.api, { unitId: unit.id });
    const confirmed = await confirm(this.dialog, {
      titleKey: 'units.delete.title',
      messageKey: 'units.delete.message',
      messageParams: { name: unit.name },
      confirmKey: 'common.delete',
      ...note,
    });
    if (!confirmed) {
      return;
    }
    await this.run(async () => {
      await this.api.invoke(deleteUnit, {
        propertyId: property.id,
        unitId: unit.id,
        version: unit.version,
      });
      this.units.reload();
    });
  }

  private applyResult(result: PropertyFormResult): void {
    if (result === 'reload') {
      this.property.reload();
    } else if (result) {
      this.property.set(result);
    }
  }

  private async run(action: () => Promise<void>): Promise<void> {
    this.busy.set(true);
    try {
      await action();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.property.reload());
    } finally {
      this.busy.set(false);
    }
  }

  /** A circular to the tenants of the property (requirement 178). */
  protected async circular(propertyId: number): Promise<void> {
    await openCircular(this.dialog, { propertyId });
  }

  protected async serialLetter(propertyId: number): Promise<void> {
    await this.letterActions.serial(propertyId);
  }
}
