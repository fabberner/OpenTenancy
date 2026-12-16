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
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { Router } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import {
  Api,
  PortalMeterResponse,
  ReadingCheckResponse,
  checkPortalReading,
  listPortalLeases,
  listPortalMeters,
  listPortalReadingRequests,
  reportPortalReadings,
} from '../../api';
import { formatDate, formatDecimal } from '../../core/format';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { HelpLink } from '../../help/help-link';
import { today } from '../tasks/tasks';
import { Notice } from '../../core/layout/notice';
import { EmptyState } from '../../core/layout/empty-state';
import { PageHeader } from '../../core/layout/page-header';

/** What the tenant entered for one meter. */
interface Entry {
  value: string;
  date: string;
  photo: File | null;
  confirmed: boolean;
  check: ReadingCheckResponse | null;
}

const PHOTO_TYPES = 'image/jpeg,image/png,image/webp';

/**
 * Meter readings in the portal (requirement 060, decisions 179-183): the meters of the tenant's units with their last
 * reading; per meter a value, the reading date and a photo (camera on phones); the value is checked while typing and
 * an unusual consumption must be confirmed. The readings of one lease are sent together as one request.
 */
@Component({
  selector: 'ot-portal-meter-readings-page',
  imports: [
    PageHeader,
    EmptyState,
    Notice,
    DATE_PICKER,
    FormsModule,
    HelpLink,
    MatButtonModule,
    MatCardModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatProgressBarModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <ot-page-header>
        <div class="ot-title">
          <h1>{{ t('portal.readings.title') }}</h1>
          <ot-help-link chapter="portal-tenant" anchor="meter-readings" />
        </div>
      </ot-page-header>
      @if (meters.isLoading() || saving()) {
        <mat-progress-bar mode="indeterminate" />
      }
      @for (r of readingRequests(); track r.id) {
        <ot-notice tone="info" role="status" data-testid="portal-reading-request">
          {{
            t('portal.readings.requested', {
              date: date(r.readingDate),
              deadline: date(r.deadline),
            })
          }}
        </ot-notice>
      }
      @if (meters.hasValue() && meters.value().length === 0) {
        <ot-empty-state [text]="t('portal.readings.none')" data-testid="portal-no-meters" />
      }
      @if (leaseIds().length > 1) {
        <mat-form-field>
          <mat-label>{{ t('portal.readings.lease') }}</mat-label>
          <mat-select [ngModel]="leaseId()" (ngModelChange)="leaseId.set($event)">
            @for (id of leaseIds(); track id) {
              <mat-option [value]="id">{{ leaseLabel(id) }}</mat-option>
            }
          </mat-select>
        </mat-form-field>
      }
      @for (m of shown(); track m.meterId) {
        @let e = entry(m.meterId);
        <mat-card
          appearance="outlined"
          class="meter"
          [attr.data-testid]="'portal-meter-' + m.meterId"
        >
          <mat-card-header>
            <mat-icon mat-card-avatar>speed</mat-icon>
            <mat-card-title>{{ t('meters.types.' + m.type) }} · {{ m.officialId }}</mat-card-title>
            <mat-card-subtitle>
              {{ m.unitName }}
              @if (m.lastReadingDate) {
                ·
                {{
                  t('portal.readings.last', {
                    value: decimal(m.lastReadingValue!, m.decimals),
                    unit: t('meters.units.' + m.measurementUnit),
                    date: date(m.lastReadingDate),
                  })
                }}
              }
            </mat-card-subtitle>
          </mat-card-header>
          <mat-card-content>
            <div class="row">
              <mat-form-field>
                <mat-label>{{ t('portal.readings.value') }}</mat-label>
                <input
                  matInput
                  inputmode="decimal"
                  [ngModel]="e.value"
                  (ngModelChange)="update(m, { value: $event, confirmed: false })"
                  (blur)="check(m)"
                  [attr.data-testid]="'portal-reading-value-' + m.meterId"
                />
                <span matTextSuffix>{{ t('meters.units.' + m.measurementUnit) }}</span>
              </mat-form-field>
              <mat-form-field>
                <mat-label>{{ t('portal.readings.date') }}</mat-label>
                <input
                  matInput
                  [matDatepicker]="picker"
                  [ngModel]="e.date"
                  (ngModelChange)="update(m, { date: $event ?? '', confirmed: false }); check(m)"
                  [attr.data-testid]="'portal-reading-date-' + m.meterId"
                />
                <mat-datepicker-toggle matIconSuffix [for]="picker" />
                <mat-datepicker #picker />
              </mat-form-field>
            </div>
            @if (e.check; as c) {
              @if (c.errors.length > 0) {
                <ot-notice
                  tone="error"
                  role="alert"
                  [attr.data-testid]="'portal-reading-error-' + m.meterId"
                >
                  {{
                    t('portal.readings.errors.' + c.errors[0], {
                      value: decimal(c.lastReadingValue ?? 0, m.decimals),
                      date: date(c.lastReadingDate),
                    })
                  }}
                </ot-notice>
              } @else if (c.level === 'HIGH' || c.level === 'LOW') {
                <ot-notice
                  tone="warning"
                  role="status"
                  [attr.data-testid]="'portal-reading-warning-' + m.meterId"
                >
                  {{
                    t('portal.readings.' + (c.level === 'HIGH' ? 'high' : 'low'), {
                      factor: decimal(c.factor ?? 0, 1),
                    })
                  }}
                </ot-notice>
                <mat-checkbox
                  [ngModel]="e.confirmed"
                  (ngModelChange)="update(m, { confirmed: $event })"
                  [attr.data-testid]="'portal-reading-confirm-' + m.meterId"
                  >{{ t('portal.readings.confirm') }}</mat-checkbox
                >
              }
            }
            <div class="photo">
              <input
                #camera
                type="file"
                hidden
                capture="environment"
                [accept]="photoTypes"
                [attr.data-testid]="'portal-reading-photo-' + m.meterId"
                (change)="photo(m, camera)"
              />
              <button matButton="outlined" type="button" (click)="camera.click()">
                <mat-icon>photo_camera</mat-icon>
                {{ e.photo ? t('portal.readings.photoAgain') : t('portal.readings.photo') }}
              </button>
              @if (e.photo) {
                <span class="hint">{{ e.photo.name }}</span>
              }
            </div>
          </mat-card-content>
        </mat-card>
      }
      @if (problem(); as p) {
        <ot-notice tone="error" role="alert" data-testid="portal-readings-problem">
          {{ t('portal.readings.problems.' + p) }}
        </ot-notice>
      }
      @if (shown().length > 0) {
        <button
          matButton="filled"
          type="button"
          [disabled]="saving()"
          data-testid="portal-readings-send"
          (click)="send()"
        >
          {{ t('portal.readings.send') }}
        </button>
      }
    </ng-container>
  `,
  styles: `
    .meter {
      margin: var(--ot-space-3) 0;
    }
    .row {
      display: flex;
      flex-wrap: wrap;
      gap: var(--ot-space-2);
    }
    .photo {
      display: flex;
      align-items: center;
      gap: var(--ot-space-2);
      flex-wrap: wrap;
    }
    .notice,
    .hint {
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
    }
  `,
})
export class PortalMeterReadingsPage {
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly feedback = inject(SaveFeedback);
  private readonly transloco = inject(TranslocoService);

  protected readonly meters = resource({ loader: () => this.api.invoke(listPortalMeters) });
  private readonly requests = resource({
    loader: () => this.api.invoke(listPortalReadingRequests),
  });
  private readonly leases = resource({ loader: () => this.api.invoke(listPortalLeases) });
  protected readonly saving = signal(false);
  protected readonly problem = signal<string | null>(null);
  protected readonly photoTypes = PHOTO_TYPES;
  protected readonly leaseId = signal<number | null>(null);
  private readonly entries = signal<ReadonlyMap<number, Entry>>(new Map());

  protected readonly readingRequests = computed(() =>
    this.requests.hasValue() ? this.requests.value() : [],
  );
  protected readonly leaseIds = computed(() => [
    ...new Set((this.meters.hasValue() ? this.meters.value() : []).map((m) => m.leaseId)),
  ]);
  protected readonly shown = computed(() =>
    (this.meters.hasValue() ? this.meters.value() : []).filter((m) => m.leaseId === this.leaseId()),
  );

  constructor() {
    effect(() => {
      const ids = this.leaseIds();
      if (this.leaseId() === null && ids.length > 0) {
        this.leaseId.set(ids[0]);
      }
    });
  }

  protected entry(meterId: number): Entry {
    return (
      this.entries().get(meterId) ?? {
        value: '',
        date: this.defaultDate(),
        photo: null,
        confirmed: false,
        check: null,
      }
    );
  }

  protected update(meter: PortalMeterResponse, change: Partial<Entry>): void {
    const next = new Map(this.entries());
    next.set(meter.meterId, { ...this.entry(meter.meterId), ...change });
    this.entries.set(next);
    this.problem.set(null);
  }

  protected photo(meter: PortalMeterResponse, input: HTMLInputElement): void {
    const file = input.files?.[0] ?? null;
    input.value = '';
    if (file && !PHOTO_TYPES.split(',').includes(file.type)) {
      this.problem.set('photoType');
      return;
    }
    this.update(meter, { photo: file });
  }

  protected async check(meter: PortalMeterResponse): Promise<void> {
    const e = this.entry(meter.meterId);
    const value = parseValue(e.value);
    const date = e.date || null;
    if (value === null || date === null) {
      this.update(meter, { check: null });
      return;
    }
    try {
      const check = await this.api.invoke(checkPortalReading, {
        body: { leaseId: meter.leaseId, meterId: meter.meterId, readingDate: date, value },
      });
      this.update(meter, { check });
    } catch {
      this.update(meter, { check: null });
    }
  }

  protected async send(): Promise<void> {
    const leaseId = this.leaseId();
    const reported = this.shown()
      .map((m) => ({ meter: m, entry: this.entry(m.meterId) }))
      .filter((r) => r.entry.value.trim() !== '');
    if (leaseId === null || reported.length === 0) {
      this.problem.set('empty');
      return;
    }
    for (const r of reported) {
      await this.check(r.meter);
    }
    const checked = reported.map((r) => ({ ...r, entry: this.entry(r.meter.meterId) }));
    if (checked.some((r) => (r.entry.check?.errors.length ?? 0) > 0)) {
      this.problem.set('refused');
      return;
    }
    if (checked.some((r) => isUnusual(r.entry.check) && !r.entry.confirmed)) {
      this.problem.set('confirm');
      return;
    }
    if (checked.some((r) => !r.entry.photo)) {
      this.problem.set('photo');
      return;
    }
    const readingRequestId = this.readingRequests().find((r) => r.leaseId === leaseId)?.id ?? null;
    const data = {
      readingRequestId,
      readings: checked.map((r) => ({
        meterId: r.meter.meterId,
        readingDate: r.entry.date,
        value: String(parseValue(r.entry.value)),
        confirmed: r.entry.confirmed,
      })),
    };
    this.saving.set(true);
    try {
      const created = await this.api.invoke(reportPortalReadings, {
        body: {
          leaseId,
          data: JSON.stringify(data),
          photos: checked.map((r) => r.entry.photo as Blob),
        },
      });
      await this.router.navigate(['/portal/requests', created.id]);
    } catch (error) {
      this.saving.set(false);
      this.feedback.failed(error, undefined, () => this.meters.reload());
    }
  }

  protected leaseLabel(id: number): string {
    const lease = this.leases.hasValue() ? this.leases.value().find((l) => l.id === id) : undefined;
    return lease
      ? `${lease.propertyName} · ${lease.units.map((u) => u.name).join(', ')}`
      : String(id);
  }

  protected date(value: string | null | undefined): string {
    return formatDate(value, this.transloco.getActiveLang());
  }

  protected decimal(value: number, digits: number): string {
    return formatDecimal(value, this.transloco.getActiveLang(), digits);
  }

  /** The reading date of an open reading request of the lease if it has passed, otherwise today. */
  private defaultDate(): string {
    const request = this.readingRequests().find((r) => r.leaseId === this.leaseId());
    return request && request.readingDate <= today() ? request.readingDate : today();
  }
}

function isUnusual(check: ReadingCheckResponse | null): boolean {
  return check?.level === 'HIGH' || check?.level === 'LOW';
}

/** "1.075,5" (German) or "1,075.5" / "1075.5" (English) as a number. */
export function parseValue(text: string): number | null {
  const clean = text.trim().replace(/\s/g, '');
  if (!clean) {
    return null;
  }
  const lastComma = clean.lastIndexOf(',');
  const lastDot = clean.lastIndexOf('.');
  const normalized =
    lastComma > lastDot ? clean.replaceAll('.', '').replace(',', '.') : clean.replaceAll(',', '');
  const value = Number(normalized);
  return Number.isFinite(value) && value >= 0 ? value : null;
}
