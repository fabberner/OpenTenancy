import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  inject,
  OnInit,
  resource,
  signal,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatAutocompleteModule } from '@angular/material/autocomplete';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import {
  Api,
  TerminationResponse,
  getTerminationProposal,
  listContactLeases,
  listLeases,
  recordTermination,
} from '../../api';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';
import { formatDate } from '../../core/format';
import { problemOf } from '../../core/forms/problem';
import { Notice } from '../../core/layout/notice';

/** A lease to choose: running leases only. */
interface LeaseChoice {
  readonly id: number;
  readonly label: string;
}

/** The lease field: a chosen lease, the typed text, or empty. */
type LeaseInput = LeaseChoice | string | null;

/** Where the notice comes from (requirement 171): a stored document, or a document of the Paperless inbox. */
export interface TerminationDialogData {
  readonly fileName: string;
  /** The day the letter came in: Paperless "added" or the upload day (decision 456). */
  readonly receivedOn: string;
  /** A stored document; it is copied to the lease file unless it belongs to the lease. */
  readonly documentId?: number;
  readonly leaseId?: number;
  readonly contactId?: number;
  /** The Paperless inbox: files the document with the lease and returns its ID, before the notice is recorded. */
  readonly fileWithLease?: (leaseId: number) => Promise<number>;
}

/**
 * Records a tenant's notice of termination (requirement 171, decisions 455–458): the lease, the receipt date, the
 * suggested end by § 573c BGB with its explanation – not legal advice –, and on confirmation the end date, the
 * process "Termination and move-out" and the letter in the lease file.
 */
