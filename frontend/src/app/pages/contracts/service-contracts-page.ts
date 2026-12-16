import { ChangeDetectionStrategy, Component } from '@angular/core';
import { TranslocoDirective } from '@jsverse/transloco';

import { HelpLink } from '../../help/help-link';
import { ServiceContractList } from './service-contract-list';
import { AreaTabs } from '../../core/layout/area-tabs';
import { PageHeader } from '../../core/layout/page-header';

/** Operations › Contracts (requirement 174): the service contracts of all properties. */
@Component({
  selector: 'ot-service-contracts-page',
  imports: [PageHeader, AreaTabs, HelpLink, ServiceContractList, TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <!-- Decision 541: the pages of the menu entry as tabs. -->
      <ot-area-tabs area="maintenance" />
      <ot-page-header
        ><div class="ot-title">
          <h1>{{ t('serviceContracts.title') }}</h1>
          <ot-help-link chapter="service-contracts" anchor="list" /></div
      ></ot-page-header>
      <ot-service-contract-list />
    </ng-container>
  `,
})
export class ServiceContractsPage {}
