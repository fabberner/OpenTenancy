import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  computed,
  inject,
  input,
  resource,
  signal,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import {
  Api,
  MeterReadingCheckResponse,
  MeterResponse,
  ReadingResponse,
  RequestResponse,
  checkMeterReading,
  listMeterReadings,
  listMeters,
} from '../../api';
import { dialogSize } from '../../core/dialog/dialog-size';
import { formatDate, formatDecimal } from '../../core/format';
import { Notice } from '../../core/layout/notice';
import { Thumbnail } from '../documents/thumbnail';
import { MeterPhotoData, MeterPhotoDialog } from './meter-photo-dialog';
import { isOpen } from './requests';

/** One reported reading as stored in the request (requirement 060). */
export interface ReportedReading {
  readonly meterId: number;
  readonly officialId: string;
  readonly type: string;
  readonly measurementUnit: string;
  readonly unitName: string;
  readonly readingDate: string;
  readonly value: string;
  readonly level: 'OK' | 'HIGH' | 'LOW' | 'NO_HISTORY';
  readonly factor?: string;
  readonly lastReadingDate?: string;
  readonly lastReadingValue?: string;
  readonly photoDocumentId?: number;
}

/** The decision per meter: approve or not, an optional corrected value with a note. */
export interface ReadingDecision {
  approve: boolean;
  value: string;
  note: string;
}

/** A corrected value whose consumption is unusual: approving it needs a confirmation (requirement 220, L29). */
export interface UnusualCorrection {
  readonly meterId: number;
  readonly officialId: string;
  readonly factor: number;
}

/** The replacement of a reported meter recorded after the report (requirement 220, L29). */
interface Replacement {
  readonly removedDate: string;
  readonly newOfficialId: string;
  /** The reading date is on or before the replacement: it is stored for the old meter. */
  readonly before: boolean;
}

/** The checked level of a corrected value. */
interface CorrectionCheck {
  readonly value: string;
  readonly result: MeterReadingCheckResponse;
}

const NUMBER = /^\d+(\.\d+)?$/;
const CHECK_DELAY_MS = 400;

/**
 * Review of reported meter readings (requirement 060, decision 182): per meter the photo (enlarged and turned in a
 * dialog), the value and date, the two readings before the reported date and the factor of the consumption; while
 * open, approve or reject per meter and correct a value with a note. A corrected value is checked as it is typed;
 * an unusual one asks for a confirmation when approving; a meter replaced since the report gets a hint (requirement
 * 220).
 */
