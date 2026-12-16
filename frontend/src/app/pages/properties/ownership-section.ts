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
import { MatChipsModule } from '@angular/material/chips';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatTableModule } from '@angular/material/table';
import { MatTooltipModule } from '@angular/material/tooltip';
import { RouterLink } from '@angular/router';
import { TranslocoDirective } from '@jsverse/transloco';
import { RowLink } from '../../core/list/row-link.directive';
import { firstValueFrom } from 'rxjs';

import {
  Api,
  BuildingResponse,
  OwnershipResponse,
  UnitResponse,
  deleteOwnership,
  listPropertyOwnerships,
} from '../../api';
import { confirm } from '../../core/dialog/confirm-dialog';
import { formatPeriod } from '../../core/format';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import {
  OwnershipFormData,
  OwnershipFormDialog,
  OwnershipFormResult,
  OwnershipUnitOption,
} from './ownership-form-dialog';
import { HelpLink } from '../../help/help-link';
import { SectionHeader } from '../../core/layout/section-header';
import { Status } from '../../core/status/status';
import { Notice } from '../../core/layout/notice';

/**
 * Owners of a property and its units with share and period (requirement 004). Shares that do not
 * add up to 1/1 are shown as a warning only (decision 13).
 */
@Component({
  selector: 'ot-ownership-section',
  imports: [
    MatMenuModule,
    Notice,
    Status,
    SectionHeader,
    RowLink,
    HelpLink,
    RouterLink,
    MatButtonModule,
    MatChipsModule,
    MatIconModule,
    MatTableModule,
    MatTooltipModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './ownership-section.html',
  styleUrls: ['./property-detail-page.scss', './ownership-section.scss'],
})
export class OwnershipSection {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly feedback = inject(SaveFeedback);

  readonly propertyId = input.required<number>();
  readonly buildings = input.required<readonly BuildingResponse[]>();
  readonly units = input.required<readonly UnitResponse[]>();
  /** Editors of a property that is not archived. */
  readonly canEdit = input.required<boolean>();

  protected readonly ownerships = resource({
    params: () => ({ propertyId: this.propertyId() }),
    loader: ({ params }) => this.api.invoke(listPropertyOwnerships, params),
  });
  protected readonly busy = signal(false);

  protected readonly columns = ['owner', 'scope', 'share', 'period', 'actions'];
  /** Scopes whose current shares do not add up to 1/1. */
  protected readonly incompleteTotals = computed(() =>
    this.ownerships.hasValue()
      ? this.ownerships.value().shareTotals.filter((total) => !total.complete)
      : [],
  );
  /** Units as choices, with the building if the property has several. */
  private readonly unitOptions = computed<OwnershipUnitOption[]>(() => {
    const buildings = this.buildings();
    return this.units().map((unit) => ({
      id: unit.id,
      label:
        buildings.length > 1
          ? `${unit.name} (${buildings.find((b) => b.id === unit.buildingId)?.name ?? ''})`
          : unit.name,
    }));
  });
  protected readonly formatPeriod = formatPeriod;

  /** Unit names from the loaded units, so a renamed unit shows its new name. */
  protected unitLabel(unitId: number | undefined, fallback: string | undefined): string {
    return this.unitOptions().find((unit) => unit.id === unitId)?.label ?? fallback ?? '';
  }

  protected async edit(ownership?: OwnershipResponse): Promise<void> {
    const result = await firstValueFrom(
      this.dialog
        .open<OwnershipFormDialog, OwnershipFormData, OwnershipFormResult>(OwnershipFormDialog, {
          data: { propertyId: this.propertyId(), units: this.unitOptions(), ownership },
        })
        .afterClosed(),
    );
    if (result) {
      this.ownerships.reload();
    }
  }

  protected async delete(ownership: OwnershipResponse): Promise<void> {
    const confirmed = await confirm(this.dialog, {
      titleKey: 'ownerships.delete.title',
      messageKey: 'ownerships.delete.message',
      messageParams: { name: ownership.ownerName },
      confirmKey: 'common.delete',
    });
    if (!confirmed) {
      return;
    }
    this.busy.set(true);
    try {
      await this.api.invoke(deleteOwnership, {
        propertyId: ownership.propertyId,
        ownershipId: ownership.id,
        version: ownership.version,
      });
      this.ownerships.reload();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.ownerships.reload());
    } finally {
      this.busy.set(false);
    }
  }
}
