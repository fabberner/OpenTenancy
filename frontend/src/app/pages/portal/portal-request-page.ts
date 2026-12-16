import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  resource,
  signal,
} from '@angular/core';
import { FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { MessageThread } from '../../core/conversation/message-thread';
import { PageHeader } from '../../core/layout/page-header';

import {
  Api,
  AttachmentResponse,
  PortalRequestResponse,
  downloadPortalRequestAttachment,
  getPortalRequest,
  replyPortalRequest,
  withdrawPortalRequest,
} from '../../api';
import { saveFile } from '../../core/files/save-file';
import { formatDateTime } from '../../core/format';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { notBlank } from '../../core/forms/validation-messages';
import { HelpLink } from '../../help/help-link';
import { SessionService } from '../../core/auth/session.service';
import { RequestDetails } from '../requests/request-details';
import { isOpen, requestText } from '../requests/requests';
import { Status } from '../../core/status/status';
import { Notice } from '../../core/layout/notice';
import { EmptyState } from '../../core/layout/empty-state';

/** One request in the portal (requirement 059): status, the data sent, the answer and the messages. */
@Component({
  selector: 'ot-portal-request-page',
  imports: [
    EmptyState,
    Notice,
    Status,
    MessageThread,
    PageHeader,
    HelpLink,
    MatButtonModule,
    MatCardModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatProgressBarModule,
    ReactiveFormsModule,
    RequestDetails,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <ot-page-header [crumbs]="[{ label: t('portal.nav.requests'), link: '/portal/requests' }]" />
      @if (request.isLoading() || busy()) {
        <mat-progress-bar mode="indeterminate" />
      }
      @if (request.error()) {
        <ot-notice tone="error" role="alert">{{ t('portal.loadFailed') }}</ot-notice>
      }
      @if (request.hasValue()) {
        @let r = request.value();
        <div class="ot-title">
          <h1 data-testid="portal-request-title">{{ t('requests.types.' + r.type) }}</h1>
          @if (helpChapter() === 'portal-owner') {
            <ot-help-link chapter="portal-owner" anchor="requests" />
          } @else {
            <ot-help-link chapter="portal-tenant" anchor="requests" />
          }
        </div>
        <p>
          <ot-status
            [value]="r.status"
            [hint]="t('portal.requests.statusHints.' + r.status)"
            data-testid="portal-request-status"
          >
            {{ t('portal.requests.statuses.' + r.status) }}
          </ot-status>
        </p>
        @if (r.status === 'WAITING_FOR_REQUESTER') {
          <p class="waiting" role="status">{{ t('portal.requests.waitingHint') }}</p>
        }
        @if (r.answer) {
          <mat-card appearance="outlined" class="card" data-testid="portal-request-answer">
            <mat-card-header>
              <mat-card-title>{{ t('portal.requests.answer') }}</mat-card-title>
            </mat-card-header>
            <mat-card-content class="text">{{ r.answer }}</mat-card-content>
          </mat-card>
        }
        <mat-card appearance="outlined" class="card">
          <mat-card-content>
            <p class="hint">
              {{ t('portal.requests.sentOn', { date: dateTime(r.submittedAt) }) }}
              @if (r.propertyName) {
                · {{ r.propertyName }}
              }
              @if (r.unitName) {
                · {{ r.unitName }}
              }
            </p>
            @if (r.type === 'OTHER') {
              <p class="text" data-testid="portal-request-text">{{ text(r) }}</p>
            } @else if (r.type !== 'METER_READING') {
              <ot-request-details [type]="r.type" [payload]="r.payload" [portal]="true" />
            }
            @if (r.attachments.length > 0) {
              <ul class="attachments">
                @for (a of r.attachments; track a.id) {
                  <li>
                    <mat-icon inline>attach_file</mat-icon>
                    <a href="#" (click)="$event.preventDefault(); download(r, a)">{{
                      a.fileName
                    }}</a>
                  </li>
                }
              </ul>
            }
          </mat-card-content>
        </mat-card>

        <h2>{{ t('portal.requests.messages') }}</h2>
        @if (r.messages.length === 0) {
          <ot-empty-state [text]="t('portal.requests.noMessages')" />
        }
        <!-- Requirement 135: the same bubbles as in the staff app. -->
        <ot-message-thread
          [messages]="r.messages"
          perspective="portal"
          testIdPrefix="portal-request-message-"
        />
        @if (open()) {
          <mat-form-field class="full">
            <mat-label>{{ t('portal.requests.reply') }}</mat-label>
            <textarea
              matInput
              rows="3"
              maxlength="4000"
              [formControl]="reply"
              data-testid="portal-request-reply"
            ></textarea>
          </mat-form-field>
          <div class="actions">
            <button
              matButton="filled"
              type="button"
              [disabled]="busy()"
              data-testid="portal-request-reply-send"
              (click)="send(r)"
            >
              {{ t('portal.requests.sendReply') }}
            </button>
            @if (r.mine) {
              <button
                matButton
                type="button"
                [disabled]="busy()"
                data-testid="portal-request-withdraw"
                (click)="withdraw(r)"
              >
                {{ t('portal.requests.withdraw') }}
              </button>
            }
          </div>
        }
      }
    </ng-container>
  `,
  styles: `
    .card {
      margin: var(--ot-space-3) 0;
    }
    .text {
      white-space: pre-wrap;
    }
    .waiting {
      padding: var(--ot-space-2) var(--ot-space-3);
      border-radius: var(--mat-sys-corner-small);
      background: var(--mat-sys-tertiary-container);
      color: var(--mat-sys-on-tertiary-container);
    }
    .hint,
    .attachments {
      list-style: none;
      padding: 0;
    }
    .full {
      width: 100%;
    }
    .actions {
      display: flex;
      gap: var(--ot-space-2);
      flex-wrap: wrap;
    }
  `,
})
export class PortalRequestPage {
  private readonly api = inject(Api);
  private readonly session = inject(SessionService);
  /** Owners without lease read the owner chapter of the portal help. */
  protected readonly helpChapter = computed(() =>
    this.session.portalRole() === 'OWNER' ? 'portal-owner' : 'portal-tenant',
  );
  private readonly transloco = inject(TranslocoService);
  private readonly feedback = inject(SaveFeedback);

  /** Route parameter, bound via withComponentInputBinding(). */
  readonly id = input.required<string>();

  protected readonly request = resource({
    params: () => ({ id: Number(this.id()) }),
    loader: ({ params }) => this.api.invoke(getPortalRequest, params),
  });
  protected readonly busy = signal(false);
  protected readonly reply = new FormControl('', {
    nonNullable: true,
    validators: [notBlank, Validators.maxLength(4000)],
  });
  protected readonly open = computed(
    () => this.request.hasValue() && isOpen(this.request.value().status),
  );

  protected text(request: PortalRequestResponse): string {
    return requestText(request.payload);
  }

  protected dateTime(value: string): string {
    return formatDateTime(value, this.transloco.getActiveLang());
  }

  protected async send(request: PortalRequestResponse): Promise<void> {
    if (this.reply.invalid) {
      this.reply.markAsTouched();
      return;
    }
    await this.run(async () => {
      this.request.set(
        await this.api.invoke(replyPortalRequest, {
          id: request.id,
          body: { text: this.reply.value.trim() },
        }),
      );
      this.reply.reset('');
    });
  }

  protected async withdraw(request: PortalRequestResponse): Promise<void> {
    await this.run(async () => {
      this.request.set(
        await this.api.invoke(withdrawPortalRequest, {
          id: request.id,
          body: { version: request.version },
        }),
      );
    });
  }

  protected async download(
    request: PortalRequestResponse,
    attachment: AttachmentResponse,
  ): Promise<void> {
    await this.run(async () => {
      const content = await this.api.invoke(downloadPortalRequestAttachment, {
        id: request.id,
        documentId: attachment.id,
      });
      saveFile(new Blob([content], { type: attachment.mimeType }), attachment.fileName);
    });
  }

  private async run(action: () => Promise<void>): Promise<void> {
    this.busy.set(true);
    try {
      await action();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.request.reload());
    } finally {
      this.busy.set(false);
    }
  }
}
