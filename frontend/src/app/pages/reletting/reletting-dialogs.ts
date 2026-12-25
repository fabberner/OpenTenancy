import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import {
  Api,
  ApplicantResponse,
  createListingApplicant,
  downloadApplicantDocument,
  offerListingViewing,
  selectApplicant,
  setApplicantNotes,
} from '../../api';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { isEmailAddress } from '../../core/forms/validation-messages';
import { saveFile } from '../../core/files/save-file';
import { formatDate, formatMoney } from '../../core/format';
import { instantOf } from '../calendar/calendar';
import { Notify } from '../../core/notify';

/** "Offer viewing" (decision 503): a slot for one applicant or a group viewing with capacity. */
@Component({
  selector: 'ot-viewing-dialog',
  imports: [
    DATE_PICKER,
    FormsModule,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ t('reletting.viewings.offer') }}</h2>
      <mat-dialog-content>
        <div class="grid">
          <mat-form-field>
            <mat-label>{{ t('reletting.viewings.day') }}</mat-label>
            <input
              matInput
              required
              [matDatepicker]="picker"
              [(ngModel)]="day"
              data-testid="viewing-day"
            />
            <mat-datepicker-toggle matIconSuffix [for]="picker" />
            <mat-datepicker #picker />
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('reletting.viewings.from') }}</mat-label>
            <input matInput type="time" required [(ngModel)]="from" data-testid="viewing-from" />
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('reletting.viewings.to') }}</mat-label>
            <input matInput type="time" required [(ngModel)]="to" data-testid="viewing-to" />
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('reletting.viewings.capacity') }}</mat-label>
            <input
              matInput
              type="number"
              min="1"
              max="50"
              required
              [(ngModel)]="capacity"
              data-testid="viewing-capacity"
            />
            <mat-hint>{{ t('reletting.viewings.capacityHint') }}</mat-hint>
          </mat-form-field>
          <mat-form-field class="wide">
            <mat-label>{{ t('reletting.viewings.place') }}</mat-label>
            <input matInput maxlength="300" [(ngModel)]="place" />
            <mat-hint>{{ t('reletting.viewings.placeHint') }}</mat-hint>
          </mat-form-field>
        </div>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
        <button
          matButton="filled"
          type="button"
          [disabled]="!day || !from || !to || to <= from || busy()"
          (click)="save()"
          data-testid="viewing-save"
        >
          {{ t('reletting.viewings.offerAction') }}
        </button>
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .grid {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(10rem, 1fr));
      column-gap: var(--ot-space-3);
    }
    .wide {
      grid-column: 1 / -1;
    }
  `,
})
export class ViewingDialog {
  private readonly api = inject(Api);
  private readonly ref = inject(MatDialogRef<ViewingDialog, boolean>);
  private readonly feedback = inject(SaveFeedback);
  protected readonly data = inject<{ listingId: number; day: string }>(MAT_DIALOG_DATA);
  protected day = this.data.day;
  protected from = '17:00';
  protected to = '17:30';
  protected capacity = 1;
  protected place = '';
  protected readonly busy = signal(false);

  protected async save(): Promise<void> {
    this.busy.set(true);
    try {
      await this.api.invoke(offerListingViewing, {
        id: this.data.listingId,
        body: {
          startsAt: instantOf(this.day, this.from),
          endsAt: instantOf(this.day, this.to),
          capacity: this.capacity,
          place: this.place.trim() || undefined,
        },
      });
      this.ref.close(true);
    } catch (error) {
      this.feedback.failed(error, undefined, () => undefined);
    } finally {
      this.busy.set(false);
    }
  }
}

/** A person entered by hand: an applicant from a call, or a further tenant when selecting. */
interface Person {
  firstName: string;
  lastName: string;
  email: string;
  phone: string;
}

function emptyPerson(): Person {
  return { firstName: '', lastName: '', email: '', phone: '' };
}

function complete(p: Person): boolean {
  return !!p.firstName.trim() && !!p.lastName.trim() && isEmailAddress(p.email);
}

/** An applicant entered by staff (requirement 180); gets the personal link by email. */
@Component({
  selector: 'ot-applicant-add-dialog',
  imports: [
    FormsModule,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ t('reletting.applicants.add') }}</h2>
      <mat-dialog-content>
        <mat-form-field class="full">
          <mat-label>{{ t('reletting.applicants.firstName') }}</mat-label>
          <input
            matInput
            required
            maxlength="100"
            [(ngModel)]="person.firstName"
            data-testid="applicant-first-name"
          />
        </mat-form-field>
        <mat-form-field class="full">
          <mat-label>{{ t('reletting.applicants.lastName') }}</mat-label>
          <input
            matInput
            required
            maxlength="100"
            [(ngModel)]="person.lastName"
            data-testid="applicant-last-name"
          />
        </mat-form-field>
        <mat-form-field class="full">
          <mat-label>{{ t('reletting.applicants.email') }}</mat-label>
          <input
            matInput
            required
            type="email"
            [(ngModel)]="person.email"
            data-testid="applicant-email"
          />
          <mat-hint>{{ t('reletting.applicants.emailHint') }}</mat-hint>
        </mat-form-field>
        <mat-form-field class="full">
          <mat-label>{{ t('reletting.applicants.phone') }}</mat-label>
          <input matInput maxlength="40" [(ngModel)]="person.phone" />
        </mat-form-field>
        <mat-form-field class="full">
          <mat-label>{{ t('reletting.applicants.message') }}</mat-label>
          <textarea matInput rows="3" maxlength="2000" [(ngModel)]="message"></textarea>
        </mat-form-field>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
        <button
          matButton="filled"
          type="button"
          [disabled]="!valid() || busy()"
          (click)="save()"
          data-testid="applicant-save"
        >
          {{ t('common.save') }}
        </button>
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .full {
      width: 100%;
    }
  `,
})
export class ApplicantAddDialog {
  private readonly api = inject(Api);
  private readonly ref = inject(MatDialogRef<ApplicantAddDialog, boolean>);
  private readonly feedback = inject(SaveFeedback);
  protected readonly data = inject<{ listingId: number }>(MAT_DIALOG_DATA);
  protected readonly person = emptyPerson();
  protected message = '';
  protected readonly busy = signal(false);

