import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { TranslocoDirective } from '@jsverse/transloco';

import { Avatar } from '../avatar/avatar';
import { formatDateTime } from '../format';

/** One message of a request, as the staff and the portal API return it. */
export interface ThreadMessage {
  readonly id: number;
  readonly text: string;
  readonly fromRequester: boolean;
  readonly authorName?: string | null;
  readonly authorUserId?: number | null;
  readonly createdAt: string;
  readonly internal?: boolean;
  readonly question?: boolean;
}

/**
 * The messages of a request in bubbles (requirement 135): the same in the staff app and in the portal, only the side
 * differs – the reader's own messages are on the right. Internal notes and questions are marked for staff.
 */
@Component({
  selector: 'ot-message-thread',
  imports: [Avatar, TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ul class="messages" *transloco="let t; currentLang as lang">
      @for (m of messages(); track m.id) {
        <li
          class="message"
          [class.own]="perspective() === 'portal' ? m.fromRequester : !m.fromRequester"
          [class.from-requester]="m.fromRequester"
          [class.internal]="m.internal"
          [attr.data-testid]="testIdPrefix() + m.id"
        >
          <div class="meta">
            @if (perspective() === 'staff') {
              @if (m.fromRequester) {
                <ot-avatar [contactId]="contactId()" [name]="m.authorName ?? null" [size]="24" />
              } @else if (m.authorUserId) {
                <ot-avatar [userId]="m.authorUserId" [name]="m.authorName ?? null" [size]="24" />
              }
            }
            {{
              m.fromRequester
                ? (m.authorName ?? '–')
                : perspective() === 'portal'
                  ? t('portal.requests.management')
                  : (m.authorName ?? t('requests.management'))
            }}
            · {{ formatDateTime(m.createdAt, lang) }}
            @if (m.internal) {
              · {{ t('requests.internalNote') }}
            }
            @if (m.question && perspective() === 'staff') {
              · {{ t('requests.questionMark') }}
            }
          </div>
          <div class="text">{{ m.text }}</div>
        </li>
      }
    </ul>
  `,
  styles: `
    .messages {
      list-style: none;
      padding: 0;
      margin: 0 0 var(--ot-space-4);
      display: flex;
      flex-direction: column;
      gap: var(--ot-space-3);
    }
    .message {
      max-width: min(40rem, 85%);
      padding: var(--ot-space-2) var(--ot-space-3);
      border-radius: 12px 12px 12px 4px;
      background: var(--mat-sys-surface-container-high);
      align-self: flex-start;
    }
    .message.own {
      align-self: flex-end;
      border-radius: 12px 12px 4px 12px;
      background: var(--mat-sys-secondary-container);
      color: var(--mat-sys-on-secondary-container);
    }
    .message.internal {
      border-inline-start: 4px solid var(--mat-sys-tertiary);
    }
    .meta {
      display: flex;
      align-items: center;
      flex-wrap: wrap;
      gap: var(--ot-space-1) 6px;
      font: var(--mat-sys-label-medium);
      opacity: 0.85;
      margin-bottom: var(--ot-space-1);
    }
    .text {
      white-space: pre-wrap;
      overflow-wrap: anywhere;
    }
  `,
})
export class MessageThread {
  readonly messages = input.required<readonly ThreadMessage[]>();
  /** Who reads: staff see the management's messages as their own, the portal the requester's. */
  readonly perspective = input.required<'staff' | 'portal'>();
  /** The requester's contact (avatar for staff). */
  readonly contactId = input<number | null>(null);
  readonly testIdPrefix = input('request-message-');

  protected readonly formatDateTime = formatDateTime;
}
