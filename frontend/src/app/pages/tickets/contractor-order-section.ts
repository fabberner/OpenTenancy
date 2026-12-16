import { Clipboard } from '@angular/cdk/clipboard';
import { TextFieldModule } from '@angular/cdk/text-field';
import {
  ChangeDetectionStrategy,
  Component,
  inject,
  input,
  output,
  resource,
  signal,
} from '@angular/core';
import { FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import {
  Api,
  ContractorOrderResponse,
  TicketResponse,
  confirmContractorSlot,
  getContractorOrder,
  sendContractorLink,
  setTicketContactRelease,
  writeToContractor,
} from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { HelpLink } from '../../help/help-link';
import { formatInstant } from '../documents/document-files';
import { Notify } from '../../core/notify';
import { SectionHeader } from '../../core/layout/section-header';
import { Status } from '../../core/status/status';
import { EmptyState } from '../../core/layout/empty-state';

/**
 * The contractor link of an ordered ticket (requirement 184, decisions 527–530): send or renew it, the contractor's
 * answer, the dates proposed (confirm one), messages in both directions and the release of the reporter's contact.
 */
@Component({
  selector: 'ot-contractor-order-section',
  imports: [
    EmptyState,
    Status,
    SectionHeader,
    HelpLink,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSlideToggleModule,
    MatTooltipModule,
    ReactiveFormsModule,
    TextFieldModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styles: `
    .hint {
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
    }
    .declined {
      color: var(--mat-sys-error);
    }
    ul {
      list-style: none;
      padding: 0;
      margin: var(--ot-space-2) 0;
    }
    .slots li {
      display: flex;
      align-items: center;
      gap: var(--ot-space-2);
      flex-wrap: wrap;
      padding: var(--ot-space-1) 0;
    }
    .messages li {
      padding: 6px 10px;
      margin: var(--ot-space-1) 0;
      border-radius: 8px;
      background: var(--mat-sys-surface-container);
      max-width: 40rem;
    }
    .messages li.own {
      margin-left: auto;
      background: var(--mat-sys-secondary-container);
    }
    .write {
      display: flex;
      gap: var(--ot-space-2);
      align-items: flex-start;
      flex-wrap: wrap;
    }
    .write mat-form-field {
      flex: 1 1 16rem;
    }
  `,
  template: `
    <ng-container *transloco="let t; read: 'contractorOrder'">
      <section class="card" data-testid="contractor-order">
        <ot-section-header>
          <h2>{{ t('title') }}</h2>
          <ot-help-link chapter="tickets" anchor="contractor-link" />
          @if (canEdit()) {
            <button
              matButton="tonal"
              type="button"
              data-testid="contractor-send-link"
              [disabled]="busy()"
              (click)="send()"
            >
              <mat-icon>send</mat-icon>{{ t(order.value() ? 'renew' : 'send') }}
            </button>
          }
        </ot-section-header>
        @if (order.value(); as o) {
          <p>
            <ot-status
              [value]="o.status"
              [hint]="t('statusHints.' + o.status)"
              domain="contractorOrder"
              data-testid="contractor-order-status"
              >{{ t('statuses.' + o.status, { name: o.contactName }) }}</ot-status
            >
            <span class="hint"> · {{ t('sentAt', { date: date(o.sentAt) }) }}</span>
          </p>
          @if (o.declineReason) {
            <p class="declined" data-testid="contractor-decline-reason">
              {{ t('declineReason', { reason: o.declineReason }) }}
            </p>
          }
          @if (o.link) {
            <p class="hint">
              <button
                matButton
                type="button"
                data-testid="contractor-copy-link"
                (click)="copy(o.link)"
              >
                <mat-icon>content_copy</mat-icon>{{ t('copy') }}
              </button>
              {{ t('linkHint') }}
            </p>
          }
          <mat-slide-toggle
            [checked]="o.contactRelease"
            [disabled]="!canEdit() || busy()"
            data-testid="contractor-contact-release"
            (change)="release($event.checked)"
          >
            {{ t('release') }}
          </mat-slide-toggle>
          <p class="hint">{{ t(o.contactConsent ? 'consentGiven' : 'consentMissing') }}</p>

          @if (o.slots.length) {
            <h3>{{ t('slots') }}</h3>
            <ul class="slots" data-testid="contractor-slots">
              @for (s of o.slots; track s.id) {
                <li [attr.data-testid]="'contractor-slot-' + s.id">
                  <span>{{ date(s.startsAt) }} – {{ time(s.endsAt) }}</span>
                  @if (s.confirmed) {
                    <strong>{{ t('confirmed') }}</strong>
                  } @else if (canEdit()) {
                    <button
                      matButton="outlined"
                      type="button"
                      [disabled]="busy()"
                      [attr.data-testid]="'contractor-confirm-' + s.id"
                      (click)="confirm(o, s.id)"
                    >
                      {{ t('confirm') }}
                    </button>
                  }
                </li>
              }
            </ul>
          }

          <h3>{{ t('messages') }}</h3>
          @if (o.messages.length === 0) {
            <ot-empty-state [text]="t('noMessages')" />
          }
          <ul class="messages" data-testid="contractor-messages">
            @for (m of o.messages; track $index) {
              <li [class.own]="!m.fromContractor">
                <div>{{ m.text }}</div>
                <div class="hint">
                  {{ m.fromContractor ? o.contactName : t('management') }} · {{ date(m.at) }}
                </div>
              </li>
            }
          </ul>
          @if (canEdit()) {
            <div class="write">
              <mat-form-field subscriptSizing="dynamic">
                <mat-label>{{ t('message') }}</mat-label>
                <textarea
                  matInput
                  cdkTextareaAutosize
                  cdkAutosizeMinRows="1"
                  [formControl]="text"
                  data-testid="contractor-message"
                ></textarea>
              </mat-form-field>
              <button
                matButton="tonal"
                type="button"
                data-testid="contractor-message-send"
                [disabled]="busy() || text.invalid"
                (click)="write()"
              >
                {{ t('write') }}
              </button>
            </div>
          }
        } @else if (order.hasValue()) {
          <ot-empty-state [text]="t('none')" />
        }
      </section>
    </ng-container>
  `,
})
export class ContractorOrderSection {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly notify = inject(Notify);
  private readonly transloco = inject(TranslocoService);
  private readonly clipboard = inject(Clipboard);

  readonly ticket = input.required<TicketResponse>();
  readonly canEdit = input(false);
  /** The history changed (link sent, date confirmed, message). */
  readonly changed = output<void>();

  protected readonly busy = signal(false);
  protected readonly text = new FormControl('', {
    nonNullable: true,
    validators: [Validators.required, Validators.maxLength(2000)],
  });

  protected readonly order = resource({
    params: () => ({ id: this.ticket().id, version: this.ticket().version }),
    loader: async ({ params }) =>
      ((await this.api.invoke(getContractorOrder, { id: params.id })) ??
        null) as ContractorOrderResponse | null,
  });

  protected date(value: string): string {
    return formatInstant(value, this.transloco.getActiveLang());
  }

  protected time(value: string): string {
    return new Intl.DateTimeFormat(this.transloco.getActiveLang(), {
      hour: '2-digit',
      minute: '2-digit',
      timeZone: 'Europe/Berlin',
    }).format(new Date(value));
  }

  protected async send(): Promise<void> {
    await this.run(async () => {
      const order = await this.api.invoke(sendContractorLink, { id: this.ticket().id });
      this.order.set(order);
      this.notify.error(
        this.transloco.translate(
          order.emailSent ? 'contractorOrder.sent' : 'contractorOrder.notSent',
          { name: order.contactName },
        ),
      );
    });
  }

  protected copy(link: string): void {
    this.clipboard.copy(link);
    this.notify.confirm(this.transloco.translate('contractorOrder.copied'));
  }

  protected async confirm(order: ContractorOrderResponse, slotId: number): Promise<void> {
    await this.run(async () => {
      this.order.set(await this.api.invoke(confirmContractorSlot, { id: order.id, slotId }));
    });
  }

  protected async write(): Promise<void> {
    await this.run(async () => {
      this.order.set(
        await this.api.invoke(writeToContractor, {
          id: this.ticket().id,
          body: { text: this.text.value.trim() },
        }),
      );
      this.text.reset();
    });
  }

  protected async release(release: boolean): Promise<void> {
    await this.run(async () => {
      await this.api.invoke(setTicketContactRelease, {
        id: this.ticket().id,
        body: { release },
      });
      this.order.reload();
    });
  }

  private async run(work: () => Promise<void>): Promise<void> {
    this.busy.set(true);
    try {
      await work();
      this.changed.emit();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.order.reload());
    } finally {
      this.busy.set(false);
    }
  }
}
