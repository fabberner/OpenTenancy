import { TextFieldModule } from '@angular/cdk/text-field';
import { ChangeDetectionStrategy, Component, inject, input, resource, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import {
  Api,
  acceptPublicOrder,
  declinePublicOrder,
  getPublicOrder,
  proposePublicOrderSlots,
  reportPublicOrderDone,
  uploadPublicOrderInvoice,
  writePublicOrderMessage,
} from '../../api';
import { formatDate, formatDateTime } from '../../core/format';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';
import { problemOf } from '../../core/forms/problem';

/** A date proposal as entered: day and times in Berlin. */
interface SlotInput {
  day: string;
  from: string;
  to: string;
}

/** Times of day offered for proposals, every half hour from 6:00 to 21:00. */
export const TIMES: readonly string[] = Array.from({ length: 31 }, (_, i) => {
  const minutes = 6 * 60 + i * 30;
  return `${String(Math.floor(minutes / 60)).padStart(2, '0')}:${String(minutes % 60).padStart(2, '0')}`;
});

/** The offset of Berlin to UTC in minutes at an instant (+60 in winter, +120 in summer). */
function berlinOffset(at: Date): number {
  const parts = new Intl.DateTimeFormat('en-US', {
    timeZone: 'Europe/Berlin',
    hourCycle: 'h23',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
  }).formatToParts(at);
  const value = (type: string) => Number(parts.find((p) => p.type === type)!.value);
  const asUtc = Date.UTC(
    value('year'),
    value('month') - 1,
    value('day'),
    value('hour'),
    value('minute'),
  );
  return (asUtc - at.getTime()) / 60_000;
}

/** "2026-12-14" and "08:30" in Berlin as UTC instant. */
export function berlinInstant(day: string, time: string): string {
  const [y, m, d] = day.slice(0, 10).split('-').map(Number);
  const [h, min] = time.split(':').map(Number);
  const guess = Date.UTC(y, m - 1, d, h, min);
  return new Date(guess - berlinOffset(new Date(guess)) * 60_000).toISOString();
}

/**
 * The page of a contractor order by its link (requirement 184, decisions 527–530): what to do where, accept or
 * decline, propose dates, write to the management, report done with photos and upload the invoice – without login.
 */
@Component({
  selector: 'ot-public-order-page',
  imports: [
    DATE_PICKER,
    FormsModule,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatProgressBarModule,
    MatSelectModule,
    TextFieldModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: '../reletting/public-pages.scss',
  styles: `
    @use 'breakpoints' as bp;
    .actions {
      display: flex;
      flex-wrap: wrap;
      gap: var(--ot-space-2);
      margin: var(--ot-space-2) 0;
    }
    .slot {
      display: grid;
      grid-template-columns: minmax(10rem, 1fr) 7rem 7rem;
      gap: 0 var(--ot-space-2);
    }
    @include bp.phone {
      .slot {
        grid-template-columns: 1fr 1fr;
      }
      .slot mat-form-field:first-child {
        grid-column: 1 / -1;
      }
    }
    .messages {
      list-style: none;
      padding: 0;
    }
    .messages li {
      padding: 6px 10px;
      margin: var(--ot-space-1) 0;
      border-radius: 8px;
      background: var(--mat-sys-surface-container);
    }
    .messages li.own {
      background: var(--mat-sys-secondary-container);
    }
    .full {
      width: 100%;
    }
    .status-chip {
      display: inline-block;
      padding: 2px 10px;
      border-radius: 12px;
      background: var(--mat-sys-secondary-container);
      color: var(--mat-sys-on-secondary-container);
      font: var(--mat-sys-label-large);
    }
  `,
  template: `
    <ng-container *transloco="let t; read: 'publicOrder'">
      <main class="public">
        @if (order.isLoading() && !order.hasValue()) {
          <mat-progress-bar mode="indeterminate" />
        } @else if (order.error() || !order.value()) {
          <section class="gone" data-testid="public-order-gone">
            <mat-icon aria-hidden="true">link_off</mat-icon>
            <h1>{{ t('gone') }}</h1>
            <p>{{ t('goneText') }}</p>
          </section>
        } @else {
          @let o = order.value()!;
          <p class="organization">{{ o.management }}</p>
          @if (!o.active) {
            <section class="gone" data-testid="public-order-inactive">
              <mat-icon aria-hidden="true">block</mat-icon>
              <h1>{{ t('inactive') }}</h1>
              <p>{{ t('inactiveText', { reference: o.reference }) }}</p>
            </section>
          } @else {
            <h1 data-testid="public-order-title">{{ o.title }}</h1>
            <p>
              <span class="status-chip" data-testid="public-order-status">{{
                t('statuses.' + o.status)
              }}</span>
              · {{ o.reference }}
            </p>
            @if (message()) {
              <p class="card" role="status" data-testid="public-order-message">
                {{ t('messages.' + message()) }}
              </p>
            }
            <section class="card">
              <dl class="facts">
                <dt>{{ t('address') }}</dt>
                <dd data-testid="public-order-address">
                  {{ o.address }}
                  @if (o.unitName) {
                    · {{ o.unitName }}
                  }
                </dd>
                @if (o.reportedAt) {
                  <dt>{{ t('reportedAt') }}</dt>
                  <dd>{{ date(o.reportedAt) }}</dd>
                }
                @if (o.costLimit !== undefined && o.costLimit !== null) {
                  <dt>{{ t('costLimit') }}</dt>
                  <dd>{{ money(o.costLimit) }}</dd>
                }
                @if (o.note) {
                  <dt>{{ t('note') }}</dt>
                  <dd>{{ o.note }}</dd>
                }
                <dt>{{ t('contact') }}</dt>
                <dd data-testid="public-order-contact">
                  @if (o.tenantName) {
                    {{ o.tenantName }}
                    @if (o.tenantPhone) {
                      · <a [href]="'tel:' + o.tenantPhone">{{ o.tenantPhone }}</a>
                    }
                  } @else {
                    {{ t('contactManagement', { name: o.management }) }}
                    @if (o.managementEmail) {
                      · <a [href]="'mailto:' + o.managementEmail">{{ o.managementEmail }}</a>
                    }
                  }
                </dd>
              </dl>
              @if (o.description) {
                <p>{{ o.description }}</p>
              }
            </section>

            @if (o.photoIds.length) {
              <div class="gallery">
                @for (id of o.photoIds; track id) {
                  <img
                    [src]="'/api/v1/public/orders/' + token() + '/photos/' + id"
                    [alt]="t('photo')"
                    loading="lazy"
                  />
                }
              </div>
            }

            @if (o.actionsAllowed && o.status === 'SENT') {
              <section class="card" data-testid="public-order-answer">
                <h2>{{ t('answer') }}</h2>
                <div class="actions">
                  <button
                    matButton="filled"
                    type="button"
                    [disabled]="busy()"
                    data-testid="public-order-accept"
                    (click)="accept()"
                  >
                    {{ t('accept') }}
                  </button>
                  <button
                    matButton="outlined"
                    type="button"
                    [disabled]="busy()"
                    data-testid="public-order-decline-open"
                    (click)="declining.set(!declining())"
                  >
                    {{ t('decline') }}
                  </button>
                </div>
                @if (declining()) {
                  <mat-form-field class="full">
                    <mat-label>{{ t('declineReason') }}</mat-label>
                    <textarea
                      matInput
                      [(ngModel)]="reason"
                      maxlength="1000"
                      data-testid="public-order-decline-reason"
                    ></textarea>
                  </mat-form-field>
                  <button
                    matButton="filled"
                    type="button"
                    [disabled]="busy() || !reason.trim()"
                    data-testid="public-order-decline"
                    (click)="decline()"
                  >
                    {{ t('declineSend') }}
                  </button>
                }
              </section>
            }

            <section class="card" data-testid="public-order-dates">
              <h2>{{ t('dates') }}</h2>
              @if (o.slots.length) {
                <ul class="slots">
                  @for (s of o.slots; track s.id) {
                    <li>
                      {{ dateTime(s.startsAt) }} – {{ time(s.endsAt) }}
                      @if (s.confirmed) {
                        · <strong>{{ t('confirmed') }}</strong>
                      } @else {
                        · {{ t('proposed') }}
                      }
                    </li>
                  }
                </ul>
              }
              @if (o.actionsAllowed) {
                <p class="hint">{{ t('datesHint') }}</p>
                @for (slot of slots; track $index) {
                  <div class="slot">
                    <mat-form-field>
                      <mat-label>{{ t('day') }}</mat-label>
                      <input
                        matInput
                        [matDatepicker]="picker"
                        [min]="today"
                        [(ngModel)]="slot.day"
                        [attr.data-testid]="'public-order-day-' + $index"
                      />
                      <mat-datepicker-toggle matIconSuffix [for]="picker" />
                      <mat-datepicker #picker />
                    </mat-form-field>
                    <mat-form-field>
                      <mat-label>{{ t('from') }}</mat-label>
                      <mat-select
                        [(ngModel)]="slot.from"
                        [attr.data-testid]="'public-order-from-' + $index"
                      >
                        @for (time of times; track time) {
                          <mat-option [value]="time">{{ time }}</mat-option>
                        }
                      </mat-select>
                    </mat-form-field>
                    <mat-form-field>
                      <mat-label>{{ t('to') }}</mat-label>
                      <mat-select
                        [(ngModel)]="slot.to"
                        [attr.data-testid]="'public-order-to-' + $index"
                      >
                        @for (time of times; track time) {
                          <mat-option [value]="time">{{ time }}</mat-option>
                        }
                      </mat-select>
                    </mat-form-field>
                  </div>
                }
                <div class="actions">
                  @if (slots.length < 3) {
                    <button matButton type="button" (click)="slots.push(emptySlot())">
                      <mat-icon>add</mat-icon>{{ t('addDate') }}
                    </button>
                  }
                  <button
                    matButton="filled"
                    type="button"
                    [disabled]="busy()"
                    data-testid="public-order-propose"
                    (click)="propose()"
                  >
                    {{ t('propose') }}
                  </button>
                </div>
              }
            </section>

            <section class="card" data-testid="public-order-messages">
              <h2>{{ t('messagesTitle') }}</h2>
              <ul class="messages">
                @for (m of o.messages; track $index) {
                  <li [class.own]="m.fromContractor">
                    <div>{{ m.text }}</div>
                    <div class="hint">
                      {{ m.fromContractor ? t('you') : o.management }} · {{ dateTime(m.at) }}
                    </div>
                  </li>
                }
              </ul>
              @if (o.actionsAllowed) {
                <mat-form-field class="full">
                  <mat-label>{{ t('message') }}</mat-label>
                  <textarea
                    matInput
                    cdkTextareaAutosize
                    cdkAutosizeMinRows="2"
                    maxlength="2000"
                    [(ngModel)]="text"
                    data-testid="public-order-text"
                  ></textarea>
                </mat-form-field>
                <button
                  matButton="tonal"
                  type="button"
                  [disabled]="busy() || !text.trim()"
                  data-testid="public-order-send"
                  (click)="write()"
                >
                  {{ t('send') }}
                </button>
              }
            </section>

            @if (o.actionsAllowed && o.status !== 'SENT') {
              <section class="card" data-testid="public-order-done">
                <h2>{{ t('done') }}</h2>
                <p class="hint">{{ t('doneHint') }}</p>
                <mat-form-field class="full">
                  <mat-label>{{ t('doneNote') }}</mat-label>
                  <textarea
                    matInput
                    maxlength="2000"
                    [(ngModel)]="note"
                    data-testid="public-order-done-note"
                  ></textarea>
                </mat-form-field>
                <input
                  #photoInput
                  type="file"
                  hidden
                  multiple
                  accept="image/jpeg,image/png,image/webp"
                  data-testid="public-order-photos"
                  (change)="choosePhotos(photoInput)"
                />
                <div class="actions">
                  <button matButton="outlined" type="button" (click)="photoInput.click()">
                    <mat-icon>photo_camera</mat-icon>{{ t('photos', { count: photos().length }) }}
                  </button>
                  <button
                    matButton="filled"
                    type="button"
                    [disabled]="busy()"
                    data-testid="public-order-report-done"
                    (click)="reportDone()"
                  >
                    {{ t('reportDone') }}
                  </button>
                </div>
              </section>
            }

            @if (o.actionsAllowed && o.status !== 'SENT') {
              <section class="card" data-testid="public-order-invoice">
                <h2>{{ t('invoice') }}</h2>
                <p class="hint">{{ t('invoiceHint') }}</p>
                <input
                  #invoiceInput
                  type="file"
                  hidden
                  accept=".pdf,.xml,application/pdf,application/xml"
                  data-testid="public-order-invoice-file"
                  (change)="uploadInvoice(invoiceInput)"
                />
                <button
                  matButton="outlined"
                  type="button"
                  [disabled]="busy()"
                  (click)="invoiceInput.click()"
                >
                  <mat-icon>upload_file</mat-icon>{{ t('uploadInvoice') }}
                </button>
              </section>
            }
            <p class="privacy">{{ t('privacy') }}</p>
          }
        }
      </main>
    </ng-container>
  `,
})
export class PublicOrderPage {
  private readonly api = inject(Api);
  private readonly transloco = inject(TranslocoService);
  private readonly language = toSignal(this.transloco.langChanges$, {
    initialValue: this.transloco.getActiveLang(),
  });

  readonly token = input.required<string>();

  protected readonly times = TIMES;
  protected readonly today = new Date().toISOString().slice(0, 10);
  protected readonly order = resource({
    params: () => ({ token: this.token() }),
    loader: ({ params }) => this.api.invoke(getPublicOrder, params),
  });
  protected readonly busy = signal(false);
  protected readonly message = signal<string | null>(null);
  protected readonly declining = signal(false);
  protected readonly photos = signal<File[]>([]);
  protected reason = '';
  protected text = '';
  protected note = '';
  protected slots: SlotInput[] = [this.emptySlot()];

  protected emptySlot(): SlotInput {
    return { day: '', from: '08:00', to: '10:00' };
  }

  protected date(value: string): string {
    return formatDate(value, this.language());
  }

  protected dateTime(value: string): string {
    return formatDateTime(value, this.language());
  }

  protected time(value: string): string {
    return new Intl.DateTimeFormat(this.language(), {
      hour: '2-digit',
      minute: '2-digit',
      timeZone: 'Europe/Berlin',
    }).format(new Date(value));
  }

  protected money(value: number): string {
    return new Intl.NumberFormat(this.language(), { style: 'currency', currency: 'EUR' }).format(
      value,
    );
  }

  protected async accept(): Promise<void> {
    await this.run('accepted', () => this.api.invoke(acceptPublicOrder, { token: this.token() }));
  }

  protected async decline(): Promise<void> {
    await this.run('declined', () =>
      this.api.invoke(declinePublicOrder, {
        token: this.token(),
        body: { reason: this.reason.trim() },
      }),
    );
    this.declining.set(false);
  }

  protected async propose(): Promise<void> {
    const chosen = this.slots.filter((s) => s.day && s.from && s.to);
    if (chosen.length === 0) {
      this.message.set('invalid');
      return;
    }
    await this.run('proposed', () =>
      this.api.invoke(proposePublicOrderSlots, {
        token: this.token(),
        body: {
          slots: chosen.map((s) => ({
            startsAt: berlinInstant(s.day, s.from),
            endsAt: berlinInstant(s.day, s.to),
          })),
        },
      }),
    );
    this.slots = [this.emptySlot()];
  }

  protected async write(): Promise<void> {
    await this.run('sent', () =>
      this.api.invoke(writePublicOrderMessage, {
        token: this.token(),
        body: { text: this.text.trim() },
      }),
    );
    this.text = '';
  }

  protected choosePhotos(input: HTMLInputElement): void {
    this.photos.set(Array.from(input.files ?? []).slice(0, 10));
    input.value = '';
  }

  protected async reportDone(): Promise<void> {
    await this.run('done', () =>
      this.api.invoke(reportPublicOrderDone, {
        token: this.token(),
        body: {
          ...(this.note.trim() ? { note: this.note.trim() } : {}),
          photos: this.photos(),
        },
      }),
    );
    this.photos.set([]);
    this.note = '';
  }

  protected async uploadInvoice(input: HTMLInputElement): Promise<void> {
    const file = input.files?.[0];
    input.value = '';
    if (!file) {
      return;
    }
    await this.run('invoice', () =>
      this.api.invoke(uploadPublicOrderInvoice, { token: this.token(), body: { file } }),
    );
  }

  private async run(done: string, action: () => Promise<unknown>): Promise<void> {
    this.busy.set(true);
    this.message.set(null);
    try {
      await action();
      this.message.set(done);
      this.order.reload();
    } catch (error) {
      const problem = problemOf(error);
      this.message.set(
        problem?.code === 'CONTRACTOR_ORDER_CLOSED'
          ? 'closed'
          : problem?.status === 400
            ? 'invalid'
            : problem?.status === 429
              ? 'tooMany'
              : 'failed',
      );
    } finally {
      this.busy.set(false);
    }
  }
}
