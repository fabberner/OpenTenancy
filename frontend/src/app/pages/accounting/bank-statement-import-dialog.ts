import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective } from '@jsverse/transloco';

import { Api, ImportResponse, ManagedBankAccountResponse, importBankStatement } from '../../api';
import { formatIban } from '../../core/forms/iban';
import { problemOf } from '../../core/forms/problem';
import { Notice } from '../../core/layout/notice';

export interface BankStatementImportData {
  readonly accounts: readonly ManagedBankAccountResponse[];
  /** The property chosen on the payments page; only its accounts and those for all properties are offered. */
  readonly propertyId?: number;
  /** The names of the properties, to group the accounts by property when no property is chosen. */
  readonly properties?: readonly { readonly id: number; readonly name: string }[];
}

/** One group of accounts in the account field: a property, or the accounts for all properties (no `name`). */
export interface AccountGroup {
  readonly key: string;
  readonly name: string | null;
  readonly accounts: readonly ManagedBankAccountResponse[];
}

/**
 * Imports a bank statement (requirement 008) into one of the recorded accounts; with a property chosen, only the
 * accounts used for it (or for all properties) are offered, otherwise all accounts grouped by property
 * (requirement 115). Closes with true after an import.
 */
@Component({
  selector: 'ot-bank-statement-import-dialog',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    Notice,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatProgressBarModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  styles: `
    .file {
      display: flex;
      align-items: center;
      gap: var(--ot-space-2);
      flex-wrap: wrap;
    }
    mat-form-field {
      width: 100%;
    }
    .result {
      font-weight: 500;
    }
  `,
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ t('payments.import.title') }}</h2>
      <mat-dialog-content>
        <mat-form-field>
          <mat-label>{{ t('payments.import.account') }}</mat-label>
          <mat-select
            [value]="account()"
            (valueChange)="account.set($event)"
            data-testid="import-account"
          >
            @if (groups(); as groups) {
              @for (g of groups; track g.key) {
                <mat-optgroup
                  [label]="g.name ?? t('payments.import.groupAll')"
                  [attr.data-testid]="'import-group-' + g.key"
                >
                  @for (a of g.accounts; track a.id) {
                    <mat-option
                      [value]="a.id"
                      [attr.data-testid]="'import-account-' + g.key + '-' + a.id"
                    >
                      {{ a.name }} · {{ formatIban(a.iban) }}
                    </mat-option>
                  }
                </mat-optgroup>
              }
            } @else {
              @for (a of accounts(); track a.id) {
                <mat-option [value]="a.id" [attr.data-testid]="'import-account-' + a.id">
                  {{ a.name }} · {{ formatIban(a.iban) }}
                  @if (a.propertyIds.length === 0) {
                    <span class="hint">({{ t('payments.import.allProperties') }})</span>
                  }
                </mat-option>
              }
            }
          </mat-select>
          @if (accounts().length === 0) {
            <mat-hint data-testid="import-no-account">{{
              t('payments.import.noAccount')
            }}</mat-hint>
          }
        </mat-form-field>
        <div class="file">
          <input
            #statementFile
            hidden
            type="file"
            accept=".xml,.zip,.csv"
            data-testid="import-file"
            (change)="chooseFile(statementFile)"
          />
          <button matButton="outlined" type="button" (click)="statementFile.click()">
            <mat-icon>attach_file</mat-icon>
            {{ file()?.name ?? t('payments.import.choose') }}
          </button>
        </div>
        <p class="hint">{{ t('payments.import.hint') }}</p>
        @if (importing()) {
          <mat-progress-bar mode="indeterminate" />
        }
        @if (result(); as r) {
          <p class="result" role="status" data-testid="import-result">
            {{
              t('payments.import.result', {
                read: r.read,
                allocated: r.allocated,
                open: r.open,
                skipped: r.skipped,
              })
            }}
          </p>
        }
        @if (error(); as code) {
          <ot-notice tone="error" role="alert" data-testid="import-error">
            {{ t('payments.import.errors.' + code) }}
          </ot-notice>
        }
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button matButton type="button" data-testid="import-close" (click)="close()">
          {{ result() ? t('common.close') : t('common.cancel') }}
        </button>
        <button
          matButton="filled"
          type="button"
          data-testid="import-run"
          [disabled]="!account() || !file() || importing()"
          (click)="run(statementFile)"
        >
          <mat-icon>upload</mat-icon>
          {{ t('payments.import.run') }}
        </button>
      </mat-dialog-actions>
    </ng-container>
  `,
})
export class BankStatementImportDialog {
  private readonly api = inject(Api);
  private readonly dialogRef =
    inject<MatDialogRef<BankStatementImportDialog, boolean>>(MatDialogRef);
  private readonly data = inject<BankStatementImportData>(MAT_DIALOG_DATA);

  protected readonly accounts = computed(() =>
    accountsFor(this.data.accounts, this.data.propertyId),
  );
  /** With "All properties" the accounts grouped by property (requirement 115); null with a property chosen. */
  protected readonly groups = computed(() =>
    this.data.propertyId === undefined
      ? accountGroups(this.data.accounts, this.data.properties ?? [])
      : null,
  );
  protected readonly account = signal<number | null>(
    this.accounts().length === 1 ? this.accounts()[0].id : null,
  );
  protected readonly file = signal<File | null>(null);
  protected readonly importing = signal(false);
  protected readonly result = signal<ImportResponse | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly formatIban = formatIban;

  protected chooseFile(input: HTMLInputElement): void {
    this.file.set(input.files?.[0] ?? null);
    this.result.set(null);
    this.error.set(null);
  }

  protected async run(input: HTMLInputElement): Promise<void> {
    const account = this.account();
    const file = this.file();
    if (!account || !file) {
      return;
    }
    this.importing.set(true);
    this.error.set(null);
    try {
      this.result.set(await this.api.invoke(importBankStatement, { id: account, body: { file } }));
      input.value = '';
      this.file.set(null);
    } catch (error) {
      const problem = problemOf(error);
      this.error.set(
        problem?.code === 'STATEMENT_ALREADY_IMPORTED'
          ? problem.code
          : (problem?.errors?.find((e) => e.field === 'file')?.code ?? 'failed'),
      );
    } finally {
      this.importing.set(false);
    }
  }

  protected close(): void {
    this.dialogRef.close(this.result() !== null);
  }
}

/** The accounts for the property: those used for it and those for all properties; without property all of them. */
export function accountsFor(
  accounts: readonly ManagedBankAccountResponse[],
  propertyId: number | undefined,
): readonly ManagedBankAccountResponse[] {
  return propertyId === undefined
    ? accounts
    : accounts.filter((a) => a.propertyIds.length === 0 || a.propertyIds.includes(propertyId));
}

/**
 * The accounts grouped by property, sorted by property name; an account linked to several properties appears in each
 * of their groups, accounts without links in a last group "for all properties". Empty groups are left out. Returns
 * null (the plain list) while a linked property is not among the names, so that no account is hidden.
 */
export function accountGroups(
  accounts: readonly ManagedBankAccountResponse[],
  properties: readonly { readonly id: number; readonly name: string }[],
): readonly AccountGroup[] | null {
  const known = new Set(properties.map((p) => p.id));
  if (accounts.some((a) => a.propertyIds.some((id) => !known.has(id)))) {
    return null;
  }
  const groups: AccountGroup[] = [...properties]
    .sort((a, b) => a.name.localeCompare(b.name))
    .map((p) => ({
      key: String(p.id),
      name: p.name,
      accounts: accounts.filter((a) => a.propertyIds.includes(p.id)),
    }))
    .filter((g) => g.accounts.length > 0);
  const forAll = accounts.filter((a) => a.propertyIds.length === 0);
  return forAll.length > 0 ? [...groups, { key: 'all', name: null, accounts: forAll }] : groups;
}
