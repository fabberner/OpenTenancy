import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  inject,
  resource,
  signal,
  untracked,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { MatTabsModule } from '@angular/material/tabs';
import { TranslocoDirective } from '@jsverse/transloco';
import { AccountingTabs } from '../accounting/accounting-tabs';
import { firstValueFrom } from 'rxjs';

import {
  Api,
  ClientResponse,
  PreviewResponse,
  SlotDto,
  createDatevExport,
  deleteDatevClient,
  listDatevAccounts,
  listDatevClients,
  listDatevExports,
  listProperties,
  previewDatevExport,
  saveDatevAccounts,
} from '../../api';
import { confirm } from '../../core/dialog/confirm-dialog';
import { saveFile } from '../../core/files/save-file';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { formatDate, formatDateTime, formatMoney } from '../../core/format';
import { periodOf } from '../owner-statements/owner-statement-dialog';
import { DatevClientDialog, DatevClientDialogData } from './datev-client-dialog';
import { HelpLink } from '../../help/help-link';
import { MonthField, MonthPicker } from '../../core/forms/month-picker';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';
import { Notice } from '../../core/layout/notice';
import { EmptyState } from '../../core/layout/empty-state';
import { PageHeader } from '../../core/layout/page-header';

const PROPERTY_CHOICES = 100;

/** Label of a mapping slot: translated kind and key, or the name of the cost type or bank account. */
export function slotLabel(slot: SlotDto, t: (key: string) => string): string {
  const kind = t('datev.kinds.' + slot.kind);
  if (slot.label) {
    return `${kind}: ${slot.label}`;
  }
  return slot.key ? `${kind}: ${t('datev.keys.' + slot.key)}` : kind;
}

/**
 * DATEV export (requirement 024): export of a period with preview and warnings, DATEV clients and their account
 * mapping. Administrators and accountants only.
 */
