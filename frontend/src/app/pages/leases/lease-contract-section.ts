import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  output,
  resource,
  signal,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatTooltipModule } from '@angular/material/tooltip';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { TranslocoDirective } from '@jsverse/transloco';
import { EmptyState } from '../../core/layout/empty-state';
import { firstValueFrom } from 'rxjs';

import {
  Api,
  LeaseContractResponse,
  downloadDocument,
  getLeaseContractDraft,
  signLeaseContract,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { saveFile } from '../../core/files/save-file';
import { formatDate, formatDateTime } from '../../core/format';
import { HelpLink } from '../../help/help-link';
import { LetterActions } from '../letters/letter-actions.service';
import { LeaseContractWizard, LeaseContractWizardData } from './lease-contract-wizard';
import { dialogSize } from '../../core/dialog/dialog-size';
import { SectionHeader } from '../../core/layout/section-header';

/** Records the signing of a contract (decision 216): the day; sets the lease's contract date if empty. */
@Component({
  selector: 'ot-lease-contract-sign-dialog',
  imports: [
    MatTooltipModule,
    DATE_PICKER,
    FormsModule,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: './lease-dialogs.scss',
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ t('contracts.sign.title') }}</h2>
      <mat-dialog-content class="content">
        <mat-form-field>
          <mat-label>{{ t('contracts.sign.date') }}</mat-label>
          <input
            matInput
            [matDatepicker]="pickerSigned"
            [ngModel]="signedOn()"
            (ngModelChange)="signedOn.set($event || null)"
            required
            data-testid="contract-signed-on"
          />
          <mat-datepicker-toggle matIconSuffix [for]="pickerSigned" />
          <mat-datepicker #pickerSigned />
          <mat-hint>{{ t('contracts.sign.hint') }}</mat-hint>
        </mat-form-field>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
        <button
          matButton="filled"
          type="button"
          data-testid="contract-sign-save"
          [disabled]="!signedOn()"
          disabledInteractive
          [matTooltip]="!signedOn() ? t('contracts.sign.dateFirst') : ''"
          (click)="dialogRef.close(signedOn() ?? undefined)"
        >
          {{ t('contracts.sign.save') }}
        </button>
      </mat-dialog-actions>
    </ng-container>
  `,
})
export class LeaseContractSignDialog {
  protected readonly dialogRef =
    inject<MatDialogRef<LeaseContractSignDialog, string>>(MatDialogRef);
  protected readonly signedOn = signal<string | null>(new Date().toISOString().slice(0, 10));
}

/**
 * The lease contracts of a lease (requirement 065): generated versions with download and signing, "Create lease
 * contract", and after signing "Write addendum" (decisions 216, 217).
 */
@Component({
  selector: 'ot-lease-contract-section',
  imports: [
    SectionHeader,
    EmptyState,
    HelpLink,
    MatButtonModule,
    MatIconModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: '../properties/property-detail-page.scss',
  template: `
    <section class="card" data-testid="contract-section" *transloco="let t; currentLang as lang">
      <ot-section-header>
        <div class="ot-title">
          <h2>{{ t('contracts.title') }}</h2>
          <ot-help-link chapter="leases" anchor="contract" />
        </div>
        @if (canWrite()) {
          @if (signed()) {
            <button
              matButton="tonal"
              type="button"
              data-testid="contract-addendum"
              (click)="addendum()"
            >
              <mat-icon>edit_note</mat-icon>{{ t('contracts.addendum') }}
            </button>
          } @else {
            <button
              matButton="tonal"
              type="button"
              data-testid="contract-create-open"
              [disabled]="opening()"
              (click)="open()"
            >
              <mat-icon>contract_edit</mat-icon>{{ t('contracts.create') }}
            </button>
          }
        }
      </ot-section-header>
      @if (contracts().length === 0) {
        <ot-empty-state icon="description" [text]="t('contracts.empty')" />
      } @else {
        <ul class="contracts" data-testid="contract-list">
          @for (c of contracts(); track c.id; let first = $first) {
            <li [attr.data-testid]="'contract-' + c.id">
              <span>{{
                t('contracts.generated', { date: formatDateTime(c.createdAt, lang) })
              }}</span>
              @if (c.signedOn) {
                <span class="signed">{{
                  t('contracts.signedOn', { date: formatDate(c.signedOn, lang) })
                }}</span>
              } @else if (!first) {
                <span class="hint">{{ t('contracts.superseded') }}</span>
              }
              @if (c.documentId) {
                <button matButton type="button" (click)="download(c)">
                  <mat-icon>download</mat-icon>{{ t('contracts.download') }}
                </button>
              }
              @if (first && !c.signedOn && canWrite()) {
                <button
                  matButton
                  type="button"
                  [attr.data-testid]="'contract-sign-' + c.id"
                  (click)="sign(c)"
                >
                  <mat-icon>draw</mat-icon>{{ t('contracts.sign.action') }}
                </button>
              }
            </li>
          }
        </ul>
      }
    </section>
  `,
  styles: `
    .contracts {
      list-style: none;
      margin: 0;
      padding: 0;
    }
    .contracts li {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: var(--ot-space-1) var(--ot-space-4);
    }
    .signed {
      color: var(--mat-sys-primary);
      font-weight: 600;
    }
  `,
})
export class LeaseContractSection {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly feedback = inject(SaveFeedback);
  private readonly letters = inject(LetterActions);
  private readonly currentUser = inject(CurrentUserService);

  readonly leaseId = input.required<number>();
  /** A contract was created (a new document) or signed (the contract date). */
  readonly changed = output<void>();

  protected readonly opening = signal(false);
  protected readonly formatDate = formatDate;
  protected readonly formatDateTime = formatDateTime;
  /** Contracts contain contact details: letters and personal data (decision 208). */
  protected readonly canWrite = computed(
    () => this.currentUser.canWriteLetters() && this.currentUser.canSeePersonalData(),
  );
  private readonly draft = resource({
    params: () => (this.currentUser.canSeePersonalData() ? { leaseId: this.leaseId() } : undefined),
    loader: ({ params }) => this.api.invoke(getLeaseContractDraft, params),
  });
  protected readonly contracts = computed<readonly LeaseContractResponse[]>(() =>
    this.draft.hasValue() ? this.draft.value().contracts : [],
  );
  protected readonly signed = computed(() => this.contracts().some((c) => !!c.signedOn));

  protected async open(): Promise<void> {
    this.opening.set(true);
    try {
      const draft = await this.api.invoke(getLeaseContractDraft, { leaseId: this.leaseId() });
      const created = await firstValueFrom(
        this.dialog
          .open<LeaseContractWizard, LeaseContractWizardData, LeaseContractResponse>(
            LeaseContractWizard,
            { data: { leaseId: this.leaseId(), draft }, ...dialogSize('l') },
          )
          .afterClosed(),
      );
      if (created) {
        this.draft.reload();
        this.changed.emit();
      }
    } finally {
      this.opening.set(false);
    }
  }

  protected async sign(contract: LeaseContractResponse): Promise<void> {
    const signedOn = await firstValueFrom(
      this.dialog
        .open<LeaseContractSignDialog, void, string>(LeaseContractSignDialog)
        .afterClosed(),
    );
    if (!signedOn) {
      return;
    }
    try {
      await this.api.invoke(signLeaseContract, {
        leaseId: this.leaseId(),
        id: contract.id,
        body: { signedOn, version: contract.version },
      });
      this.feedback.saved();
      this.draft.reload();
      this.changed.emit();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.draft.reload());
    }
  }

  protected async download(contract: LeaseContractResponse): Promise<void> {
    const content = await this.api.invoke(downloadDocument, { id: contract.documentId! });
    saveFile(new Blob([content], { type: 'application/pdf' }), `Mietvertrag-${contract.id}.pdf`);
  }

  protected async addendum(): Promise<void> {
    await this.letters.write({ leaseId: this.leaseId() });
  }
}