@Component({
  selector: 'ot-termination-dialog',
  imports: [
    Notice,
    DATE_PICKER,
    MatAutocompleteModule,
    MatButtonModule,
    MatCheckboxModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatProgressBarModule,
    ReactiveFormsModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; read: 'leases.termination'">
      <h2 mat-dialog-title>{{ t('title') }}</h2>
      <form [formGroup]="form" (ngSubmit)="save()">
        <mat-dialog-content class="content">
          <p class="hint">{{ t('from', { name: data.fileName }) }}</p>
          <mat-form-field>
            <mat-label>{{ t('lease') }}</mat-label>
            <input
              matInput
              formControlName="lease"
              [matAutocomplete]="leaseList"
              data-testid="termination-lease"
            />
            <mat-autocomplete #leaseList [displayWith]="leaseName">
              @for (l of leaseOptions(); track l.id) {
                <mat-option [value]="l">{{ l.label }}</mat-option>
              }
            </mat-autocomplete>
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('receivedOn') }}</mat-label>
            <input
              matInput
              [matDatepicker]="receivedPicker"
              formControlName="receivedOn"
              data-testid="termination-received"
            />
            <mat-datepicker-toggle matIconSuffix [for]="receivedPicker" />
            <mat-datepicker #receivedPicker />
            <mat-hint>{{ t('receivedHint') }}</mat-hint>
          </mat-form-field>
          @if (proposal.isLoading()) {
            <mat-progress-bar mode="indeterminate" />
          }
          @if (proposal.hasValue() && proposal.value(); as p) {
            <p class="explanation" data-testid="termination-explanation">
              {{ explanation() }}
            </p>
            @if (p.tenants.length > 1) {
              <ot-notice tone="warning" data-testid="termination-all-tenants"
                ><span>{{ t('allTenants', { tenants: p.tenants.join(', ') }) }}</span>
              </ot-notice>
            }
            <mat-form-field>
              <mat-label>{{ t('endDate') }}</mat-label>
              <input
                matInput
                [matDatepicker]="endPicker"
                formControlName="endDate"
                data-testid="termination-end"
              />
              <mat-datepicker-toggle matIconSuffix [for]="endPicker" />
              <mat-datepicker #endPicker />
              <mat-hint>{{ t('notLegalAdvice') }}</mat-hint>
            </mat-form-field>
            @if (p.currentEndDate) {
              <mat-checkbox formControlName="replace" data-testid="termination-replace">
                {{ t('replace', { date: date(p.currentEndDate) }) }}
              </mat-checkbox>
            }
            <p class="hint" data-testid="termination-process">
              {{ p.processRunning ? t('processRunning') : t('processStarts') }}
            </p>
          }
          @if (problem(); as code) {
            <ot-notice tone="error" role="alert">{{ t('problem.' + code) }}</ot-notice>
          }
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          <button matButton type="button" mat-dialog-close>{{ t('cancel') }}</button>
          <button
            matButton="filled"
            type="submit"
            data-testid="termination-save"
            [disabled]="busy() || !canSave()"
          >
            {{ t('save') }}
          </button>
        </mat-dialog-actions>
      </form>
    </ng-container>
  `,
  styles: `
    .content {
      display: flex;
      flex-direction: column;
      gap: var(--ot-space-1);
      min-width: min(34rem, 80vw);
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
    }
    .explanation {
      padding: var(--ot-space-2) var(--ot-space-3);
      border-radius: 8px;
      background: var(--mat-sys-surface-container);
    }
  `,
})
export class TerminationDialog implements OnInit {
  private readonly api = inject(Api);
  private readonly transloco = inject(TranslocoService);
  private readonly dialogRef =
    inject<MatDialogRef<TerminationDialog, TerminationResponse>>(MatDialogRef);
  protected readonly data = inject<TerminationDialogData>(MAT_DIALOG_DATA);
  protected readonly busy = signal(false);
  protected readonly problem = signal<string | null>(null);

  protected readonly form = new FormGroup({
    lease: new FormControl<LeaseInput>(null, Validators.required),
    receivedOn: new FormControl(this.data.receivedOn, {
      nonNullable: true,
      validators: Validators.required,
    }),
    endDate: new FormControl('', { nonNullable: true, validators: Validators.required }),
    replace: new FormControl(false, { nonNullable: true }),
  });
  private readonly lease = toSignal(this.form.controls.lease.valueChanges, {
    initialValue: null as LeaseInput,
  });
  private readonly receivedOn = toSignal(this.form.controls.receivedOn.valueChanges, {
    initialValue: this.data.receivedOn,
  });
  private readonly replace = toSignal(this.form.controls.replace.valueChanges, {
    initialValue: false,
  });

  /** Running leases matching the typed text, or the leases of the document's contact. */
  private readonly searched = resource({
    params: () => {
      const value = this.lease();
      return typeof value === 'string' && value.trim().length > 1 ? { q: value.trim() } : undefined;
    },
    loader: async ({ params }) =>
      (
        await this.api.invoke(listLeases, {
          q: params.q,
          size: 10,
          status: ['ACTIVE', 'TERMINATED'],
        })
      ).items.map((l) => ({
        id: l.id,
        label: [l.reference, l.tenantNames.join(', '), l.propertyName].filter(Boolean).join(' · '),
      })),
  });
  protected readonly leaseOptions = computed(() =>
    this.searched.hasValue() ? (this.searched.value() ?? []) : [],
  );
  protected readonly leaseName = (lease: LeaseInput): string =>
    typeof lease === 'object' && lease ? lease.label : (lease ?? '');

  private readonly leaseId = computed(() => {
    const value = this.lease();
    return typeof value === 'object' && value ? value.id : null;
  });

  protected readonly proposal = resource({
    params: () => {
      const id = this.leaseId();
      const day = this.receivedOn();
      return id && day ? { id, receivedOn: day } : undefined;
    },
    loader: ({ params }) => this.api.invoke(getTerminationProposal, params),
  });

  protected readonly canSave = computed(() => {
    if (!this.proposal.hasValue()) {
      return false;
    }
    const p = this.proposal.value();
    return !!p && (!p.currentEndDate || this.replace());
  });

  /** "Received by the 3rd working day of December (Thu 3 Dec) → end of February." and the cases without one. */
  protected readonly explanation = computed(() => {
    if (!this.proposal.hasValue() || !this.proposal.value()) {
      return '';
    }
    const p = this.proposal.value()!;
    const t = (key: string, params?: Record<string, unknown>) =>
      this.transloco.translate(`leases.termination.basis.${key}`, params);
    switch (p.basis) {
      case 'FIXED_TERM':
      case 'WAIVER':
      case 'COMMERCIAL_UNKNOWN':
        return t(p.basis);
      default:
        return t(p.inTime ? 'inTime' : 'late', {
          deadline: this.date(p.deadline),
          months: p.months,
          end: p.endDate ? this.date(p.endDate) : '',
        });
    }
  });

  constructor() {
    // The suggested end fills the field; the user may change it.
    effect(() => {
      if (!this.proposal.hasValue()) {
        return;
      }
      const p = this.proposal.value();
      this.form.controls.endDate.setValue(p?.endDate ?? '');
      // A lease preselected by its ID gets its name from the proposal.
      const lease = this.form.controls.lease.value;
      if (p && typeof lease === 'object' && lease && !lease.label) {
        const label = [p.reference, p.tenants.join(', '), p.propertyName]
          .filter(Boolean)
          .join(' · ');
        this.form.controls.lease.setValue({ id: lease.id, label }, { emitEvent: false });
      }
    });
  }

  ngOnInit(): void {
    void this.preselect();
  }

  protected date(value: string): string {
    return formatDate(value, this.transloco.getActiveLang());
  }

  /** The lease of the document, or the only running lease of its contact (requirement 171). */
  private async preselect(): Promise<void> {
    if (this.data.leaseId) {
      this.form.controls.lease.setValue({ id: this.data.leaseId, label: '' });
      return;
    }
    if (!this.data.contactId) {
      return;
    }
    // Without the leases of the contact the user chooses the lease.
    const found = await this.api
      .invoke(listContactLeases, { contactId: this.data.contactId })
      .catch(() => []);
    const leases = found.filter((l) => l.status === 'ACTIVE' || l.status === 'TERMINATED');
    if (leases.length === 1) {
      const l = leases[0];
      this.form.controls.lease.setValue({
        id: l.id,
        label: [l.reference, l.tenantNames.join(', '), l.propertyName].filter(Boolean).join(' · '),
      });
    }
  }

  protected async save(): Promise<void> {
    const leaseId = this.leaseId();
    const p = this.proposal.hasValue() ? this.proposal.value() : undefined;
    if (!leaseId || !p || this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    this.busy.set(true);
    this.problem.set(null);
    try {
      const documentId = this.data.fileWithLease
        ? await this.data.fileWithLease(leaseId)
        : this.data.documentId;
      const recorded = await this.api.invoke(recordTermination, {
        id: leaseId,
        body: {
          version: p.version,
          receivedOn: v.receivedOn,
          endDate: v.endDate,
          ...(documentId ? { documentId } : {}),
          ...(v.replace ? { replaceEndDate: true } : {}),
        },
      });
      this.dialogRef.close(recorded);
    } catch (error) {
      const code = problemOf(error)?.code;
      this.problem.set(
        code &&
          ['LEASE_END_DATE_SET', 'LEASE_NOT_RUNNING', 'CONCURRENT_MODIFICATION'].includes(code)
          ? code
          : 'OTHER',
      );
    } finally {
      this.busy.set(false);
    }
  }
}
