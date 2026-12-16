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
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatTableModule } from '@angular/material/table';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';

import {
  Api,
  BuildingResponse,
  ComponentResponse,
  UnitResponse,
  deleteComponent,
  listComponents,
} from '../../api';
import { confirm } from '../../core/dialog/confirm-dialog';
import { formatDate } from '../../core/format';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { MeterPlace } from '../meters/meters';
import { ComponentDialog, ComponentDialogData } from './component-dialog';
import { TaskBadgeService } from './task-badge.service';
import { today } from './tasks';
import { HelpLink } from '../../help/help-link';
import { SectionHeader } from '../../core/layout/section-header';

/** Building components with maintenance interval, last and next maintenance (requirement 017). */
@Component({
  selector: 'ot-component-section',
  imports: [
    MatMenuModule,
    SectionHeader,
    HelpLink,
    MatButtonModule,
    MatIconModule,
    MatTableModule,
    MatTooltipModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: '../properties/property-detail-page.scss',
  template: `
    <section class="card" data-testid="component-section" *transloco="let t; currentLang as lang">
      <ot-section-header>
        <div class="ot-title">
          <h2>{{ t('components.title') }}</h2>
          <ot-help-link chapter="units" anchor="components" />
        </div>
        @if (canEdit()) {
          <button matButton type="button" data-testid="component-add" (click)="edit()">
            <mat-icon>add</mat-icon>
            {{ t('components.add') }}
          </button>
        }
      </ot-section-header>
      <table mat-table class="table" [dataSource]="shown()" data-testid="component-table">
        <ng-container matColumnDef="component">
          <th mat-header-cell *matHeaderCellDef>{{ t('components.fields.name') }}</th>
          <td mat-cell *matCellDef="let c">
            {{ c.name }}
            <div class="hint">
              {{ t('components.types.' + c.type) }} · {{ c.place }}
              @if (c.location) {
                · {{ c.location }}
              }
            </div>
          </td>
        </ng-container>
        <ng-container matColumnDef="inspections">
          <th mat-header-cell *matHeaderCellDef>{{ t('components.fields.inspections') }}</th>
          <td mat-cell *matCellDef="let c" [attr.data-testid]="'component-inspections-' + c.id">
            {{ c.inspections }}
          </td>
        </ng-container>
        <ng-container matColumnDef="next">
          <th mat-header-cell *matHeaderCellDef>{{ t('components.fields.nextInspection') }}</th>
          <td
            mat-cell
            *matCellDef="let c"
            [class.overdue]="c.nextInspection && c.nextInspection < todayDate"
          >
            {{ formatDate(c.nextInspection, lang) }}
          </td>
        </ng-container>
        <ng-container matColumnDef="actions">
          <th mat-header-cell *matHeaderCellDef></th>
          <td mat-cell *matCellDef="let c" class="row-actions">
            @if (canEdit()) {
              <button
                matIconButton
                type="button"
                [attr.data-testid]="'component-edit-' + c.id"
                [attr.aria-label]="t('common.edit')"
                [matTooltip]="t('common.edit')"
                (click)="edit(c)"
              >
                <mat-icon>edit</mat-icon>
              </button>
              <button
                matIconButton
                type="button"
                [matMenuTriggerFor]="rowMenu0"
                [attr.aria-label]="t('common.more')"
                [matTooltip]="t('common.more')"
              >
                <mat-icon>more_vert</mat-icon>
              </button>
              <mat-menu #rowMenu0="matMenu">
                <button
                  mat-menu-item
                  type="button"
                  [attr.data-testid]="'component-delete-' + c.id"
                  [disabled]="busy()"
                  (click)="remove(c)"
                >
                  <mat-icon>delete</mat-icon>{{ t('common.delete') }}
                </button>
              </mat-menu>
            }
          </td>
        </ng-container>
        <tr mat-header-row *matHeaderRowDef="columns"></tr>
        <tr
          mat-row
          *matRowDef="let c; columns: columns"
          [attr.data-testid]="'component-' + c.id"
        ></tr>
        <tr class="mat-row" *matNoDataRow>
          <td class="mat-cell empty" [attr.colspan]="columns.length">
            {{ t('components.empty') }}
          </td>
        </tr>
      </table>
    </section>
  `,
  styles: `
    .overdue {
      color: var(--mat-sys-error);
      font-weight: 500;
    }
  `,
})
export class ComponentSection {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly feedback = inject(SaveFeedback);
  /** Saving a component creates or closes maintenance tasks. */
  private readonly tasks = inject(TaskBadgeService);

  readonly propertyId = input.required<number>();
  readonly buildings = input.required<readonly BuildingResponse[]>();
  readonly units = input.required<readonly UnitResponse[]>();
  readonly canEdit = input.required<boolean>();
  /** Show only the components of the given units and buildings (unit page, requirement 058). */
  readonly scoped = input(false);

  protected readonly components = resource({
    params: () => ({ propertyId: this.propertyId() }),
    loader: ({ params }) => this.api.invoke(listComponents, params),
  });
  protected readonly shown = computed<readonly ComponentResponse[]>(() => {
    const all = this.components.hasValue() ? this.components.value() : [];
    if (!this.scoped()) {
      return all;
    }
    const units = new Set(this.units().map((u) => u.id));
    const buildings = new Set(this.buildings().map((b) => b.id));
    return all.filter((c) =>
      c.unitId == null ? c.buildingId != null && buildings.has(c.buildingId) : units.has(c.unitId),
    );
  });
  protected readonly busy = signal(false);
  protected readonly columns = ['component', 'inspections', 'next', 'actions'];
  protected readonly todayDate = today();
  protected readonly formatDate = formatDate;

  private readonly places = computed<MeterPlace[]>(() => [
    ...this.buildings().map((b) => ({ value: `b${b.id}`, label: b.name })),
    ...this.units().map((u) => ({ value: `u${u.id}`, label: u.name })),
  ]);

  protected async edit(component?: ComponentResponse): Promise<void> {
    const result = await firstValueFrom(
      this.dialog
        .open<ComponentDialog, ComponentDialogData, unknown>(ComponentDialog, {
          data: { propertyId: this.propertyId(), places: this.places(), component },
        })
        .afterClosed(),
    );
    if (result) {
      this.components.reload();
      this.tasks.refresh();
    }
  }

  protected async remove(component: ComponentResponse): Promise<void> {
    const confirmed = await confirm(this.dialog, {
      titleKey: 'components.delete.title',
      messageKey: 'components.delete.message',
      messageParams: { name: component.name },
      confirmKey: 'common.delete',
    });
    if (!confirmed) {
      return;
    }
    this.busy.set(true);
    try {
      await this.api.invoke(deleteComponent, {
        propertyId: component.propertyId,
        id: component.id,
        version: component.version,
      });
      this.components.reload();
      this.tasks.refresh();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.components.reload());
    } finally {
      this.busy.set(false);
    }
  }
}
