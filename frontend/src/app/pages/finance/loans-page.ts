import { ChangeDetectionStrategy, Component } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';
import { AccountingTabs } from '../accounting/accounting-tabs';

import { LoanList } from './loan-list';

/** Accounting › Loans (requirement 070): the loans of all properties. */
@Component({
  selector: 'ot-loans-page',
  imports: [AccountingTabs, LoanList, MatButtonModule, MatIconModule, TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <ot-accounting-tabs />
      <ot-loan-list />
    </ng-container>
  `,
})
export class LoansPage {}