  protected valid(): boolean {
    return complete(this.person);
  }

  protected async save(): Promise<void> {
    this.busy.set(true);
    try {
      await this.api.invoke(createListingApplicant, {
        id: this.data.listingId,
        body: {
          firstName: this.person.firstName.trim(),
          lastName: this.person.lastName.trim(),
          email: this.person.email.trim(),
          phone: this.person.phone.trim() || undefined,
          message: this.message.trim() || undefined,
        },
      });
      this.ref.close(true);
    } catch (error) {
      this.feedback.failed(error, undefined, () => undefined);
    } finally {
      this.busy.set(false);
    }
  }
}

/**
 * An applicant with the enquiry, the self-disclosure and the proofs (only with PERSONAL_DATA_READ, decision 506) and
 * internal notes.
 */
@Component({
  selector: 'ot-applicant-dialog',
  imports: [
    FormsModule,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatTooltipModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      @let a = data.applicant;
      <h2 mat-dialog-title>{{ a.firstName }} {{ a.lastName }}</h2>
      <mat-dialog-content>
        <dl class="facts" data-testid="applicant-details">
          <dt>{{ t('reletting.applicants.status') }}</dt>
          <dd>{{ t('reletting.applicantStatuses.' + a.status) }}</dd>
          <dt>{{ t('reletting.applicants.email') }}</dt>
          <dd>{{ a.email }}</dd>
          @if (a.phone) {
            <dt>{{ t('reletting.applicants.phone') }}</dt>
            <dd>{{ a.phone }}</dd>
          }
          @if (a.preferredTime) {
            <dt>{{ t('reletting.applicants.preferredTime') }}</dt>
            <dd>{{ a.preferredTime }}</dd>
          }
          @if (a.message) {
            <dt>{{ t('reletting.applicants.message') }}</dt>
            <dd class="message">{{ a.message }}</dd>
          }
          @if (a.deleteAfter) {
            <dt>{{ t('reletting.applicants.deleteAfter') }}</dt>
            <dd>{{ date(a.deleteAfter) }}</dd>
          }
        </dl>
        @if (a.disclosure; as d) {
          <h3>{{ t('reletting.disclosure.title') }}</h3>
          <dl class="facts" data-testid="applicant-disclosure">
            <dt>{{ t('reletting.disclosure.persons') }}</dt>
            <dd>
              {{
                t('reletting.disclosure.personsValue', {
                  adults: d.adults,
                  children: d.children ?? 0,
                })
              }}
            </dd>
            <dt>{{ t('reletting.disclosure.netIncome') }}</dt>
            <dd>{{ money(d.netIncome) }}</dd>
            <dt>{{ t('reletting.disclosure.employment') }}</dt>
            <dd>
              {{ d.employment ? t('reletting.disclosure.employments.' + d.employment) : '–' }}
            </dd>
            <dt>{{ t('reletting.disclosure.pets') }}</dt>
            <dd>{{ d.pets ? t('reletting.disclosure.petKinds.' + d.pets) : '–' }}</dd>
            @if (d.wbs !== undefined && d.wbs !== null) {
              <dt>{{ t('reletting.disclosure.wbs') }}</dt>
              <dd>
                {{ t(d.wbs ? 'common.yes' : 'common.no') }}
                @if (d.wbsValidUntil) {
                  ({{ date(d.wbsValidUntil) }})
                }
              </dd>
            }
          </dl>
        } @else if (a.disclosedAt) {
          <p class="hint">{{ t('reletting.disclosure.hidden') }}</p>
        }
        @if (a.documents?.length) {
          <h3>{{ t('reletting.documents.title') }}</h3>
          <ul class="documents" data-testid="applicant-documents">
            @for (doc of a.documents; track doc.id) {
              <li>
                <button matButton type="button" (click)="download(doc.id, doc.fileName)">
                  <mat-icon>download</mat-icon>{{ t('reletting.documents.kinds.' + doc.kind) }} –
                  {{ doc.fileName }}
                </button>
              </li>
            }
          </ul>
        }
        <mat-form-field class="full">
          <mat-label>{{ t('reletting.applicants.notes') }}</mat-label>
          <textarea
            matInput
            rows="3"
            maxlength="2000"
            [(ngModel)]="notes"
            data-testid="applicant-notes"
          ></textarea>
        </mat-form-field>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button matButton type="button" mat-dialog-close>{{ t('common.close') }}</button>
        @if (data.canEdit) {
          <button
            matButton="filled"
            type="button"
            (click)="save()"
            data-testid="applicant-notes-save"
          >
            {{ t('common.save') }}
          </button>
        }
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .facts {
      display: grid;
      grid-template-columns: max-content 1fr;
      gap: var(--ot-space-1) var(--ot-space-4);
      margin: 0 0 var(--ot-space-3);
    }
    dt {
      color: var(--mat-sys-on-surface-variant);
    }
    dd {
      margin: 0;
    }
    .message {
      white-space: pre-line;
    }
    .documents {
      list-style: none;
      padding: 0;
    }
    .full {
      width: 100%;
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class ApplicantDialog {
  private readonly api = inject(Api);
  private readonly ref = inject(MatDialogRef<ApplicantDialog, boolean>);
  private readonly feedback = inject(SaveFeedback);
  private readonly transloco = inject(TranslocoService);
  private readonly language = toSignal(this.transloco.langChanges$, {
    initialValue: this.transloco.getActiveLang(),
  });
  protected readonly data = inject<{ applicant: ApplicantResponse; canEdit: boolean }>(
    MAT_DIALOG_DATA,
  );
  protected notes = this.data.applicant.notes ?? '';

  protected date(value: string): string {
    return formatDate(value, this.language());
  }

  protected money(value: number | undefined): string {
    return value === undefined ? '–' : formatMoney(value, this.language());
  }

  protected async download(documentId: number, fileName: string): Promise<void> {
    try {
      saveFile(
        await this.api.invoke(downloadApplicantDocument, {
          id: this.data.applicant.id,
          documentId,
        }),
        fileName,
      );
    } catch (error) {
      this.feedback.failed(error, undefined, () => undefined);
    }
  }

  protected async save(): Promise<void> {
    try {
      await this.api.invoke(setApplicantNotes, {
        id: this.data.applicant.id,
        body: { notes: this.notes.trim() || undefined, version: this.data.applicant.version },
      });
      this.feedback.saved();
      this.ref.close(true);
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.ref.close(true));
    }
  }
}

/**
 * "Select" (decision 504): the applicant and further tenants become contacts and a draft lease with the listing's
 * amounts; closes with the ID of the draft lease.
 */
@Component({
  selector: 'ot-applicant-select-dialog',
  imports: [
    FormsModule,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatTooltipModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ t('reletting.select.title') }}</h2>
      <mat-dialog-content>
        <p>{{ t('reletting.select.text', { name: data.name }) }}</p>
        @for (p of further(); track $index; let i = $index) {
          <div class="row">
            <mat-form-field>
              <mat-label>{{ t('reletting.applicants.firstName') }}</mat-label>
              <input matInput maxlength="100" [(ngModel)]="p.firstName" />
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('reletting.applicants.lastName') }}</mat-label>
              <input matInput maxlength="100" [(ngModel)]="p.lastName" />
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('reletting.applicants.email') }}</mat-label>
              <input matInput type="email" [(ngModel)]="p.email" />
            </mat-form-field>
            <button
              matIconButton
              type="button"
              (click)="remove(i)"
              [attr.aria-label]="t('reletting.select.remove')"
              [matTooltip]="t('reletting.select.remove')"
            >
              <mat-icon>close</mat-icon>
            </button>
          </div>
        }
        <button matButton type="button" (click)="add()" data-testid="select-add-tenant">
          <mat-icon>person_add</mat-icon>{{ t('reletting.select.addTenant') }}
        </button>
        <p class="hint">{{ t('reletting.select.hint') }}</p>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
        <button
          matButton="filled"
          type="button"
          [disabled]="!valid() || busy()"
          (click)="save()"
          data-testid="select-confirm"
        >
          {{ t('reletting.select.confirm') }}
        </button>
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .row {
      display: flex;
      flex-wrap: wrap;
      gap: var(--ot-space-2);
      align-items: center;
    }
    .row mat-form-field {
      flex: 1 1 10rem;
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
    }
  `,
})
export class ApplicantSelectDialog {
  private readonly api = inject(Api);
  private readonly ref = inject(MatDialogRef<ApplicantSelectDialog, number>);
  private readonly feedback = inject(SaveFeedback);
  protected readonly data = inject<{ applicantId: number; name: string }>(MAT_DIALOG_DATA);
  protected readonly further = signal<Person[]>([]);
  protected readonly busy = signal(false);

  protected add(): void {
    this.further.update((f) => [...f, emptyPerson()]);
  }

  protected remove(index: number): void {
    this.further.update((f) => f.filter((_, i) => i !== index));
  }

  protected valid(): boolean {
    return this.further().every(complete);
  }

  protected async save(): Promise<void> {
    this.busy.set(true);
    try {
      const selection = await this.api.invoke(selectApplicant, {
        id: this.data.applicantId,
        body: {
          furtherTenants: this.further().map((p) => ({
            firstName: p.firstName.trim(),
            lastName: p.lastName.trim(),
            email: p.email.trim(),
            phone: p.phone.trim() || undefined,
          })),
        },
      });
      this.ref.close(selection.leaseId);
    } catch (error) {
      this.feedback.failed(error, undefined, () => undefined);
    } finally {
      this.busy.set(false);
    }
  }
}

/** The ad text to copy (decision 501). */
@Component({
  selector: 'ot-ad-text-dialog',
  imports: [MatButtonModule, MatDialogModule, MatIconModule, TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ t('reletting.adText.title') }}</h2>
      <mat-dialog-content>
        <pre class="text" data-testid="ad-text">{{ data.text }}</pre>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button matButton type="button" mat-dialog-close>{{ t('common.close') }}</button>
        <button matButton="filled" type="button" (click)="copy()" data-testid="ad-text-copy">
          <mat-icon>content_copy</mat-icon>{{ t('reletting.adText.copy') }}
        </button>
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .text {
      white-space: pre-wrap;
      font: var(--mat-sys-body-medium);
      margin: 0;
    }
  `,
})
export class AdTextDialog {
  private readonly notify = inject(Notify);
  private readonly transloco = inject(TranslocoService);
  protected readonly data = inject<{ text: string }>(MAT_DIALOG_DATA);

  protected async copy(): Promise<void> {
    await navigator.clipboard?.writeText(this.data.text);
    this.notify.confirm(this.transloco.translate('reletting.adText.copied'));
  }
}
