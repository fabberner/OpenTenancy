import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  resource,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatMenuModule } from '@angular/material/menu';
import { MatPaginatorModule } from '@angular/material/paginator';
import { MatSortModule } from '@angular/material/sort';
import { MatTableModule } from '@angular/material/table';
import { MatTooltipModule } from '@angular/material/tooltip';
import { Router } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';

import { Api } from '../../api/api';
import { deleteInspection } from '../../api/fn/inspections/delete-inspection';
import { downloadInspectionPlan } from '../../api/fn/inspections/download-inspection-plan';
import { getInspectionCatalogue } from '../../api/fn/inspections/get-inspection-catalogue';
import { listInspections } from '../../api/fn/inspections/list-inspections';
import { orderInspection } from '../../api/fn/inspections/order-inspection';
import { getUnit } from '../../api/fn/units/get-unit';
import type { CompletionResponse } from '../../api/models/completion-response';
import type { InspectionResponse } from '../../api/models/inspection-response';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { confirm } from '../../core/dialog/confirm-dialog';
import { appointmentsCancelledNote, placeOf } from '../calendar/object-appointments';
import { saveFile } from '../../core/files/save-file';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { formatDate } from '../../core/format';
import { optionalId, translatedOptions } from '../../core/list/filter-options';
import { FilterOption, LIST_TOOLBAR } from '../../core/list/list-toolbar';
import { UserOptions, assigneeFilter } from '../../core/list/user-options';
import { PAGE_SIZE_OPTIONS, PagedList, single } from '../../core/list/paged-list';
import { PropertyOptions } from '../../core/list/property-options';
import { PhoneCards } from '../../core/layout/phone-cards';
import { InspectionCompleteDialog } from './inspection-complete-dialog';
import { InspectionDialog, InspectionDialogData } from './inspection-dialog';
import { InspectionHistoryDialog } from './inspection-history-dialog';
import { INSPECTION_STATUSES, InspectionStatus, inspectionIcon } from './inspections';
import { openCircular } from '../circulars/circular-list';
import { startSiteInspection } from '../site-inspections/site-inspection-list';
import { PaginatorVisibility } from '../../core/list/paginator-visibility';
import { dialogSize } from '../../core/dialog/dialog-size';
import { SectionHeader } from '../../core/layout/section-header';

/** The circular template for a kind of inspection; the general one for all others. */
const CIRCULAR_TEMPLATES: Readonly<Record<string, string>> = {
  HEATING_MAINTENANCE: 'CIRCULAR_HEATING',
  CHIMNEY_SWEEP: 'CIRCULAR_CHIMNEY',
};

/**
 * The inspection plan of all properties or of one (requirement 175, decision 470): by due date, overdue and due
 * marked with an icon; complete, order, history and the PDF of a property.
 */
