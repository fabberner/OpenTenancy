import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  resource,
  signal,
} from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatTableModule } from '@angular/material/table';
import { RouterLink } from '@angular/router';
import { TranslocoDirective } from '@jsverse/transloco';
import { EmptyState } from '../../core/layout/empty-state';

import {
  Api,
  BuildingResponse,
  ReadingRequestResponse,
  closeReadingRequest,
  createReadingRequest,
  listReadingRequests,
  remindReadingRequest,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { formatDate } from '../../core/format';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { HelpLink } from '../../help/help-link';
import { today } from '../tasks/tasks';
import { SectionHeader } from '../../core/layout/section-header';

/**
 * Reading requests of a property (requirement 060, decision 183): ask the tenants of the property or a building to
 * report their meter readings by a deadline, follow the progress per unit, remind once after the deadline, close.
 */
@Component({
  selector: 'ot-reading-request-section',
  imports: [
    SectionHeader,
    EmptyState,
    DATE_PICKER,
    HelpLink,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    MatTableModule,
    ReactiveFormsModule,
    RouterLink,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: '../properties/property-detail-page.scss',
  template: `
    <section
      class="card"
      data-testid="reading-request-section"
      *transloco="let t; currentLang as lang"
    >
      <ot-section-header>
        <div class="ot-title">
          <h2>{{ t('readingRequests.title') }}</h2>
          <ot-help-link chapter="meters" anchor="reading-requests" />
        </div>
        @if (canCreate() && !creating()) {
          <button
            matButton
            type="button"
            data-testid="reading-request-add"
            (click)="creating.set(true)"
          >
            <mat-icon>add</mat-icon>
            {{ t('readingRequests.add') }}
          </button>
        }
      </ot-section-header>
      @if (creating()) {
        <form class="create" [formGroup]="form" (ngSubmit)="create()">
          @if (buildings().length > 1) {
            <mat-form-field>
              <mat-label>{{ t('readingRequests.building') }}</mat-label>
              <mat-select formControlName="buildingId">
                <mat-option [value]="null">{{ t('readingRequests.wholeProperty') }}</mat-option>
                @for (b of buildings(); track b.id) {
                  <mat-option [value]="b.id">{{ b.name }}</mat-option>
                }
              </mat-select>
            </mat-form-field>
          }
          <mat-form-field>
            <mat-label>{{ t('readingRequests.readingDate') }}</mat-label>
            <input
              matInput
              [matDatepicker]="pickerReading"
              formControlName="readingDate"
              data-testid="reading-request-date"
            />
            <mat-datepicker-toggle matIconSuffix [for]="pickerReading" />
            <mat-datepicker #pickerReading />
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('readingRequests.deadline') }}</mat-label>
            <input
              matInput
              [matDatepicker]="pickerDeadline"
              formControlName="deadline"
              data-testid="reading-request-deadline"
            />
            <mat-datepicker-toggle matIconSuffix [for]="pickerDeadline" />
            <mat-datepicker #pickerDeadline />
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('readingRequests.reason') }}</mat-label>
            <mat-select formControlName="reason">
              <mat-option value="REGULAR">{{ t('readingRequests.reasons.REGULAR') }}</mat-option>
              <mat-option value="SPECIAL">{{ t('readingRequests.reasons.SPECIAL') }}</mat-option>
            </mat-select>
          </mat-form-field>
          <div class="actions">
            <button matButton type="button" (click)="creating.set(false)">
              {{ t('common.cancel') }}
            </button>
            <button
              matButton="filled"
              type="submit"
              [disabled]="busy()"
              data-testid="reading-request-save"
            >
              {{ t('readingRequests.send') }}
            </button>
          </div>
        </form>
      }
      @for (r of requests.hasValue() ? requests.value() : []; track r.id) {
        <div class="request" [attr.data-testid]="'reading-request-' + r.id">
          <div>
            <strong>
              {{ t('readingRequests.summary', { date: formatDate(r.readingDate, lang) }) }}
              @if (r.buildingName) {
                · {{ r.buildingName }}
              }
            </strong>
            · {{ t('readingRequests.until', { date: formatDate(r.deadline, lang) }) }} ·
            {{ t('readingRequests.statuses.' + r.status) }}
          </div>
          <div class="hint" [attr.data-testid]="'reading-request-counts-' + r.id">
            {{
              t('readingRequests.counts', {
                approved: r.approved,
                reported: r.reported,
                missing: r.missing,
              })
            }}
          </div>
          <ul class="units">
            @for (u of r.units; track u.unitId) {
              <li>
                <a [routerLink]="['/units', u.unitId]">{{ u.unitName }}</a>:
                <span [class]="'progress-' + u.progress">{{
                  t('readingRequests.progress.' + u.progress)
                }}</span>
              </li>
            }
          </ul>
          @if (canCreate() && r.status === 'OPEN') {
            <div class="actions">
              @if (!r.remindedAt && r.deadline < todayIso && r.missing > 0) {
                <button
                  matButton
                  type="button"
                  [disabled]="busy()"
                  [attr.data-testid]="'reading-request-remind-' + r.id"
                  (click)="remind(r)"
                >
                  <mat-icon>notifications</mat-icon>
                  {{ t('readingRequests.remind') }}
                </button>
              }
              <button
                matButton
                type="button"
                [disabled]="busy()"
                [attr.data-testid]="'reading-request-close-' + r.id"
                (click)="close(r)"
              >
                <mat-icon>check</mat-icon>
                {{ t('readingRequests.close') }}
              </button>
            </div>
          }
        </div>
      } @empty {
        <ot-empty-state icon="speed" [text]="t('readingRequests.empty')" />
      }
    </section>
  `,
  styles: `
    .create {
      display: flex;
      flex-wrap: wrap;
      gap: var(--ot-space-2);
      align-items: baseline;
    }
    .request {
      padding: var(--ot-space-3) 0;
      border-bottom: 1px solid var(--mat-sys-outline-variant);
    }
    .units {
      margin: var(--ot-space-1) 0;
      padding-left: 1.25rem;
    }
    .progress-MISSING,
    .progress-REJECTED {
      color: var(--mat-sys-error);
    }
    .actions {
      display: flex;
      gap: var(--ot-space-2);
    }
  `,
})
export class ReadingRequestSection {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly currentUser = inject(CurrentUserService);

  readonly propertyId = input.required<number>();
  readonly buildings = input.required<readonly BuildingResponse[]>();
  /** Archived properties get no new requests. */
  readonly archived = input(false);

  protected readonly requests = resource({
    params: () => ({ propertyId: this.propertyId() }),
    loader: ({ params }) => this.api.invoke(listReadingRequests, params),
  });
  protected readonly creating = signal(false);
  protected readonly busy = signal(false);
  protected readonly canCreate = computed(
    () => this.currentUser.canDecideRequests() && !this.archived(),
  );
  protected readonly todayIso = today();
  protected readonly formatDate = formatDate;
  protected readonly form = new FormGroup({
    buildingId: new FormControl<number | null>(null),
    readingDate: new FormControl(today(), { nonNullable: true, validators: Validators.required }),
    deadline: new FormControl('', { nonNullable: true, validators: Validators.required }),
    reason: new FormControl<'REGULAR' | 'SPECIAL'>('REGULAR', { nonNullable: true }),
  });

  protected async create(): Promise<void> {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    await this.run(async () => {
      await this.api.invoke(createReadingRequest, {
        propertyId: this.propertyId(),
        body: {
          readingDate: v.readingDate,
          deadline: v.deadline,
          reason: v.reason,
          ...(v.buildingId ? { buildingId: v.buildingId } : {}),
        },
      });
      this.creating.set(false);
      this.feedback.saved();
    });
  }

  protected async remind(request: ReadingRequestResponse): Promise<void> {
    await this.run(async () => {
      await this.api.invoke(remindReadingRequest, {
        id: request.id,
        body: { version: request.version },
      });
      this.feedback.saved();
    });
  }

  protected async close(request: ReadingRequestResponse): Promise<void> {
    await this.run(async () => {
      await this.api.invoke(closeReadingRequest, {
        id: request.id,
        body: { version: request.version },
      });
    });
  }

  private async run(action: () => Promise<void>): Promise<void> {
    this.busy.set(true);
    try {
      await action();
      this.requests.reload();
    } catch (error) {
      this.feedback.failed(error, this.form, () => this.requests.reload());
    } finally {
      this.busy.set(false);
    }
  }
}