@Component({
  selector: 'ot-meter-reading-review',
  imports: [
    FormsModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatInputModule,
    Notice,
    Thumbnail,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      @for (r of readings(); track r.meterId) {
        @let d = decision(r);
        <div class="reading" [attr.data-testid]="'review-reading-' + r.meterId">
          @if (r.photoDocumentId) {
            <button
              type="button"
              class="photo"
              [attr.aria-label]="t('requests.readings.enlarge')"
              [attr.title]="t('requests.readings.enlarge')"
              [attr.data-testid]="'review-photo-' + r.meterId"
              (click)="enlarge(r)"
            >
              <ot-thumbnail [documentId]="r.photoDocumentId" [alt]="r.officialId" />
            </button>
          }
          <div class="facts">
            <strong>{{ t('meters.types.' + r.type) }} · {{ r.officialId }}</strong>
            <span class="hint">{{ r.unitName }}</span>
            <span>
              {{ formatDecimal(+r.value, lang, 3) }} {{ t('meters.units.' + r.measurementUnit) }} ·
              {{ formatDate(r.readingDate, lang) }}
            </span>
            @let earlier = previous(r);
            @if (earlier) {
              <span class="hint" [attr.data-testid]="'review-previous-' + r.meterId">
                {{ t('requests.readings.previous') }}:
                @for (p of earlier; track p.id; let last = $last) {
                  {{ formatDate(p.readingDate, lang) }}: {{ formatDecimal(p.value, lang, 3) }}
                  {{ t('meters.units.' + r.measurementUnit) }} ({{
                    t('meters.readerTypes.' + p.readerType)
                  }}{{ p.estimated ? ', ' + t('requests.readings.estimated') : '' }}){{
                    last ? '' : ' · '
                  }}
                } @empty {
                  {{ t('requests.readings.noPrevious') }}
                }
              </span>
            } @else if (r.lastReadingDate) {
              <span class="hint">
                {{
                  t('requests.readings.last', {
                    value: formatDecimal(+(r.lastReadingValue ?? 0), lang, 3),
                    date: formatDate(r.lastReadingDate, lang),
                  })
                }}
              </span>
            }
            <span
              class="level"
              [class]="'level level-' + r.level"
              [attr.data-testid]="'review-level-' + r.meterId"
            >
              {{
                t('requests.readings.levels.' + r.level, {
                  factor: formatDecimal(+(r.factor ?? 0), lang, 1),
                })
              }}
            </span>
          </div>
          @if (open()) {
            @if (replacement(r); as rep) {
              <ot-notice
                class="replaced"
                [tone]="rep.before ? 'info' : 'warning'"
                [attr.data-testid]="'review-replaced-' + r.meterId"
              >
                {{
                  t(
                    rep.before
                      ? 'requests.readings.replacedBefore'
                      : 'requests.readings.replacedAfter',
                    { date: formatDate(rep.removedDate, lang), officialId: rep.newOfficialId }
                  )
                }}
              </ot-notice>
            }
          }
          @if (editable()) {
            <div class="decision">
              <mat-checkbox
                [ngModel]="d.approve"
                (ngModelChange)="change(r, { approve: $event })"
                [attr.data-testid]="'review-approve-' + r.meterId"
                >{{ t('requests.readings.approve') }}</mat-checkbox
              >
              <mat-form-field>
                <mat-label>{{ t('requests.readings.corrected') }}</mat-label>
                <input
                  matInput
                  inputmode="decimal"
                  [ngModel]="d.value"
                  (ngModelChange)="change(r, { value: $event })"
                  [attr.data-testid]="'review-value-' + r.meterId"
                />
              </mat-form-field>
              <mat-form-field>
                <mat-label>{{ t('requests.readings.note') }}</mat-label>
                <input
                  matInput
                  [ngModel]="d.note"
                  (ngModelChange)="change(r, { note: $event })"
                  [attr.data-testid]="'review-note-' + r.meterId"
                />
              </mat-form-field>
              @if (correctionCheck(r); as c) {
                @if (c.errors.length > 0) {
                  <span
                    class="level level-HIGH"
                    [attr.data-testid]="'review-corrected-level-' + r.meterId"
                  >
                    {{ t('requests.readings.correctedErrors.' + c.errors[0]) }}
                  </span>
                } @else {
                  <span
                    [class]="'level level-' + c.level"
                    [attr.data-testid]="'review-corrected-level-' + r.meterId"
                  >
                    {{
                      t('requests.readings.correctedLevel', {
                        level: t('requests.readings.levels.' + c.level, {
                          factor: formatDecimal(+(c.factor ?? 0), lang, 1),
                        }),
                      })
                    }}
                  </span>
                }
              }
            </div>
          }
        </div>
      }
    </ng-container>
  `,
  styles: `
    .reading {
      display: flex;
      flex-wrap: wrap;
      gap: var(--ot-space-4);
      padding: var(--ot-space-3) 0;
      border-bottom: 1px solid var(--mat-sys-outline-variant);
    }
    .photo {
      width: 160px;
      height: 120px;
      padding: 0;
      border: 0;
      background: none;
      cursor: zoom-in;
    }
    .photo ot-thumbnail {
      width: 100%;
      height: 100%;
    }
    .facts {
      display: flex;
      flex: 1 1 20rem;
      flex-direction: column;
      gap: var(--ot-space-1);
      min-width: 14rem;
      max-width: 36rem;
    }
    .replaced {
      flex-basis: 100%;
    }
    .decision {
      display: flex;
      flex-wrap: wrap;
      gap: var(--ot-space-2);
      align-items: center;
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
    .level {
      align-self: flex-start;
      padding: 0.125rem var(--ot-space-2);
      border-radius: var(--mat-sys-corner-small);
      font: var(--mat-sys-label-medium);
      background: var(--mat-sys-surface-container-high);
    }
    .level-HIGH,
    .level-LOW {
      background: var(--mat-sys-error-container);
      color: var(--mat-sys-on-error-container);
    }
    .level-OK {
      background: var(--mat-sys-secondary-container);
      color: var(--mat-sys-on-secondary-container);
    }
  `,
})
export class MeterReadingReview {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly transloco = inject(TranslocoService);

  readonly request = input.required<RequestResponse>();
  /** Open requests are decided per meter; decided ones are shown only. */
  readonly editable = input(false);

  private readonly decisions = signal<ReadonlyMap<number, ReadingDecision>>(new Map());
  private readonly checks = signal<ReadonlyMap<number, CorrectionCheck>>(new Map());
  private readonly timers = new Map<number, ReturnType<typeof setTimeout>>();
  protected readonly readings = computed(
    () => (this.request().payload['readings'] as ReportedReading[] | undefined) ?? [],
  );
  protected readonly open = computed(() => isOpen(this.request().status));
  protected readonly formatDate = formatDate;
  protected readonly formatDecimal = formatDecimal;

  /** The stored readings per meter, newest first; null for a meter whose list could not be loaded. */
  private readonly stored = resource({
    params: () => ({ meterIds: [...new Set(this.readings().map((r) => r.meterId))] }),
    loader: async ({ params }) =>
      new Map<number, ReadingResponse[] | null>(
        await Promise.all(
          params.meterIds.map((meterId) =>
            this.api
              .invoke(listMeterReadings, { meterId })
              .then((list): [number, ReadingResponse[] | null] => [meterId, list])
              .catch((): [number, null] => [meterId, null]),
          ),
        ),
      ),
  });

  /** The meters of the property, for replacements recorded since the report (only while open). */
  private readonly meters = resource({
    params: () => (this.open() ? { propertyId: this.request().propertyId } : undefined),
    loader: ({ params }) => this.api.invoke(listMeters, params),
  });

  constructor() {
    inject(DestroyRef).onDestroy(() => this.timers.forEach((timer) => clearTimeout(timer)));
  }

  /**
   * The two newest readings before the reported date, without the one this request created; undefined while loading
   * or when the list could not be loaded (the snapshot of the submission is shown then).
   */
  protected previous(reading: ReportedReading): ReadingResponse[] | undefined {
    const list = this.stored.hasValue() ? this.stored.value().get(reading.meterId) : undefined;
    if (!list) {
      return undefined;
    }
    return list
      .filter((r) => r.readingDate < reading.readingDate && r.portalRequestId !== this.request().id)
      .sort((a, b) => b.readingDate.localeCompare(a.readingDate))
      .slice(0, 2);
  }

  protected replacement(reading: ReportedReading): Replacement | undefined {
    const meters: MeterResponse[] = this.meters.hasValue() ? (this.meters.value() ?? []) : [];
    const meter = meters.find((m) => m.id === reading.meterId);
    if (!meter?.removedDate) {
      return undefined;
    }
    const replacedBy = meters.find((m) => m.id === meter.replacedByMeterId);
    return {
      removedDate: meter.removedDate,
      newOfficialId: replacedBy?.officialId ?? '–',
      before: reading.readingDate <= meter.removedDate,
    };
  }

  protected decision(reading: ReportedReading): ReadingDecision {
    return (
      this.decisions().get(reading.meterId) ?? {
        // A meter replaced before the reading date cannot take the reading: it starts unticked.
        approve: this.replacement(reading)?.before !== false,
        value: '',
        note: '',
      }
    );
  }

  protected change(reading: ReportedReading, change: Partial<ReadingDecision>): void {
    const next = new Map(this.decisions());
    next.set(reading.meterId, { ...this.decision(reading), ...change });
    this.decisions.set(next);
    if (change.value !== undefined) {
      this.scheduleCheck(reading);
    }
  }

  /** The check of the corrected value as it is typed now; undefined if there is none (yet). */
  protected correctionCheck(reading: ReportedReading): MeterReadingCheckResponse | undefined {
    const value = this.corrected(reading);
    const check = this.checks().get(reading.meterId);
    return value && check?.value === value ? check.result : undefined;
  }

  protected enlarge(reading: ReportedReading): void {
    const documentId = reading.photoDocumentId;
    if (!documentId) {
      return;
    }
    const request = this.request();
    this.dialog.open<MeterPhotoDialog, MeterPhotoData>(MeterPhotoDialog, {
      ...dialogSize('l'),
      data: {
        requestId: request.id,
        documentId,
        attachment: request.attachments.some((a) => a.id === documentId),
        title: `${this.transloco.translate('meters.types.' + reading.type)} · ${reading.officialId}`,
      },
    });
  }

  /**
   * The approved meters whose corrected value has an unusual consumption, checked now where the last check is
   * missing or outdated. A failed check counts as usual; the server refuses an unusual value without confirmation.
   */
  async unusualCorrections(): Promise<UnusualCorrection[]> {
    const unusual: UnusualCorrection[] = [];
    for (const reading of this.readings()) {
      const value = this.corrected(reading);
      if (!value || !this.decision(reading).approve) {
        continue;
      }
      const result = this.correctionCheck(reading) ?? (await this.check(reading, value));
      if (
        result &&
        result.errors.length === 0 &&
        (result.level === 'HIGH' || result.level === 'LOW')
      ) {
        unusual.push({
          meterId: reading.meterId,
          officialId: reading.officialId,
          factor: result.factor ?? 0,
        });
      }
    }
    return unusual;
  }

  /**
   * The decision data for the request: per meter approved or not, a corrected value with its note; `confirmed` for
   * the meters whose unusual corrected value the user confirmed.
   */
  decisionData(confirmed: ReadonlySet<number> = new Set()): {
    readings: {
      meterId: number;
      approve: boolean;
      value?: string;
      note?: string;
      confirmed?: boolean;
    }[];
  } {
    return {
      readings: this.readings().map((r) => {
        const d = this.decision(r);
        const value = d.value.trim().replace(',', '.');
        return {
          meterId: r.meterId,
          approve: d.approve,
          ...(value ? { value } : {}),
          ...(d.note.trim() ? { note: d.note.trim() } : {}),
          ...(confirmed.has(r.meterId) ? { confirmed: true } : {}),
        };
      }),
    };
  }

  /** The corrected value as a number string if it is valid and differs from the reported one. */
  private corrected(reading: ReportedReading): string | undefined {
    const value = this.decision(reading).value.trim().replace(',', '.');
    return NUMBER.test(value) && Number(value) !== Number(reading.value) ? value : undefined;
  }

  private scheduleCheck(reading: ReportedReading): void {
    clearTimeout(this.timers.get(reading.meterId));
    this.timers.set(
      reading.meterId,
      setTimeout(() => {
        const value = this.corrected(reading);
        if (value) {
          void this.check(reading, value);
        }
      }, CHECK_DELAY_MS),
    );
  }

  private async check(
    reading: ReportedReading,
    value: string,
  ): Promise<MeterReadingCheckResponse | undefined> {
    try {
      const result = await this.api.invoke(checkMeterReading, {
        meterId: reading.meterId,
        body: { readingDate: reading.readingDate, value: Number(value) },
      });
      const next = new Map(this.checks());
      next.set(reading.meterId, { value, result });
      this.checks.set(next);
      return result;
    } catch {
      return undefined;
    }
  }
}