@Component({
  selector: 'ot-inspection-list',
  imports: [
    SectionHeader,
    PaginatorVisibility,
    LIST_TOOLBAR,
    MatButtonModule,
    MatIconModule,
    MatMenuModule,
    MatPaginatorModule,
    MatSortModule,
    MatTableModule,
    MatTooltipModule,
    PhoneCards,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrls: ['../properties/property-list-page.scss', '../accounting/payments-page.scss'],
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      <!-- Requirement 192: on the inspection plan page the main action is in the page header; in a property the
           section has its title and "+" text button (requirement 133). -->
      @if (propertyId()) {
        <ot-section-header>
          <h2>{{ t('inspections.title') }}</h2>
          <button matButton type="button" (click)="pdf()" data-testid="inspection-plan-pdf">
            <mat-icon>picture_as_pdf</mat-icon>{{ t('inspections.printPlan') }}
          </button>
          @if (currentUser.canEditMasterData()) {
            <button matButton type="button" (click)="create()" data-testid="inspection-create">
              <mat-icon>add</mat-icon>{{ t('inspections.create') }}
            </button>
          }
        </ot-section-header>
      }
      <ot-list-toolbar
        [list]="inspections"
        [searchLabel]="t('inspections.search')"
        searchTestId="inspection-search"
      >
        <ot-filter-chip
          [list]="inspections"
          name="status"
          [label]="t('inspections.fields.status')"
          [options]="statusOptions()"
          testId="inspection-status-filter"
        />
        @if (!propertyId()) {
          <ot-filter-chip
            [list]="inspections"
            name="propertyId"
            [label]="t('inspections.fields.property')"
            [options]="propertyOptions.options()"
            testId="inspection-property-filter"
          />
        }
        <ot-filter-chip
          [list]="inspections"
          name="kind"
          [label]="t('inspections.filters.kind')"
          [options]="kindOptions()"
          testId="inspection-kind-filter"
        />
        <ot-filter-chip
          [list]="inspections"
          name="responsibleUserId"
          [label]="t('inspections.filters.responsible')"
          [options]="responsibleOptions()"
          testId="inspection-responsible-filter"
        />
      </ot-list-toolbar>
      <table
        mat-table
        otPhoneCards="name"
        [phoneHidden]="['responsible', 'last']"
        matSort
        [matSortActive]="inspections.sortActive()"
        [matSortDirection]="inspections.sortDirection()"
        (matSortChange)="inspections.onSort($event)"
        class="table"
        [dataSource]="inspections.items()"
        [trackBy]="trackById"
        data-testid="inspections"
      >
        <ng-container matColumnDef="name">
          <th mat-header-cell *matHeaderCellDef mat-sort-header>
            {{ t('inspections.fields.name') }}
          </th>
          <td mat-cell *matCellDef="let i" [attr.data-testid]="'inspection-' + i.id">
            {{ i.name }}
            <div class="hint">
              @if (!propertyId()) {
                {{ i.propertyName }}
              }
              @if (i.place) {
                · {{ i.place }}
              }
              @if (i.componentName) {
                · {{ i.componentName }}
              }
              · {{ t('inspections.every', { months: i.intervalMonths }) }}
              @if (i.legalBasis) {
                · {{ i.legalBasis }}
              }
            </div>
          </td>
        </ng-container>
        <ng-container matColumnDef="responsible">
          <th mat-header-cell *matHeaderCellDef>{{ t('inspections.fields.responsible') }}</th>
          <td mat-cell *matCellDef="let i">{{ i.responsibleName ?? '–' }}</td>
        </ng-container>
        <ng-container matColumnDef="last">
          <th mat-header-cell *matHeaderCellDef>{{ t('inspections.fields.lastDate') }}</th>
          <td mat-cell *matCellDef="let i">
            @if (i.lastDoneDate) {
              {{ formatDate(i.lastDoneDate, lang) }}
              <div class="hint">
                {{ t('inspections.results.' + i.lastResult) }}
                @if (i.withoutProof) {
                  ·
                  <span [attr.data-testid]="'inspection-without-proof-' + i.id">{{
                    t('inspections.withoutProof')
                  }}</span>
                }
              </div>
            } @else if (i.lastDate) {
              {{ formatDate(i.lastDate, lang) }}
            } @else {
              {{ t('inspections.never') }}
            }
          </td>
        </ng-container>
        <ng-container matColumnDef="due">
          <th mat-header-cell *matHeaderCellDef mat-sort-header>
            {{ t('inspections.fields.due') }}
          </th>
          <td
            mat-cell
            *matCellDef="let i"
            [class]="'due due-' + i.status"
            [attr.data-testid]="'inspection-status-' + i.id"
          >
            <mat-icon inline>{{ inspectionIcon(i.status) }}</mat-icon>
            {{ formatDate(i.dueDate, lang) }}
            <div class="hint">{{ t('inspections.statuses.' + i.status) }}</div>
          </td>
        </ng-container>
        <ng-container matColumnDef="actions">
          <th mat-header-cell *matHeaderCellDef></th>
          <td mat-cell *matCellDef="let i" class="row-actions">
            @if (currentUser.canEditTasks()) {
              <button
                matIconButton
                type="button"
                (click)="complete(i)"
                [attr.aria-label]="t('inspections.complete')"
                [matTooltip]="t('inspections.complete')"
                [attr.data-testid]="'inspection-complete-' + i.id"
              >
                <mat-icon>task_alt</mat-icon>
              </button>
            }
            <button
              matIconButton
              type="button"
              [matMenuTriggerFor]="menu"
              [attr.aria-label]="t('inspections.more')"
              [matTooltip]="t('inspections.more')"
              [attr.data-testid]="'inspection-menu-' + i.id"
            >
              <mat-icon>more_vert</mat-icon>
            </button>
            <mat-menu #menu="matMenu">
              <button mat-menu-item type="button" (click)="history(i)">
                <mat-icon>history</mat-icon>{{ t('inspections.history') }}
              </button>
              @if (currentUser.canEditTasks() && !archived()) {
                <button
                  mat-menu-item
                  type="button"
                  (click)="planAppointment(i)"
                  [attr.data-testid]="'inspection-plan-appointment-' + i.id"
                >
                  <mat-icon>event</mat-icon>{{ t('appointments.plan') }}
                </button>
              }
              @if (currentUser.canEditTasks() && i.contractorId) {
                <button
                  mat-menu-item
                  type="button"
                  (click)="order(i)"
                  [attr.data-testid]="'inspection-order-' + i.id"
                >
                  <mat-icon>engineering</mat-icon>{{ t('inspections.order') }}
                </button>
              }
              @if (i.kind === 'SITE_INSPECTION' && currentUser.canDoSiteInspections()) {
                <button
                  mat-menu-item
                  type="button"
                  (click)="startWalkThrough(i)"
                  [attr.data-testid]="'inspection-site-inspection-' + i.id"
                >
                  <mat-icon>checklist</mat-icon>{{ t('siteInspections.start.action') }}
                </button>
              }
              @if (currentUser.canWriteLetters()) {
                <button
                  mat-menu-item
                  type="button"
                  (click)="informTenants(i)"
                  [attr.data-testid]="'inspection-circular-' + i.id"
                >
                  <mat-icon>campaign</mat-icon>{{ t('circulars.informTenants') }}
                </button>
              }
              @if (currentUser.canEditMasterData()) {
                <button mat-menu-item type="button" (click)="edit(i)">
                  <mat-icon>edit</mat-icon>{{ t('common.edit') }}
                </button>
                <button mat-menu-item type="button" (click)="remove(i)">
                  <mat-icon>delete</mat-icon>{{ t('common.delete') }}
                </button>
              }
            </mat-menu>
          </td>
        </ng-container>
        <tr mat-header-row *matHeaderRowDef="columns"></tr>
        <tr mat-row *matRowDef="let i; columns: columns"></tr>
        <tr class="mat-row" *matNoDataRow>
          <td class="mat-cell empty" [attr.colspan]="columns.length">
            {{ t('inspections.empty') }}
          </td>
        </tr>
      </table>
      <mat-paginator
        [length]="inspections.totalItems()"
        [pageIndex]="inspections.pageIndex()"
        [pageSize]="inspections.pageSize()"
        [pageSizeOptions]="pageSizeOptions"
        (page)="inspections.onPage($event)"
      />
    </ng-container>
  `,
  styles: `
    .spacer {
      flex: 1;
    }
    .due-OVERDUE {
      color: var(--mat-sys-error);
      font-weight: 500;
    }
    .due-DUE {
      font-weight: 500;
    }
    .row-actions {
      text-align: right;
      white-space: nowrap;
    }
  `,
})
export class InspectionList {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly router = inject(Router);
  private readonly feedback = inject(SaveFeedback);
  private readonly transloco = inject(TranslocoService);
  protected readonly currentUser = inject(CurrentUserService);
  protected readonly propertyOptions = inject(PropertyOptions);

  /** Only the inspections of this property; empty for all. */
  readonly propertyId = input<number>();
  /** On an archived property nothing new is planned. */
  readonly archived = input(false);

  protected readonly inspections = new PagedList<InspectionResponse, { propertyId?: number }>(
    ({ filters, propertyId, ...query }) =>
      this.api.invoke(listInspections, {
        ...query,
        status: single(filters?.['status']) as InspectionStatus | 'WITHOUT_PROOF' | undefined,
        propertyId: propertyId ?? optionalId(single(filters?.['propertyId'])),
        kind: single(filters?.['kind']),
        responsibleUserId: assigneeFilter(single(filters?.['responsibleUserId']), () =>
          this.currentUser.userId(),
        ).assigneeId,
      }),
    () => ({ propertyId: this.propertyId() }),
    {
      filters: ['status', 'propertyId', 'kind', 'responsibleUserId'],
      allowed: { status: INSPECTION_STATUSES },
      sortable: ['due', 'name', 'property'],
      defaultSort: 'due',
    },
  );
  protected readonly statusOptions = translatedOptions(
    this.transloco,
    INSPECTION_STATUSES,
    'inspections.statuses.',
  );
  private readonly catalogue = resource({
    loader: () => this.api.invoke(getInspectionCatalogue),
  });
  /** The catalogue kinds, the maintenance moved from components and own inspections (`OWN`, requirement 221). */
  private readonly catalogueOptions = translatedOptions(
    this.transloco,
    () => [
      ...(this.catalogue.hasValue() ? this.catalogue.value() : []).map((e) => e.key),
      'MAINTENANCE',
    ],
    'inspections.catalogue.',
  );
  protected readonly kindOptions = computed<readonly FilterOption[]>(() => [
    ...this.catalogueOptions(),
    { value: 'OWN', label: this.transloco.translate('inspections.ownInspection') },
  ]);
  /** Users only (decision 635). */
  protected readonly responsibleOptions = inject(UserOptions).assigneeOptions(false);
  protected readonly columns = ['name', 'responsible', 'last', 'due', 'actions'];
  protected readonly pageSizeOptions = PAGE_SIZE_OPTIONS;
  protected readonly formatDate = formatDate;
  protected readonly inspectionIcon = inspectionIcon;
  protected readonly trackById = (_: number, i: InspectionResponse) => i.id;

  async create(): Promise<void> {
    await this.openDialog({ propertyId: this.propertyId() });
  }

  protected async edit(inspection: InspectionResponse): Promise<void> {
    await this.openDialog({ inspection });
  }

  private async openDialog(data: InspectionDialogData): Promise<void> {
    const saved = await firstValueFrom(
      this.dialog
        .open<InspectionDialog, InspectionDialogData, InspectionResponse>(InspectionDialog, {
          data,
          ...dialogSize('m'),
        })
        .afterClosed(),
    );
    if (saved) {
      this.inspections.reload();
    }
  }

  protected async complete(inspection: InspectionResponse): Promise<void> {
    const result = await firstValueFrom(
      this.dialog
        .open<InspectionCompleteDialog, InspectionResponse, CompletionResponse>(
          InspectionCompleteDialog,
          { data: inspection, ...dialogSize('s') },
        )
        .afterClosed(),
    );
    if (!result) {
      return;
    }
    this.inspections.reload();
    if (result.ticketId) {
      void this.router.navigate(['/tickets', result.ticketId]);
    }
  }

  /** Decision 471: a ticket with the service provider, where the order letter is written. */
  protected async order(inspection: InspectionResponse): Promise<void> {
    try {
      const result = await this.api.invoke(orderInspection, { id: inspection.id });
      void this.router.navigate(['/tickets', result.ticketId]);
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.inspections.reload());
    }
  }

  /** A walk-through that completes this planned site inspection (requirement 179, decision 498). */
  protected startWalkThrough(inspection: InspectionResponse): Promise<void> {
    return startSiteInspection(this.dialog, this.router, {
      propertyId: inspection.propertyId,
      inspectionId: inspection.id,
    });
  }

  /** A circular about the inspection (requirement 178, decision 493), prefilled with its date and place. */
  protected async informTenants(inspection: InspectionResponse): Promise<void> {
    await openCircular(this.dialog, {
      propertyId: inspection.propertyId,
      inspectionId: inspection.id,
      templateCode: CIRCULAR_TEMPLATES[inspection.kind ?? ''] ?? 'CIRCULAR_GENERAL',
      eventDate: inspection.dueDate,
      place: inspection.place,
    });
  }

  protected history(inspection: InspectionResponse): void {
    this.dialog.open(InspectionHistoryDialog, { data: inspection, ...dialogSize('m') });
  }

  /**
   * An appointment for the inspection (requirement 216, decision 482): its name as title, the address (and unit) as
   * place, its contractor as contact.
   */
  protected async planAppointment(inspection: InspectionResponse): Promise<void> {
    let unitName: string | undefined;
    if (inspection.unitId) {
      try {
        unitName = (await this.api.invoke(getUnit, { unitId: inspection.unitId })).unit.name;
      } catch {
        // The place stays editable in the dialog.
      }
    }
    const [{ openAppointmentDialog }, place] = await Promise.all([
      import('../calendar/appointment-dialog'),
      placeOf(this.api, inspection.propertyId, unitName, inspection.place),
    ]);
    openAppointmentDialog(this.dialog, {
      title: inspection.name,
      place,
      links: {
        inspectionId: inspection.id,
        propertyId: inspection.propertyId,
        ...(inspection.unitId ? { unitId: inspection.unitId } : {}),
      },
      contacts: inspection.contractorId
        ? [{ id: inspection.contractorId, displayName: inspection.contractorName ?? '' }]
        : [],
    });
  }

  protected async remove(inspection: InspectionResponse): Promise<void> {
    // Requirement 216: the confirmation names the upcoming appointments that are cancelled with the inspection.
    const note = await appointmentsCancelledNote(this.api, { inspectionId: inspection.id });
    if (
      !(await confirm(this.dialog, {
        titleKey: 'inspections.delete',
        messageKey: 'inspections.deleteConfirm',
        confirmKey: 'common.delete',
        ...note,
      }))
    ) {
      return;
    }
    try {
      await this.api.invoke(deleteInspection, { id: inspection.id, version: inspection.version });
      this.feedback.saved();
      this.inspections.reload();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.inspections.reload());
    }
  }

  protected async pdf(): Promise<void> {
    const id = this.propertyId();
    if (!id) {
      return;
    }
    const language = this.transloco.getActiveLang() === 'en' ? 'en' : 'de';
    saveFile(
      await this.api.invoke(downloadInspectionPlan, { propertyId: id, language }),
      language === 'en' ? 'inspection-plan.pdf' : 'Pruefplan.pdf',
    );
  }
}