@Component({
  selector: 'ot-datev-page',
  imports: [
    PageHeader,
    EmptyState,
    Notice,
    AccountingTabs,
    DATE_PICKER,
    MonthField,
    MonthPicker,
    HelpLink,
    FormsModule,
    MatButtonModule,
    MatCardModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatProgressBarModule,
    MatSelectModule,
    MatTabsModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './datev-page.html',
  styleUrl: './datev-page.scss',
})
export class DatevPage {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly feedback = inject(SaveFeedback);

  protected readonly clients = resource({ loader: () => this.api.invoke(listDatevClients) });
  protected readonly properties = resource({
    loader: async () =>
      (await this.api.invoke(listProperties, { size: PROPERTY_CHOICES, sort: 'name' })).items.map(
        ({ id, name }) => ({ id, name }),
      ),
  });
  protected readonly clientId = signal<number | null>(null);
  protected readonly client = computed(() =>
    (this.clients.hasValue() ? this.clients.value() : []).find((c) => c.id === this.clientId()),
  );
  protected readonly fromMonth = signal('');
  protected readonly toMonth = signal('');
  protected readonly preview = signal<PreviewResponse | null>(null);
  protected readonly busy = signal(false);
  protected readonly exports = resource({
    params: () => (this.clientId() ? { id: this.clientId()! } : undefined),
    loader: ({ params }) => this.api.invoke(listDatevExports, params),
  });
  protected readonly accounts = resource({
    params: () => (this.clientId() ? { id: this.clientId()! } : undefined),
    loader: ({ params }) => this.api.invoke(listDatevAccounts, params),
  });
  /** Edited account numbers by slot; saved together. */
  protected readonly numbers = signal<Record<string, number | null>>({});
  protected readonly formatDate = formatDate;
  protected readonly formatDateTime = formatDateTime;
  protected readonly formatMoney = formatMoney;
  protected readonly slotLabel = slotLabel;

  constructor() {
    // The first client is preselected.
    effect(() => {
      const clients = this.clients.hasValue() ? this.clients.value() : [];
      if (clients.length && untracked(this.clientId) === null) {
        this.clientId.set(clients[0].id);
      }
    });
    effect(() => {
      const slots = this.accounts.hasValue() ? this.accounts.value() : [];
      const numbers: Record<string, number | null> = {};
      for (const slot of slots) {
        numbers[this.slotKey(slot)] = slot.accountNumber ?? null;
      }
      this.numbers.set(numbers);
    });
  }

  protected slotKey(slot: SlotDto): string {
    return `${slot.kind}:${slot.key}`;
  }

  protected setNumber(slot: SlotDto, value: string): void {
    this.numbers.update((n) => ({
      ...n,
      [this.slotKey(slot)]: value === '' ? null : Number(value),
    }));
  }

  protected selectClient(id: number): void {
    this.clientId.set(id);
    this.preview.set(null);
  }

  private period(): { from: string; to: string } | null {
    if (!this.fromMonth() || !this.toMonth()) {
      return null;
    }
    return {
      from: periodOf(this.fromMonth(), 'MONTH').from,
      to: periodOf(this.toMonth(), 'MONTH').to,
    };
  }

  protected async loadPreview(): Promise<void> {
    const period = this.period();
    if (!period || !this.clientId()) {
      return;
    }
    await this.run(async () =>
      this.preview.set(
        await this.api.invoke(previewDatevExport, { id: this.clientId()!, ...period }),
      ),
    );
  }

  protected async export(): Promise<void> {
    const period = this.period();
    const client = this.client();
    if (!period || !client) {
      return;
    }
    await this.run(async () => {
      const zip = await this.api.invoke(createDatevExport, { id: client.id, body: period });
      saveFile(
        new Blob([zip], { type: 'application/zip' }),
        `DATEV_${client.consultantNumber}_${client.clientNumber}_${period.from}_${period.to}.zip`,
      );
      this.exports.reload();
      this.preview.set(await this.api.invoke(previewDatevExport, { id: client.id, ...period }));
    });
  }

  protected async editClient(client?: ClientResponse): Promise<void> {
    const saved = await firstValueFrom(
      this.dialog
        .open<DatevClientDialog, DatevClientDialogData, boolean>(DatevClientDialog, {
          data: { client, properties: this.properties.hasValue() ? this.properties.value() : [] },
        })
        .afterClosed(),
    );
    if (saved) {
      this.clients.reload();
    }
  }

  protected async deleteClient(client: ClientResponse): Promise<void> {
    const confirmed = await confirm(this.dialog, {
      titleKey: 'datev.client.deleteTitle',
      messageKey: 'datev.client.deleteMessage',
      messageParams: { name: client.name },
      confirmKey: 'common.delete',
    });
    if (confirmed) {
      await this.run(() =>
        this.api.invoke(deleteDatevClient, { id: client.id, version: client.version }),
      );
      this.clientId.set(null);
      this.clients.reload();
    }
  }

  protected async saveAccounts(): Promise<void> {
    const slots = (this.accounts.hasValue() ? this.accounts.value() : []).map((slot) => ({
      ...slot,
      accountNumber: this.numbers()[this.slotKey(slot)] ?? undefined,
    }));
    await this.run(async () => {
      await this.api.invoke(saveDatevAccounts, { id: this.clientId()!, body: slots });
      this.feedback.saved();
      this.accounts.reload();
    });
  }

  protected propertyNames(client: ClientResponse): string {
    const names = new Map(
      (this.properties.hasValue() ? this.properties.value() : []).map((p) => [p.id, p.name]),
    );
    return client.propertyIds.map((id) => names.get(id) ?? `#${id}`).join(', ');
  }

  protected countEntries(preview: PreviewResponse): [string, number][] {
    return Object.entries(preview.counts);
  }

  private async run(action: () => Promise<unknown>): Promise<void> {
    this.busy.set(true);
    try {
      await action();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.clients.reload());
    } finally {
      this.busy.set(false);
    }
  }
}
