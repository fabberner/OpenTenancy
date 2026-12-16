import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  resource,
  signal,
} from '@angular/core';
import { MatTooltipModule } from '@angular/material/tooltip';
import { MatMenuModule } from '@angular/material/menu';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatChipsModule } from '@angular/material/chips';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatTabsModule } from '@angular/material/tabs';
import { Router, RouterLink } from '@angular/router';
import { TranslocoDirective } from '@jsverse/transloco';
import { PageHeader } from '../../core/layout/page-header';

import {
  Api,
  LineResponse,
  OwnerStatementResponse,
  ShareResponse,
  WarningResponse,
  calculateOwnerStatement,
  deleteOwnerStatement,
  downloadOwnerStatementLetter,
  downloadOwnerStatementLetters,
  emailOwnerStatement,
  finalizeOwnerStatement,
  getOwnerStatement,
  listOwnerStatementLines,
  listOwnerStatementShares,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { confirm } from '../../core/dialog/confirm-dialog';
import { saveFile } from '../../core/files/save-file';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { formatDate, formatMoney, formatPeriod } from '../../core/format';
import { Money, MoneyDirection } from '../../core/money';
import { EmptyState } from '../../core/layout/empty-state';

/** Lines of an owner's share grouped by kind, in the order of the letter. */
export function groupLines(
  lines: readonly LineResponse[],
): { kind: string; lines: LineResponse[] }[] {
  const order = ['INCOME', 'EXPENSE', 'HOUSE_MONEY', 'FEE', 'FEE_VAT', 'CORRECTION', 'PAYOUT'];
  return order
    .map((kind) => ({ kind, lines: lines.filter((l) => l.kind === kind) }))
    .filter((group) => group.lines.length > 0);
}

/** A link of a line of the check: page and filters. */
export interface WarningLink {
  readonly path: string;
  readonly params: Record<string, string>;
  readonly label: string;
}

/**
 * The link of a line of the check (requirement 213): open payments to the list of all payments filtered by status,
 * property and period, unpaid bills to the bills of the property and the year of the invoice.
 */
export function warningLink(
  warning: WarningResponse,
  statement: OwnerStatementResponse,
): WarningLink | null {
  const property = String(statement.propertyId);
  switch (warning.code) {
    case 'OPEN_PAYMENT':
    case 'OPEN_PAYMENTS_MORE':
      return {
        path: '/accounting',
        params: {
          tab: 'all',
          status: 'OPEN',
          propertyId: property,
          from: statement.periodFrom,
          to: statement.periodTo,
        },
        label: 'ownerStatements.warnings.links.payments',
      };
    case 'UNPAID_BILL':
      return {
        path: '/accounting/bills',
        params: { propertyId: property, year: warning.params['date'].slice(0, 4) },
        label: 'ownerStatements.warnings.links.bills',
      };
    case 'UNPAID_BILLS_MORE':
      return {
        path: '/accounting/bills',
        params: { propertyId: property },
        label: 'ownerStatements.warnings.links.bills',
      };
    default:
      return null;
  }
}

/**
 * One owner statement (requirement 023): calculation and finalizing, warnings of the check, one tab per owner with
 * the balance and the lines; letters and emails for final statements.
 */
@Component({
  selector: 'ot-owner-statement-page',
  imports: [
    MatTooltipModule,
    MatMenuModule,
    EmptyState,
    PageHeader,
    Money,
    MatButtonModule,
    MatCardModule,
    MatChipsModule,
    MatIconModule,
    MatProgressBarModule,
    MatTabsModule,
    RouterLink,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './owner-statement-page.html',
  styleUrl: './owner-statement-page.scss',
})
export class OwnerStatementPage {
  /** Income adds to the owner's share, the other kinds take from it; corrections carry their sign (requirement 122). */
  protected lineDirection(kind: string): MoneyDirection {
    if (kind === 'INCOME') {
      return 'in';
    }
    return kind === 'CORRECTION' ? 'signed' : 'out';
  }

  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly feedback = inject(SaveFeedback);
  private readonly router = inject(Router);
  protected readonly currentUser = inject(CurrentUserService);

  readonly id = input.required<string>();

  protected readonly statement = resource({
    params: () => ({ id: Number(this.id()) }),
    loader: ({ params }) => this.api.invoke(getOwnerStatement, params),
  });
  protected readonly shares = resource({
    params: () => ({ id: Number(this.id()), calculated: this.statement.value()?.calculatedAt }),
    loader: ({ params }) => this.api.invoke(listOwnerStatementShares, { id: params.id }),
  });
  protected readonly selected = signal(0);
  protected readonly lines = resource({
    params: () => {
      const shares = this.shares.hasValue() ? this.shares.value() : [];
      const share = shares[this.selected()];
      return share ? { id: Number(this.id()), shareId: share.id } : undefined;
    },
    loader: ({ params }) => this.api.invoke(listOwnerStatementLines, params),
  });
  protected readonly groups = computed(() =>
    groupLines(this.lines.hasValue() ? this.lines.value() : []),
  );
  protected readonly busy = signal(false);
  protected readonly draft = computed(
    () => this.statement.hasValue() && this.statement.value().status === 'DRAFT',
  );
  protected readonly formatDate = formatDate;
  protected readonly formatMoney = formatMoney;
  protected readonly formatPeriod = formatPeriod;
  protected readonly warningLink = warningLink;

  /** The text of a line of the check; dates and amounts in the language of the page. */
  protected warningKey(warning: WarningResponse): string {
    const direction = warning.code === 'OPEN_PAYMENT' ? '_' + warning.params['direction'] : '';
    return 'ownerStatements.warnings.' + warning.code + direction;
  }

  protected warningParams(warning: WarningResponse, lang: string): Record<string, string> {
    const params: Record<string, string> = { ...warning.params };
    if (params['date']) {
      params['date'] = formatDate(params['date'], lang);
    }
    if (params['amount']) {
      params['amount'] = formatMoney(Number(params['amount']), lang);
    }
    return params;
  }

  protected async calculate(): Promise<void> {
    await this.run(() => this.api.invoke(calculateOwnerStatement, { id: Number(this.id()) }));
  }

  protected async finalize(statement: OwnerStatementResponse): Promise<void> {
    const confirmed = await confirm(this.dialog, {
      titleKey: 'ownerStatements.finalize.title',
      messageKey: 'ownerStatements.finalize.message',
      confirmKey: 'ownerStatements.finalize.action',
    });
    if (confirmed) {
      await this.run(() =>
        this.api.invoke(finalizeOwnerStatement, {
          id: statement.id,
          body: { version: statement.version },
        }),
      );
    }
  }

  protected async remove(statement: OwnerStatementResponse): Promise<void> {
    const confirmed = await confirm(this.dialog, {
      titleKey: 'ownerStatements.delete.title',
      messageKey: 'ownerStatements.delete.message',
      confirmKey: 'common.delete',
    });
    if (confirmed) {
      try {
        await this.api.invoke(deleteOwnerStatement, {
          id: statement.id,
          version: statement.version,
        });
        await this.router.navigate(['/accounting/owner-statements']);
      } catch (error) {
        this.feedback.failed(error, undefined, () => this.statement.reload());
      }
    }
  }

  protected async letter(share: ShareResponse): Promise<void> {
    await this.download(
      () =>
        this.api.invoke(downloadOwnerStatementLetter, { id: Number(this.id()), shareId: share.id }),
      `Eigentuemerabrechnung-${share.ownerContactId}.pdf`,
    );
    this.shares.reload();
  }

  protected async letters(): Promise<void> {
    await this.download(
      () => this.api.invoke(downloadOwnerStatementLetters, { id: Number(this.id()) }),
      'Eigentuemerabrechnungen.pdf',
    );
    this.shares.reload();
  }

  protected async email(share: ShareResponse): Promise<void> {
    this.busy.set(true);
    try {
      await this.api.invoke(emailOwnerStatement, { id: Number(this.id()), shareId: share.id });
      this.feedback.saved();
      this.shares.reload();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.shares.reload());
    } finally {
      this.busy.set(false);
    }
  }

  /** Text of a line's description column. */
  protected describe(line: LineResponse, t: (key: string) => string): string {
    switch (line.kind) {
      case 'INCOME':
        return `${line.leaseReference ?? ''} – ${t('ownerStatements.categories.' + line.category)}`;
      case 'EXPENSE':
        return [line.costTypeName, line.vendorName, line.invoiceNumber].filter(Boolean).join(' – ');
      case 'FEE':
      case 'FEE_VAT':
        return `${t('ownerStatements.unitTypes.' + line.category)} (${line.unitCount ?? 0})`;
      case 'CORRECTION':
        return t('ownerStatements.corrections.' + line.category);
      case 'HOUSE_MONEY':
        return t('ownerStatements.kinds.HOUSE_MONEY');
      default:
        return line.counterpartyName ?? '';
    }
  }

  private async run(action: () => Promise<unknown>): Promise<void> {
    this.busy.set(true);
    try {
      await action();
      this.feedback.saved();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.statement.reload());
    } finally {
      this.busy.set(false);
      this.statement.reload();
    }
  }

  private async download(call: () => Promise<Blob>, fileName: string): Promise<void> {
    this.busy.set(true);
    try {
      saveFile(new Blob([await call()], { type: 'application/pdf' }), fileName);
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.statement.reload());
    } finally {
      this.busy.set(false);
    }
  }
}
