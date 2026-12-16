import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  inject,
  resource,
  signal,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatTooltipModule } from '@angular/material/tooltip';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { MatTabsModule } from '@angular/material/tabs';
import { RouterLink } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import {
  AccountCreditorId,
  Api,
  DirectDebitLineResponse,
  DirectDebitRunResponse,
  createDirectDebitFile,
  createDirectDebitRun,
  deleteDirectDebitRun,
  downloadDirectDebitFile,
  getCreditorId,
  getDirectDebitRun,
  listDirectDebitRuns,
  listManagedBankAccounts,
  markDirectDebitLineNotified,
  markDirectDebitRunSubmitted,
  sendDirectDebitPreNotifications,
  setBankAccountCreditorId,
  setCreditorId,
  updateDirectDebitLine,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { confirm } from '../../core/dialog/confirm-dialog';
import { saveFile } from '../../core/files/save-file';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';
import { MonthField, MonthPicker } from '../../core/forms/month-picker';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { formatDate, formatDateTime, formatMoney } from '../../core/format';
import { HelpLink } from '../../help/help-link';
import { AccountingTabs } from '../accounting/accounting-tabs';
import { returnReason } from './sepa-mandates-section';
import { Notify } from '../../core/notify';
import { Notice } from '../../core/layout/notice';
import { EmptyState } from '../../core/layout/empty-state';
import { PageHeader } from '../../core/layout/page-header';
import { PhoneCards } from '../../core/layout/phone-cards';

const RUNS = 50;

/**
 * SEPA direct debits (requirement 181): runs per month and bank account with their lines, pre-notifications, the
 * pain.008 file, and the creditor identifiers. Administrators, managers and accountants.
 */
@Component({
  selector: 'ot-direct-debit-page',
  imports: [
    MatTooltipModule,
    PhoneCards,
    PageHeader,
    EmptyState,
    Notice,
    AccountingTabs,
    DATE_PICKER,
    MonthField,
    MonthPicker,
    HelpLink,
    FormsModule,
    RouterLink,
    MatButtonModule,
    MatCardModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatProgressBarModule,
    MatSelectModule,
    MatTabsModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './direct-debit-page.html',
  styleUrl: './direct-debit-page.scss',
})
export class DirectDebitPage {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly feedback = inject(SaveFeedback);
  private readonly notify = inject(Notify);
  private readonly transloco = inject(TranslocoService);
  protected readonly currentUser = inject(CurrentUserService);

  protected readonly runs = resource({
    loader: () => this.api.invoke(listDirectDebitRuns, { size: RUNS }),
  });
  protected readonly accounts = resource({
    loader: () => this.api.invoke(listManagedBankAccounts),
  });
  protected readonly creditor = resource({ loader: () => this.api.invoke(getCreditorId) });
  protected readonly selectedId = signal<number | null>(null);
  protected readonly run = resource({
    params: () => (this.selectedId() ? { id: this.selectedId()! } : undefined),
    loader: ({ params }) => this.api.invoke(getDirectDebitRun, params),
  });
  protected readonly busy = signal(false);

  // New run
  protected readonly creating = signal(false);
  protected readonly accountId = signal<number | null>(null);
  protected readonly month = signal('');
  protected readonly collectionDate = signal('');
  protected readonly withStatements = signal(false);

  // Creditor identifiers
  protected readonly organizationId = signal('');
  protected readonly accountIds = signal<Record<number, string>>({});

  /** Nothing can be collected without a creditor identifier of the organization or of an account. */
  protected readonly creditorMissing = computed(() => {
    if (!this.creditor.hasValue()) {
      return false;
    }
    const c = this.creditor.value();
    return !c.creditorId && !c.accounts.some((a) => a.creditorId);
  });

  protected readonly formatDate = formatDate;
  protected readonly formatDateTime = formatDateTime;
  protected readonly formatMoney = formatMoney;
  protected readonly returnReason = returnReason;

  constructor() {
    effect(() => {
      if (this.creditor.hasValue()) {
        const c = this.creditor.value();
        this.organizationId.set(c.creditorId ?? '');
        this.accountIds.set(
          Object.fromEntries(c.accounts.map((a) => [a.bankAccountId, a.creditorId ?? ''])),
        );
      }
    });
    effect(() => {
      const accounts = this.accounts.hasValue() ? this.accounts.value() : [];
      if (accounts.length === 1 && this.accountId() === null) {
        this.accountId.set(accounts[0].id);
      }
    });
  }

  protected monthOf(run: DirectDebitRunResponse, lang: string): string {
    return new Date(run.month + 'T00:00:00').toLocaleDateString(lang, {
      month: 'long',
      year: 'numeric',
    });
  }

  protected select(run: DirectDebitRunResponse): void {
    this.selectedId.set(run.id);
  }

  protected async create(): Promise<void> {
    if (!this.accountId() || !this.month() || !this.collectionDate()) {
      return;
    }
    await this.act(async () => {
      const run = await this.api.invoke(createDirectDebitRun, {
        body: {
          bankAccountId: this.accountId()!,
          month: this.month().slice(0, 7),
          collectionDate: this.collectionDate(),
          withStatements: this.withStatements(),
        },
      });
      this.creating.set(false);
      this.runs.reload();
      this.selectedId.set(run.id);
    });
  }

  protected async setIncluded(line: DirectDebitLineResponse, included: boolean): Promise<void> {
    const run = this.run.value()!;
    await this.act(() =>
      this.api.invoke(updateDirectDebitLine, {
        id: run.id,
        lineId: line.id,
        body: { included, version: line.version },
      }),
    );
  }

  protected async preNotify(): Promise<void> {
    const run = this.run.value()!;
    await this.act(async () => {
      const { withoutEmail } = await this.api.invoke(sendDirectDebitPreNotifications, {
        id: run.id,
      });
      const names = (run.lines ?? [])
        .filter((l) => withoutEmail.includes(l.id))
        .map((l) => l.debtorName)
        .join(', ');
      if (names) {
        this.notify.error(
          this.transloco.translate('directDebit.runs.preNotifiedWithout', { names }),
        );
      } else {
        this.notify.confirm(this.transloco.translate('directDebit.runs.preNotified', { names }));
      }
    });
  }

  protected async markNotified(line: DirectDebitLineResponse): Promise<void> {
    const run = this.run.value()!;
    await this.act(() =>
      this.api.invoke(markDirectDebitLineNotified, { id: run.id, lineId: line.id }),
    );
  }

  protected async createFile(): Promise<void> {
    const run = this.run.value()!;
    await this.act(async () => {
      const xml = await this.api.invoke(createDirectDebitFile, { id: run.id });
      saveFile(xml, this.fileName(run));
      this.runs.reload();
    });
  }

  protected async download(): Promise<void> {
    const run = this.run.value()!;
    await this.act(async () =>
      saveFile(await this.api.invoke(downloadDirectDebitFile, { id: run.id }), this.fileName(run)),
    );
  }

  protected async submitted(): Promise<void> {
    const run = this.run.value()!;
    await this.act(async () => {
      await this.api.invoke(markDirectDebitRunSubmitted, {
        id: run.id,
        body: { version: run.version },
      });
      this.runs.reload();
    });
  }

  protected async remove(lang: string): Promise<void> {
    const run = this.run.value()!;
    const confirmed = await confirm(this.dialog, {
      titleKey: 'directDebit.runs.deleteTitle',
      messageKey: 'directDebit.runs.deleteMessage',
      messageParams: { month: this.monthOf(run, lang) },
      confirmKey: 'common.delete',
    });
    if (confirmed) {
      await this.act(async () => {
        await this.api.invoke(deleteDirectDebitRun, { id: run.id });
        this.selectedId.set(null);
        this.runs.reload();
      });
    }
  }

  protected async saveOrganizationId(): Promise<void> {
    await this.act(async () => {
      await this.api.invoke(setCreditorId, {
        body: { creditorId: this.organizationId().trim() || undefined },
      });
      this.feedback.saved();
      this.creditor.reload();
    });
  }

  protected setAccountId(account: AccountCreditorId, value: string): void {
    this.accountIds.update((ids) => ({ ...ids, [account.bankAccountId]: value }));
  }

  protected async saveAccountId(account: AccountCreditorId): Promise<void> {
    await this.act(async () => {
      await this.api.invoke(setBankAccountCreditorId, {
        id: account.bankAccountId,
        body: { creditorId: this.accountIds()[account.bankAccountId]?.trim() || undefined },
      });
      this.feedback.saved();
      this.creditor.reload();
    });
  }

  private fileName(run: DirectDebitRunResponse): string {
    return `SEPA-Lastschrift_${run.month.slice(0, 7)}_${run.bankAccountName.replaceAll(/\W+/g, '-')}.xml`;
  }

  private async act(action: () => Promise<unknown>): Promise<void> {
    this.busy.set(true);
    try {
      await action();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.run.reload());
    } finally {
      this.busy.set(false);
      this.run.reload();
    }
  }
}
