import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  resource,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatChipsModule } from '@angular/material/chips';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatMenuModule } from '@angular/material/menu';
import { MatTooltipModule } from '@angular/material/tooltip';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatTableModule } from '@angular/material/table';
import { Router, RouterLink } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { RowLink } from '../../core/list/row-link.directive';
import { Crumb, PageHeader } from '../../core/layout/page-header';
import { firstValueFrom } from 'rxjs';

import {
  Api,
  LeaseResponse,
  OccupancyEntryResponse,
  PartyResponse,
  OwnershipResponse,
  getLease,
  getProperty,
  getPropertyCommunity,
  getUnit,
  getUnitOccupancy,
  listAllocationValues,
  listPropertyOwnerships,
  listUnitAccounts,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { formatDate, formatDecimal, formatMoney, formatPeriod } from '../../core/format';
import { NotesCard } from '../communication/notes-card';
import { TabGroup, TabGroups } from '../../core/tabs/tab-groups';
import { TabState } from '../../core/tabs/tab-state';
import { HelpLink } from '../../help/help-link';
import { ChangeInfo } from '../audit/change-info';
import { DocumentSection } from '../documents/document-section';
import { CommunicationTimeline } from '../communication/communication-timeline';
import { DocumentOwner } from '../documents/document-upload-dialog';
import { PictureGallery } from '../documents/picture-gallery';
import { Thumbnail } from '../documents/thumbnail';
import { MeterSection } from '../meters/meter-section';
import { UnitConsumptionSection } from '../metering/unit-consumption-section';
import { UnitFormData, UnitFormDialog, UnitFormResult } from '../properties/unit-form-dialog';
import { ComponentSection } from '../tasks/component-section';
import { TaskSection } from '../tasks/task-section';
import { TicketSection } from '../tickets/ticket-section';
import { today as todayIso } from '../tasks/tasks';

/**
 * One unit with everything about it (requirement 058, decision 166): overview, the leases with the vacancies between
 * them, meters and components, pictures, tickets and tasks, documents and the history. Editing reuses the dialogs and
 * sections of the property page.
 */
import { ProcessSection } from '../processes/process-section';
import { SaleSection } from '../sales/sale-section';
import { JurisdictionInfo } from '../../core/jurisdiction/jurisdiction';
import { prepareListing as openListingDialog } from '../reletting/prepare-listing';
import { Notify } from '../../core/notify';
import { SectionHeader } from '../../core/layout/section-header';
import { Status } from '../../core/status/status';
import { Notice } from '../../core/layout/notice';
import { placeOf } from '../calendar/object-appointments';
@Component({
  selector: 'ot-unit-detail-page',
  imports: [
    Notice,
    Status,
    SectionHeader,
    RowLink,
    PageHeader,
    NotesCard,
    TabGroups,
    CommunicationTimeline,
    JurisdictionInfo,
    ChangeInfo,
    ProcessSection,
    SaleSection,
    ComponentSection,
    DocumentSection,
    HelpLink,
    MatButtonModule,
    MatCardModule,
    MatChipsModule,
    MatIconModule,
    MatMenuModule,
    MatProgressBarModule,
    MatTableModule,
    MatTooltipModule,
    MeterSection,
    UnitConsumptionSection,
    PictureGallery,
    RouterLink,
    TaskSection,
    Thumbnail,
    TicketSection,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './unit-detail-page.html',
  styleUrls: ['../properties/property-detail-page.scss', './unit-detail-page.scss'],
})
export class UnitDetailPage {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly router = inject(Router);
  private readonly notify = inject(Notify);
  protected readonly currentUser = inject(CurrentUserService);

  /** Route parameter, bound via withComponentInputBinding(). */
  readonly id = input.required<string>();

  /** The tabs in groups (requirement 123, decision 356); the history opens from the change info line. */
  protected readonly tabGroups: readonly TabGroup[] = [
    {
      name: 'overview',
      icon: 'dashboard',
      label: 'tabGroups.overview',
      tabs: [{ name: 'overview', icon: 'dashboard', label: 'units.page.tabs.overview' }],
    },
    {
      name: 'letting',
      icon: 'description',
      label: 'tabGroups.letting',
      tabs: [{ name: 'leases', icon: 'description', label: 'units.page.tabs.leases' }],
    },
    {
      name: 'operation',
      icon: 'build',
      label: 'tabGroups.operation',
      tabs: [
        { name: 'meters', icon: 'speed', label: 'units.page.tabs.meters' },
        { name: 'tickets', icon: 'build', label: 'units.page.tabs.tickets' },
        { name: 'processes', icon: 'account_tree', label: 'units.page.tabs.processes' },
      ],
    },
    {
      name: 'file',
      icon: 'folder',
      label: 'tabGroups.file',
      tabs: [
        { name: 'pictures', icon: 'photo_library', label: 'units.page.tabs.pictures' },
        { name: 'documents', icon: 'folder', label: 'units.page.tabs.documents' },
        { name: 'communication', icon: 'forum', label: 'communication.tab' },
      ],
    },
  ];

  protected readonly tabs = new TabState(
    computed(() => [
      'overview',
      'leases',
      'meters',
      'pictures',
      'tickets',
      'documents',
      ...(this.currentUser.canSeePersonalData() ? ['communication'] : []),
      'processes',
    ]),
  );

  private readonly transloco = inject(TranslocoService);

  /** An appointment about the unit (requirement 216, decision 482): its name as title, address and name as place. */
  protected async planAppointment(unit: { id: number; name: string }): Promise<void> {
    const propertyId = this.propertyId();
    if (propertyId === undefined) {
      return;
    }
    const [{ openAppointmentDialog }, place] = await Promise.all([
      import('../calendar/appointment-dialog'),
      placeOf(this.api, propertyId, unit.name),
    ]);
    openAppointmentDialog(this.dialog, {
      title: unit.name,
      place,
      links: { unitId: unit.id, propertyId },
    });
  }

  /** "Prepare listing" (requirement 180, decision 500): a vacant or terminated unit is marketed. */
  protected async prepareListing(): Promise<void> {
    const propertyId = this.propertyId();
    if (propertyId === undefined) {
      return;
    }
    await openListingDialog(
      this.api,
      this.dialog,
      this.router,
      { id: Number(this.id()), propertyId },
      () => this.notify.error(this.transloco.translate('reletting.notAvailable')),
    );
  }

  protected readonly detail = resource({
    params: () => ({ unitId: Number(this.id()) }),
    loader: ({ params }) => this.api.invoke(getUnit, params),
  });
  private readonly propertyId = computed(() =>
    this.detail.hasValue() ? this.detail.value().propertyId : undefined,
  );
  protected readonly property = resource({
    params: () => {
      const id = this.propertyId();
      return id === undefined ? undefined : { id };
    },
    loader: ({ params }) => this.api.invoke(getProperty, params),
  });
  protected readonly occupancy = resource({
    params: () => ({ unitId: Number(this.id()) }),
    loader: ({ params }) => this.api.invoke(getUnitOccupancy, params),
  });
  protected readonly currentLease = resource({
    params: () => {
      const id = this.occupancy.hasValue() ? this.occupancy.value().currentLeaseId : undefined;
      return id === undefined ? undefined : { id };
    },
    loader: ({ params }) => this.api.invoke(getLease, params),
  });
  private readonly ownerships = resource({
    params: () => {
      const propertyId = this.propertyId();
      return propertyId === undefined ? undefined : { propertyId };
    },
    loader: ({ params }) => this.api.invoke(listPropertyOwnerships, params),
  });
  private readonly allocationValues = resource({
    params: () => {
      const propertyId = this.propertyId();
      return propertyId === undefined ? undefined : { propertyId };
    },
    loader: ({ params }) => this.api.invoke(listAllocationValues, params),
  });
  /** The WEG unit account of the unit today; none for properties without a community. */
  protected readonly unitAccount = resource({
    params: () => {
      const propertyId = this.propertyId();
      return propertyId === undefined ? undefined : { propertyId, unitId: Number(this.id()) };
    },
    loader: async ({ params }) => {
      let communityId: number;
      try {
        communityId = (
          await this.api.invoke(getPropertyCommunity, { propertyId: params.propertyId })
        ).id;
      } catch {
        return null;
      }
      const accounts = await this.api.invoke(listUnitAccounts, { id: communityId });
      return accounts.find((a) => a.unitId === params.unitId && !a.validTo) ?? null;
    },
  });

  protected readonly archived = computed(
    () => this.property.hasValue() && this.property.value().archivedAt != null,
  );
  protected readonly canEdit = computed(
    () => this.currentUser.canEditMasterData() && !this.archived(),
  );
  /** "Plan appointment" (requirement 216): everyone who plans tasks, not on archived properties. */
  protected readonly canPlan = computed(() => this.currentUser.canEditTasks() && !this.archived());
  protected readonly canRecord = computed(
    () => this.currentUser.canEditMeterReadings() && !this.archived(),
  );
  protected readonly building = computed(() => {
    if (!this.detail.hasValue() || !this.property.hasValue()) {
      return null;
    }
    const buildingId = this.detail.value().unit.buildingId;
    return this.property.value().buildings.find((b) => b.id === buildingId) ?? null;
  });
  /** The way back (requirement 133): properties › property › building (when there are several) › unit. */
  protected readonly crumbs = computed<readonly Crumb[]>(() => {
    const t = (key: string) => this.transloco.translate(key);
    const crumbs: Crumb[] = [{ label: t('properties.title'), link: '/properties' }];
    if (this.detail.hasValue()) {
      const d = this.detail.value();
      crumbs.push({
        label: this.property.hasValue() ? this.property.value().name : '…',
        link: ['/properties', d.propertyId],
        testId: 'unit-property-link',
      });
      const b = this.building();
      if (b && this.property.hasValue() && this.property.value().buildings.length > 1) {
        crumbs.push({ label: b.name });
      }
      crumbs.push({ label: d.unit.name });
    }
    return crumbs;
  });
  /** Owners of the unit today; the owners of the whole property if the unit has none of its own. */
  protected readonly owners = computed<{
    readonly viaProperty: boolean;
    readonly list: readonly OwnershipResponse[];
  }>(() => {
    const all = this.ownerships.hasValue() ? this.ownerships.value().ownerships : [];
    const unitId = Number(this.id());
    const current = all.filter((o) => o.status === 'CURRENT');
    const own = current.filter((o) => o.unitId === unitId);
    return own.length > 0
      ? { viaProperty: false, list: own }
      : { viaProperty: true, list: current.filter((o) => o.unitId == null) };
  });
  /** Allocation values valid today, one per key. */
  protected readonly values = computed(() => {
    const today = todayIso();
    const unitId = Number(this.id());
    return (this.allocationValues.hasValue() ? this.allocationValues.value() : []).filter(
      (v) =>
        v.unitId === unitId &&
        (!v.validFrom || v.validFrom <= today) &&
        (!v.validTo || v.validTo >= today),
    );
  });
  protected readonly otherUnits = computed(() => {
    const lease = this.currentLease.hasValue() ? this.currentLease.value() : null;
    const unitId = Number(this.id());
    return lease ? lease.units.filter((u) => u.id !== unitId).map((u) => u.name) : [];
  });
  protected readonly documentOwner = computed<DocumentOwner | null>(() => {
    if (!this.detail.hasValue()) {
      return null;
    }
    const { propertyId, unit } = this.detail.value();
    return {
      kind: 'property',
      propertyId,
      units: [{ id: unit.id, label: unit.name }],
      unitId: unit.id,
    };
  });
  /** Leases of the unit for their document sections, newest first. */
  protected readonly leaseEntries = computed(() =>
    (this.occupancy.hasValue() ? this.occupancy.value().entries : []).filter(
      (e): e is OccupancyEntryResponse & { lease: NonNullable<OccupancyEntryResponse['lease']> } =>
        !!e.lease,
    ),
  );

  protected readonly leaseColumns = ['period', 'tenant', 'status', 'rent'];
  protected readonly formatDate = formatDate;
  protected readonly formatDecimal = formatDecimal;
  protected readonly formatMoney = formatMoney;
  protected readonly formatPeriod = formatPeriod;

  /** Tenants of the lease valid today. */
  protected currentTenants(lease: LeaseResponse): PartyResponse[] {
    const today = todayIso();
    return lease.parties.filter(
      (p) =>
        p.role === 'TENANT' &&
        (!p.validFrom || p.validFrom <= today) &&
        (!p.validTo || p.validTo >= today),
    );
  }

  protected area(value: number | null | undefined, language: string): string {
    return value === null || value === undefined ? '–' : `${formatDecimal(value, language)} m²`;
  }

  protected async edit(): Promise<void> {
    if (!this.detail.hasValue() || !this.property.hasValue()) {
      return;
    }
    const property = this.property.value();
    const result = await firstValueFrom(
      this.dialog
        .open<UnitFormDialog, UnitFormData, UnitFormResult>(UnitFormDialog, {
          data: {
            propertyId: property.id,
            buildings: property.buildings.map(({ id, name }) => ({ id, name })),
            jurisdiction: property.jurisdiction,
            unit: this.detail.value().unit,
          },
        })
        .afterClosed(),
    );
    if (result) {
      this.detail.reload();
    }
  }
}
