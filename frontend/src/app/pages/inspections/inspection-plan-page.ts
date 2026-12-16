import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';

import { CurrentUserService } from '../../core/auth/current-user.service';

import { HelpLink } from '../../help/help-link';
import { InspectionList } from './inspection-list';
import { AreaTabs } from '../../core/layout/area-tabs';
import { PageHeader } from '../../core/layout/page-header';

/** Operations › Inspection plan (requirement 175): the inspections of all properties by due date. */
@Component({
  selector: 'ot-inspection-plan-page',
  imports: [
    PageHeader,
    AreaTabs,
    HelpLink,
    InspectionList,
    MatButtonModule,
    MatIconModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <!-- Decision 541: the pages of the menu entry as tabs. -->
      <ot-area-tabs area="maintenance" />
      <ot-page-header>
        <div class="ot-title">
          <h1>{{ t('inspections.title') }}</h1>
          <ot-help-link chapter="inspection-plan" anchor="plan" />
        </div>
        <ng-container ngProjectAs="[pageHeaderActions]">
          @if (currentUser.canEditMasterData()) {
            <button
              matButton="filled"
              type="button"
              (click)="list.create()"
              data-testid="inspection-create"
            >
              <mat-icon>add</mat-icon>{{ t('inspections.create') }}
            </button>
          }
        </ng-container>
      </ot-page-header>
      <ot-inspection-list #list />
    </ng-container>
  `,
})
export class InspectionPlanPage {
  protected readonly currentUser = inject(CurrentUserService);
}
