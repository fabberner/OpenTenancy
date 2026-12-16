import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  resource,
  signal,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatChipsModule } from '@angular/material/chips';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatTableModule } from '@angular/material/table';
import { MatTabsModule } from '@angular/material/tabs';
import { MatTooltipModule } from '@angular/material/tooltip';

import { TranslocoDirective } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';

import { Api, CostTypeResponse, listCostTypes } from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { CostTypeDialog } from './cost-type-dialog';
import { EXPENSE_GROUPS, ExpenseGroup } from './expense-groups';
import { HelpLink } from '../../help/help-link';
import { StatementCheckSettings } from './statement-check-settings';
import { StatementPositionsSettings } from './statement-positions-settings';
import { PageHeader } from '../../core/layout/page-header';

/** Cost type catalogue of the organization (requirement 011) with expense groups (requirement 067). */
@Component({
  selector: 'ot-cost-types-page',
  imports: [
    PageHeader,
    MatTooltipModule,
    HelpLink,
    MatButtonModule,
    MatIconModule,
    MatTableModule,
    MatChipsModule,
    MatTabsModule,
    StatementCheckSettings,
    StatementPositionsSettings,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrls: ['../properties/property-detail-page.scss'],
  template: `
    <ng-container *transloco="let t">
      <ot-page-header>
        <div class="ot-title">
          <h1>{{ t('costTypes.title') }}</h1>
          <ot-help-link chapter="cost-types" anchor="catalogue" />
        </div>
        <ng-container ngProjectAs="[pageHeaderActions]">
          @if (currentUser.canEditMasterData()) {
            <button matButton="filled" type="button" data-testid="cost-type-add" (click)="edit()">
              <mat-icon>add</mat-icon>
              {{ t('costTypes.add') }}
            </button>
          }
        </ng-container>
      </ot-page-header>
      <mat-tab-group mat-stretch-tabs="false" class="ot-segment-tabs">
        <mat-tab>
          <ng-template mat-tab-label
            ><mat-icon class="ot-tab-icon">list</mat-icon
            >{{ t('costTypes.tabs.catalogue') }}</ng-template
          >
          <p class="hint">{{ t('costTypes.hint') }}</p>
          <mat-chip-listbox
            [attr.aria-label]="t('costTypes.fields.expenseGroup')"
            data-testid="cost-type-group-filter"
          >
            <mat-chip-option
              [selected]="groupFilter() === null"
              (selectionChange)="$event.selected && groupFilter.set(null)"
              >{{ t('costTypes.allGroups') }}</mat-chip-option
            >
            @for (g of groups; track g) {
              <mat-chip-option
                [selected]="groupFilter() === g"
                (selectionChange)="groupFilter.set($event.selected ? g : null)"
                [attr.data-testid]="'cost-type-filter-' + g"
                >{{ t('costTypes.groups.' + g) }}</mat-chip-option
              >
            }
          </mat-chip-listbox>
          <table mat-table class="table" [dataSource]="visible()" data-testid="cost-types">
            <ng-container matColumnDef="name">
              <th mat-header-cell *matHeaderCellDef>{{ t('costTypes.fields.name') }}</th>
              <td mat-cell *matCellDef="let c" [class.inactive]="!c.active">
                {{ c.name }}
                @if (!c.active) {
                  <span class="hint">({{ t('costTypes.inactive') }})</span>
                }
              </td>
            </ng-container>
            <ng-container matColumnDef="group">
              <th mat-header-cell *matHeaderCellDef>{{ t('costTypes.fields.expenseGroup') }}</th>
              <td mat-cell *matCellDef="let c">{{ t('costTypes.groups.' + c.expenseGroup) }}</td>
            </ng-container>
            <ng-container matColumnDef="key">
              <th mat-header-cell *matHeaderCellDef>{{ t('costTypes.fields.defaultKey') }}</th>
              <td mat-cell *matCellDef="let c">
                {{ t('allocation.keys.' + c.defaultAllocationKey) }}
              </td>
            </ng-container>
            <ng-container matColumnDef="apportionable">
              <th mat-header-cell *matHeaderCellDef>{{ t('costTypes.fields.apportionable') }}</th>
              <td mat-cell *matCellDef="let c">
                {{ t(c.apportionableByDefault ? 'common.yes' : 'common.no') }}
              </td>
            </ng-container>
            <ng-container matColumnDef="actions">
              <th mat-header-cell *matHeaderCellDef></th>
              <td mat-cell *matCellDef="let c" class="row-actions">
                @if (currentUser.canEditMasterData()) {
                  <button
                    matIconButton
                    type="button"
                    [attr.data-testid]="'cost-type-edit-' + c.id"
                    [attr.aria-label]="t('common.edit')"
                    [matTooltip]="t('common.edit')"
                    (click)="edit(c)"
                  >
                    <mat-icon>edit</mat-icon>
                  </button>
                }
              </td>
            </ng-container>
            <tr mat-header-row *matHeaderRowDef="columns"></tr>
            <tr
              mat-row
              *matRowDef="let c; columns: columns"
              [attr.data-testid]="'cost-type-' + c.code"
            ></tr>
          </table>
        </mat-tab>
        <mat-tab labelClass="cost-types-tab-positions">
          <ng-template mat-tab-label
            ><mat-icon class="ot-tab-icon">format_list_numbered</mat-icon
            >{{ t('costTypes.tabs.positions') }}</ng-template
          >
          <ng-template matTabContent>
            <div class="tab-content">
              <ot-statement-positions-settings
                [costTypes]="costTypes.hasValue() ? costTypes.value() : []"
              />
            </div>
          </ng-template>
        </mat-tab>
        <mat-tab labelClass="cost-types-tab-checks">
          <ng-template mat-tab-label
            ><mat-icon class="ot-tab-icon">rule</mat-icon
            >{{ t('costTypes.tabs.checks') }}</ng-template
          >
          <ng-template matTabContent>
            <div class="tab-content">
              <ot-statement-check-settings />
            </div>
          </ng-template>
        </mat-tab>
      </mat-tab-group>
    </ng-container>
  `,
  styles: `
    .spacer {
      flex: 1;
    }
    .inactive {
      color: var(--mat-sys-on-surface-variant);
    }
    .tab-content {
      padding-top: var(--ot-space-4);
    }
  `,
})
export class CostTypesPage {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  protected readonly currentUser = inject(CurrentUserService);

  protected readonly costTypes = resource({ loader: () => this.api.invoke(listCostTypes) });
  protected readonly columns = ['name', 'group', 'key', 'apportionable', 'actions'];
  protected readonly groups = EXPENSE_GROUPS;
  /** Requirement 067: filter by expense group; null shows all. */
  protected readonly groupFilter = signal<ExpenseGroup | null>(null);
  protected readonly visible = computed(() => {
    const all = this.costTypes.hasValue() ? this.costTypes.value() : [];
    const group = this.groupFilter();
    return group ? all.filter((c) => c.expenseGroup === group) : all;
  });

  protected async edit(costType?: CostTypeResponse): Promise<void> {
    const result = await firstValueFrom(
      this.dialog
        .open<CostTypeDialog, CostTypeResponse | undefined, unknown>(CostTypeDialog, {
          data: costType,
        })
        .afterClosed(),
    );
    if (result) {
      this.costTypes.reload();
    }
  }
}
