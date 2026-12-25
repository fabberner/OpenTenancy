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
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatMenuModule } from '@angular/material/menu';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';

import {
  Api,
  MailboxResponse,
  MessageResponse,
  downloadMailboxAttachment,
  downloadMailboxMessage,
  markMailboxMessageTakenOver,
  getMailboxMessage,
  moveMailboxMessage,
  listMailboxFolders,
  listMailboxMessages,
  listMailboxes,
  setMailboxMessageSeen,
  listCostTypes,
  listProperties,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { saveFile } from '../../core/files/save-file';
import { problemOf } from '../../core/forms/problem';
import { formatDateTime } from '../../core/format';
import { HelpLink } from '../../help/help-link';
import { MailboxDialog, MailboxDialogData, MailboxDialogResult } from './mailbox-dialog';
import {
  NoteDialog,
  NoteDialogData,
  NoteDialogResult,
  NoteSequenceResult,
} from '../communication/note-dialog';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { openSendEmail } from './send-email-dialog';
import { ActivatedRoute, Router } from '@angular/router';
import { AreaTabs } from '../../core/layout/area-tabs';
import { PaginatorVisibility } from '../../core/list/paginator-visibility';
import { Notify } from '../../core/notify';
import { dialogSize } from '../../core/dialog/dialog-size';
import { Notice } from '../../core/layout/notice';
import { EmptyState } from '../../core/layout/empty-state';
import { PageHeader } from '../../core/layout/page-header';
import { Truncated } from '../../core/layout/truncated';

const PAGE_SIZE = 25;
/** At most this many emails are selected at once (requirement 218). */
export const MAX_SELECTION = 20;

/** "Fwd: " before the subject, unless it already starts with a forward prefix (requirement 218). */
export function forwardSubject(subject: string, prefix: string): string {
  return /^(fwd?|wg):/i.test(subject.trim()) ? subject : prefix + subject;
}

/**
 * The inbox (requirement 158, decision 415): the mailboxes of the user and the shared ones of the organization, their
 * folders and messages, read live from the server. A message shows as text with its attachments.
 */
@Component({
  selector: 'ot-inbox-page',
  imports: [
    Truncated,
    PageHeader,
    EmptyState,
    Notice,
    PaginatorVisibility,
    AreaTabs,
    HelpLink,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatIconModule,
    MatMenuModule,
    MatPaginatorModule,
    MatProgressBarModule,
    MatSelectModule,
    MatTooltipModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; read: 'mail.inbox'">
      <!-- Decision 541: the pages of the menu entry as tabs. -->
      <ot-area-tabs area="communication" />
      <ot-page-header>
        <div class="ot-title">
          <h1>{{ t('title') }}</h1>
          <ot-help-link chapter="email" anchor="inbox" />
        </div>
        <ng-container ngProjectAs="[pageHeaderActions]">
          <button matButton type="button" data-testid="mailbox-connect" (click)="connect()">
            <mat-icon>add_link</mat-icon>{{ t('connect') }}
          </button>
        </ng-container>
      </ot-page-header>

      @if (mailboxes.hasValue() && mailboxes.value().length === 0) {
        <section class="empty" data-testid="inbox-empty">
          <mat-icon>mail</mat-icon>
          <ot-empty-state [text]="t('empty')" />
          <button matButton="filled" type="button" (click)="connect()">{{ t('connect') }}</button>
        </section>
      } @else if (mailboxes.hasValue()) {
        <div class="toolbar">
          <mat-form-field subscriptSizing="dynamic">
            <mat-label>{{ t('mailbox') }}</mat-label>
            <mat-select
              [value]="mailboxId()"
              (valueChange)="chooseMailbox($event)"
              data-testid="inbox-mailbox"
            >
              @for (m of mailboxes.value(); track m.id) {
                <mat-option [value]="m.id">
                  {{ m.displayName || m.address }}
                  @if (m.shared) {
                    · {{ t('shared') }}
                  }
                </mat-option>
              }
            </mat-select>
          </mat-form-field>
          <mat-form-field subscriptSizing="dynamic">
            <mat-label>{{ t('folder') }}</mat-label>
            <mat-select
              [value]="folder()"
              (valueChange)="chooseFolder($event)"
              data-testid="inbox-folder"
            >
              @for (f of folders.hasValue() ? folders.value() : []; track f) {
                <mat-option [value]="f">{{ f === 'INBOX' ? t('inbox') : f }}</mat-option>
              }
            </mat-select>
          </mat-form-field>
          <!-- The search field of the lists (requirement 121); searches the mailbox on Enter. -->
          <label class="search ot-search">
            <mat-icon aria-hidden="true">search</mat-icon>
            <input
              type="search"
              [placeholder]="t('search')"
              [attr.aria-label]="t('search')"
              [value]="search()"
              (change)="setSearch($any($event.target).value)"
              data-testid="inbox-search"
            />
          </label>
          @if (current(); as m) {
            @if (m.manageable) {
              <button
                matIconButton
                type="button"
                [matTooltip]="t('settings')"
                [attr.aria-label]="t('settings')"
                data-testid="inbox-mailbox-settings"
                (click)="edit(m)"
              >
                <mat-icon>settings</mat-icon>
              </button>
            }
          }
        </div>
        @if (messages.isLoading() || message.isLoading()) {
          <mat-progress-bar mode="indeterminate" />
        }
        @if (problem(); as code) {
          <ot-notice tone="warning" role="alert" data-testid="inbox-problem">
            @if (code === 'MAIL_AUTHENTICATION' && current()?.authKind !== 'PASSWORD') {
              {{ t('problems.OAUTH_EXPIRED') }}
            } @else {
              {{ t('problems.' + code) }}
            }
            @if (current()?.manageable) {
              <button matButton type="button" (click)="edit(current()!)">
                {{ t('settings') }}
              </button>
            }
          </ot-notice>
        }
        @if (selection().length > 0) {
          <!-- Requirement 218: several emails at once. -->
          <div class="selection" data-testid="inbox-selection">
            <span>{{ t('selected', { count: selection().length }) }}</span>
            @if (mayTakeOver()) {
              <button
                matButton="filled"
                type="button"
                data-testid="inbox-take-over-selected"
                [disabled]="busy()"
                (click)="takeOverSelected()"
              >
                <mat-icon>move_to_inbox</mat-icon
                >{{ t('takeOverSelected', { count: selection().length }) }}
              </button>
            }
            @if (otherFolders().length > 0) {
              <button
                matButton
                type="button"
                data-testid="inbox-move-selected"
                [disabled]="busy()"
                [matMenuTriggerFor]="moveSelectedMenu"
              >
                <mat-icon>drive_file_move</mat-icon
                >{{ t('moveSelected', { count: selection().length }) }}
              </button>
              <mat-menu #moveSelectedMenu="matMenu">
                @for (f of otherFolders(); track f) {
                  <button
                    mat-menu-item
                    type="button"
                    [attr.data-testid]="'inbox-move-selected-' + f"
                    (click)="moveSelected(f)"
                  >
                    {{ f === 'INBOX' ? t('inbox') : f }}
                  </button>
                }
              </mat-menu>
            }
            <button
              matButton
              type="button"
              data-testid="inbox-clear-selection"
              (click)="selection.set([])"
            >
              {{ t('clearSelection') }}
            </button>
          </div>
        }
        <div class="panes">
          <section class="list" data-testid="inbox-messages">
            @if (messages.hasValue()) {
              @for (m of messages.value().items; track m.uid) {
                <div class="row" [class.selected]="m.uid === selectedUid()">
                  <mat-checkbox
                    class="pick"
                    [checked]="isSelected(m.uid)"
                    [disabled]="!isSelected(m.uid) && selection().length >= maxSelection"
                    disabledInteractive
                    [matTooltip]="
                      !isSelected(m.uid) && selection().length >= maxSelection
                        ? t('maxSelected', { max: maxSelection })
                        : ''
                    "
                    [attr.data-testid]="'inbox-select-' + m.uid"
                    [aria-label]="t('select', { subject: m.subject || t('noSubject') })"
                    (change)="toggle(m.uid, $event.checked)"
                  />
                  <button
                    type="button"
                    class="message"
                    [class.unread]="!m.seen"
                    [attr.data-testid]="'inbox-message-' + m.uid"
                    (click)="open(m.uid)"
                  >
                    <span class="from" otTruncated>{{ m.from || m.fromAddress }}</span>
                    <span class="date">{{ date(m.date) }}</span>
                    <span class="subject" otTruncated>
                      @if (m.takenOver) {
                        <mat-icon class="clip" [attr.aria-label]="t('takenOver')"
                          >inventory_2</mat-icon
                        >
                      }
                      @if (m.attachments) {
                        <mat-icon class="clip">attach_file</mat-icon>
                      }
                      {{ m.subject || t('noSubject') }}
                    </span>
                  </button>
                </div>
              } @empty {
                <ot-empty-state [text]="t('noMessages')" />
              }
              <mat-paginator
                [length]="messages.value().totalItems"
                [pageIndex]="page()"
                [pageSize]="pageSize"
                [hidePageSize]="true"
                (page)="onPage($event)"
              />
            }
          </section>
          <section class="reader" data-testid="inbox-reader">
            @if (message.hasValue() && message.value(); as msg) {
              <h2 data-testid="inbox-subject">{{ msg.subject || t('noSubject') }}</h2>
              <dl class="facts">
                <dt>{{ t('from') }}</dt>
                <dd>{{ msg.from }} &lt;{{ msg.fromAddress }}&gt;</dd>
                <dt>{{ t('to') }}</dt>
                <dd>{{ msg.to.join(', ') }}</dd>
                @if (msg.cc.length) {
                  <dt>{{ t('cc') }}</dt>
                  <dd>{{ msg.cc.join(', ') }}</dd>
                }
                <dt>{{ t('date') }}</dt>
                <dd>{{ date(msg.date) }}</dd>
              </dl>
              <div class="actions">
                @if (mayTakeOver()) {
                  <button
                    matButton="filled"
                    type="button"
                    data-testid="inbox-take-over"
                    [matTooltip]="t('takeOverHint')"
                    [disabled]="busy()"
                    (click)="takeOver(msg)"
                  >
                    <mat-icon>{{ msg.takenOver ? 'inventory_2' : 'move_to_inbox' }}</mat-icon>{{
                      msg.takenOver ? t('takenOver') : t('takeOver')
                    }}
                  </button>
                }
                @if (mayTakeOver()) {
                  <button matButton type="button" data-testid="inbox-reply" (click)="reply(msg)">
                    <mat-icon>reply</mat-icon>{{ t('reply') }}
                  </button>
                  <button
                    matButton
                    type="button"
                    data-testid="inbox-forward"
                    (click)="forward(msg)"
                  >
                    <mat-icon>forward</mat-icon>{{ t('forward') }}
                  </button>
                }
                @if (otherFolders().length > 0) {
                  <button
                    matButton
                    type="button"
                    data-testid="inbox-move"
                    [disabled]="busy()"
                    [matMenuTriggerFor]="moveMenu"
                  >
                    <mat-icon>drive_file_move</mat-icon>{{ t('move') }}
                  </button>
                  <mat-menu #moveMenu="matMenu">
                    @for (f of otherFolders(); track f) {
                      <button
                        mat-menu-item
                        type="button"
                        [attr.data-testid]="'inbox-move-' + f"
                        (click)="move(msg, f)"
                      >
                        {{ f === 'INBOX' ? t('inbox') : f }}
                      </button>
                    }
                  </mat-menu>
                }
                <button
                  matButton
                  type="button"
                  data-testid="inbox-unread"
                  (click)="markUnread(msg)"
                >
                  <mat-icon>mark_email_unread</mat-icon>{{ t('unread') }}
                </button>
              </div>
              @if (msg.attachments.length) {
                <ul class="attachments">
                  @for (a of msg.attachments; track a.index) {
                    <li>
                      <button
                        matButton
                        type="button"
                        [attr.data-testid]="'inbox-attachment-' + a.index"
                        (click)="download(msg, a.index, a.fileName)"
                      >
                        <mat-icon>attach_file</mat-icon>{{ a.fileName || t('attachment') }}
                      </button>
                      <!-- Requirement 182: an XRechnung or ZUGFeRD invoice becomes a bill. -->
                      @if (a.eInvoice) {
                        <span class="e-invoice" [attr.data-testid]="'inbox-e-invoice-' + a.index">{{
                          t('eInvoice')
                        }}</span>
                        @if (mayRecordBills()) {
                          <button
                            matButton
                            type="button"
                            [attr.data-testid]="'inbox-record-bill-' + a.index"
                            [disabled]="busy()"
                            (click)="recordBill(msg, a.index, a.fileName)"
                          >
                            <mat-icon>receipt_long</mat-icon>{{ t('recordBill') }}
                          </button>
                        }
                      }
                    </li>
                  }
                </ul>
              }
              <pre class="text" data-testid="inbox-text">{{ msg.text }}</pre>
            } @else {
              <p class="hint">{{ t('choose') }}</p>
            }
          </section>
        </div>
      }
    </ng-container>
  `,
  styles: `
    @use 'breakpoints' as bp;
    .header,
    .toolbar {
      display: flex;
      align-items: center;
      gap: var(--ot-space-2);
      flex-wrap: wrap;
    }
    .spacer {
      flex: 1;
    }
    .search {
      flex: 1 1 14rem;
    }
    .panes {
      display: grid;
      grid-template-columns: minmax(16rem, 2fr) 3fr;
      gap: var(--ot-space-4);
      margin-top: var(--ot-space-3);
    }
    @include bp.content-below(38rem) {
      .panes {
        grid-template-columns: 1fr;
      }
    }
    .list {
      display: flex;
      flex-direction: column;
      min-width: 0;
    }
    .selection {
      display: flex;
      align-items: center;
      flex-wrap: wrap;
      gap: var(--ot-space-2);
      margin-top: var(--ot-space-3);
      padding: var(--ot-space-1) var(--ot-space-3);
      border-radius: 0.5rem;
      background: var(--mat-sys-surface-container-high);
    }
    .row {
      display: flex;
      align-items: center;
      border-bottom: 1px solid var(--mat-sys-outline-variant);
    }
    .row.selected {
      background: var(--mat-sys-secondary-container);
    }
    .row .message {
      flex: 1;
      min-width: 0;
      border-bottom: 0;
    }
    .message {
      display: grid;
      grid-template-columns: 1fr auto;
      gap: 2px var(--ot-space-2);
      padding: var(--ot-space-2) 10px;
      border: 0;
      border-bottom: 1px solid var(--mat-sys-outline-variant);
      background: none;
      color: inherit;
      font: var(--mat-sys-body-medium);
      text-align: left;
      cursor: pointer;
    }
    .message.unread .from,
    .message.unread .subject {
      font-weight: 600;
    }
    .from,
    .subject {
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;
    }
    .subject {
      grid-column: 1 / -1;
      color: var(--mat-sys-on-surface-variant);
    }
    .clip {
      font-size: 16px;
      width: 16px;
      height: 16px;
      vertical-align: middle;
    }
    .date {
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
    }
    .reader {
      min-width: 0;
    }
    .facts {
      display: grid;
      grid-template-columns: max-content 1fr;
      gap: 2px var(--ot-space-3);
    }
    dt {
      color: var(--mat-sys-on-surface-variant);
    }
    dd {
      margin: 0;
      overflow-wrap: anywhere;
    }
    .text {
      white-space: pre-wrap;
      font: var(--mat-sys-body-large);
      overflow-wrap: anywhere;
    }
    .attachments {
      list-style: none;
      padding: 0;
      display: flex;
      flex-wrap: wrap;
      gap: var(--ot-space-1);
    }
    .empty {
      display: flex;
      flex-direction: column;
      align-items: center;
      gap: var(--ot-space-2);
      padding: var(--ot-space-6);
      text-align: center;
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
    .e-invoice {
      margin: 0 var(--ot-space-2);
      padding: 0 6px;
      border-radius: 4px;
      background: var(--mat-sys-secondary-container);
      color: var(--mat-sys-on-secondary-container);
      font: var(--mat-sys-label-small);
    }
  `,
})
export class InboxPage implements OnInit {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly transloco = inject(TranslocoService);
  private readonly currentUser = inject(CurrentUserService);
  private readonly feedback = inject(SaveFeedback);
  private readonly notify = inject(Notify);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);

  protected readonly pageSize = PAGE_SIZE;
  protected readonly mailboxes = resource({ loader: () => this.api.invoke(listMailboxes) });
  protected readonly mailboxId = signal<number | null>(null);
  protected readonly folder = signal('INBOX');
  protected readonly page = signal(0);
  protected readonly search = signal('');
  protected readonly selectedUid = signal<number | null>(null);
  protected readonly busy = signal(false);
  /** The checked emails of the page, in the order of the list (requirement 218). */
  protected readonly selection = signal<readonly number[]>([]);
  protected readonly maxSelection = MAX_SELECTION;
  /** E-invoices from attachments become bills (requirement 182). */
  protected readonly mayRecordBills = this.currentUser.canEditAccounting;
  /** Taking over writes a note (requirement 159): letters and personal data. */
  protected readonly mayTakeOver = computed(
    () => this.currentUser.canWriteLetters() && this.currentUser.canSeePersonalData(),
  );
  protected readonly current = computed<MailboxResponse | null>(() => {
    const list = this.mailboxes.hasValue() ? this.mailboxes.value() : [];
    return list.find((m) => m.id === this.mailboxId()) ?? null;
  });

  protected readonly folders = resource({
    params: () => (this.mailboxId() ? { id: this.mailboxId()! } : undefined),
    loader: ({ params }) => this.api.invoke(listMailboxFolders, params),
  });
  protected readonly messages = resource({
    params: () =>
      this.mailboxId()
        ? {
            id: this.mailboxId()!,
            folder: this.folder(),
            page: this.page(),
            size: PAGE_SIZE,
            ...(this.search() ? { q: this.search() } : {}),
          }
        : undefined,
    loader: ({ params }) => this.api.invoke(listMailboxMessages, params),
  });
  protected readonly message = resource({
    params: () =>
      this.mailboxId() && this.selectedUid()
        ? { id: this.mailboxId()!, uid: this.selectedUid()!, folder: this.folder() }
        : undefined,
    loader: ({ params }) => this.api.invoke(getMailboxMessage, params),
  });
  /** The folders an email can be moved to (requirement 218). */
  protected readonly otherFolders = computed(() =>
    (this.folders.hasValue() ? this.folders.value() : []).filter((f) => f !== this.folder()),
  );
  /** The problem code of the server, e.g. a wrong password. */
  protected readonly problem = computed(() => {
    const error = this.folders.error() ?? this.messages.error() ?? this.message.error();
    return error ? (problemOf(error)?.code ?? 'MAIL_ERROR') : null;
  });

  constructor() {
    // Back from the login of Microsoft or Google (requirement 161): the new mailbox, or why it failed.
    const params = this.route.snapshot.queryParamMap;
    const oauth = params.get('oauth');
    if (oauth) {
      const mailbox = Number(params.get('mailbox'));
      if (oauth === 'connected' && mailbox > 0) {
        this.mailboxId.set(mailbox);
      }
      this.notify.error(
        this.transloco.translate(
          oauth === 'connected' ? 'mail.inbox.oauthConnected' : 'mail.inbox.oauthFailed',
        ),
      );
    }
    // The first mailbox is opened; after connecting one, the new one.
    effect(() => {
      if (this.mailboxes.isLoading() || !this.mailboxes.hasValue()) {
        return;
      }
      const list = this.mailboxes.value();
      if (list.length > 0 && !list.some((m) => m.id === this.mailboxId())) {
        this.mailboxId.set(list[0].id);
      }
    });
  }

  ngOnInit(): void {
    if (this.route.snapshot.queryParamMap.has('oauth')) {
      void this.router.navigate([], { queryParams: {}, replaceUrl: true });
    }
  }

  protected chooseMailbox(id: number): void {
    this.mailboxId.set(id);
    this.folder.set('INBOX');
    this.page.set(0);
    this.selectedUid.set(null);
    this.selection.set([]);
  }

  protected chooseFolder(folder: string): void {
    this.folder.set(folder);
    this.page.set(0);
    this.selectedUid.set(null);
    this.selection.set([]);
  }

  protected setSearch(value: string): void {
    this.search.set(value.trim());
    this.page.set(0);
    this.selection.set([]);
  }

  protected onPage(event: PageEvent): void {
    this.page.set(event.pageIndex);
    this.selection.set([]);
  }

  protected isSelected(uid: number): boolean {
    return this.selection().includes(uid);
  }

  protected toggle(uid: number, checked: boolean): void {
    if (!checked) {
      this.selection.update((list) => list.filter((u) => u !== uid));
    } else if (!this.isSelected(uid) && this.selection().length < MAX_SELECTION) {
      // In the order of the list, so the emails are taken over from top to bottom.
      const order = this.messages.hasValue() ? this.messages.value().items.map((m) => m.uid) : [];
      this.selection.update((list) =>
        [...list, uid].sort((a, b) => order.indexOf(a) - order.indexOf(b)),
      );
    }
  }

  /**
   * Takes over the selected emails one after the other (requirement 218, decision 620): the note dialog per email,
   * filled from its own sender; "Skip" goes on, "Cancel" stops the rest.
   */
  protected async takeOverSelected(): Promise<void> {
    const id = this.mailboxId()!;
    const folder = this.folder();
    const uids = this.selection();
    let taken = 0;
    let skipped = 0;
    this.busy.set(true);
    try {
      for (const [i, uid] of uids.entries()) {
        const content = await this.api.invoke(downloadMailboxMessage, { id, uid, folder });
        const eml = new File([content], 'email.eml', { type: 'message/rfc822' });
        const result = await firstValueFrom(
          this.dialog
            .open<NoteDialog, NoteDialogData, NoteSequenceResult>(NoteDialog, {
              data: { eml, sequence: { index: i + 1, count: uids.length } },
              ...dialogSize('m'),
            })
            .afterClosed(),
        );
        if (result === 'skip') {
          skipped++;
        } else if (result) {
          await this.api.invoke(markMailboxMessageTakenOver, { id, uid, folder });
          taken++;
        } else {
          break;
        }
      }
    } catch (error) {
      this.feedback.failed(error, undefined, () => undefined);
    } finally {
      this.busy.set(false);
      this.selection.set([]);
      if (taken + skipped > 0) {
        this.notify.confirm(
          this.transloco.translate('mail.inbox.takenOverCount', { taken, skipped }),
        );
      }
      this.message.reload();
      this.messages.reload();
    }
  }

  /** Moves the open email into another folder on the server (requirement 218). */
  protected async move(message: MessageResponse, target: string): Promise<void> {
    this.busy.set(true);
    try {
      await this.api.invoke(moveMailboxMessage, {
        id: this.mailboxId()!,
        uid: message.uid,
        folder: this.folder(),
        body: { target },
      });
      this.selectedUid.set(null);
      this.selection.update((list) => list.filter((u) => u !== message.uid));
      this.notify.confirm(
        this.transloco.translate('mail.inbox.moved', { folder: this.folderName(target) }),
      );
      this.messages.reload();
    } catch (error) {
      this.notify.error(this.moveProblem(error));
    } finally {
      this.busy.set(false);
    }
  }

  /** Moves the selected emails one by one and says how many were moved. */
  protected async moveSelected(target: string): Promise<void> {
    const id = this.mailboxId()!;
    const folder = this.folder();
    let moved = 0;
    let problem: unknown = null;
    this.busy.set(true);
    for (const uid of this.selection()) {
      try {
        await this.api.invoke(moveMailboxMessage, { id, uid, folder, body: { target } });
        moved++;
        if (uid === this.selectedUid()) {
          this.selectedUid.set(null);
        }
      } catch (error) {
        problem = error;
      }
    }
    this.busy.set(false);
    this.selection.set([]);
    this.messages.reload();
    if (problem) {
      this.notify.error(this.moveProblem(problem));
    }
    if (moved > 0) {
      this.notify.confirm(
        this.transloco.translate('mail.inbox.movedCount', {
          count: moved,
          folder: this.folderName(target),
        }),
      );
    }
  }

  private folderName(folder: string): string {
    return folder === 'INBOX' ? this.transloco.translate('mail.inbox.inbox') : folder;
  }

  private moveProblem(error: unknown): string {
    const code = problemOf(error)?.code;
    return this.transloco.translate(
      code === 'MAIL_MOVE_UNSUPPORTED'
        ? 'mail.inbox.problems.MAIL_MOVE_UNSUPPORTED'
        : 'mail.inbox.moveFailed',
    );
  }

  protected open(uid: number): void {
    this.selectedUid.set(uid);
    // The list shows it as read once it is opened.
    setTimeout(() => this.messages.reload(), 500);
  }

  protected async markUnread(message: MessageResponse): Promise<void> {
    await this.api.invoke(setMailboxMessageSeen, {
      id: this.mailboxId()!,
      uid: message.uid,
      folder: this.folder(),
      body: { seen: false },
    });
    this.selectedUid.set(null);
    this.messages.reload();
  }

  /**
   * Takes the email into the correspondence (requirement 159): the note dialog reads the .eml, proposes contact, lease
   * and property from the sender and stores the email with its attachments; the mailbox marks it as taken over.
   */
  protected async takeOver(message: MessageResponse): Promise<void> {
    const id = this.mailboxId()!;
    const folder = this.folder();
    this.busy.set(true);
    try {
      const content = await this.api.invoke(downloadMailboxMessage, {
        id,
        uid: message.uid,
        folder,
      });
      const eml = new File([content], 'email.eml', { type: 'message/rfc822' });
      const result = await firstValueFrom(
        this.dialog
          .open<NoteDialog, NoteDialogData, NoteDialogResult>(NoteDialog, {
            data: { eml },
            ...dialogSize('m'),
          })
          .afterClosed(),
      );
      if (result) {
        await this.api.invoke(markMailboxMessageTakenOver, { id, uid: message.uid, folder });
        this.notify.confirm(this.transloco.translate('mail.inbox.taken'));
        this.message.reload();
        this.messages.reload();
      }
    } catch (error) {
      this.feedback.failed(error, undefined, () => undefined);
    } finally {
      this.busy.set(false);
    }
  }

  /** Answers from the same mailbox (requirement 160): sender, "Re:" subject and the quoted text. */
  protected async reply(message: MessageResponse): Promise<void> {
    const prefix = this.transloco.translate('mail.send.replyPrefix');
    const subject = /^(re|aw):/i.test(message.subject) ? message.subject : prefix + message.subject;
    const quote = this.transloco.translate('mail.send.quote', {
      date: this.date(message.date),
      from: message.from || message.fromAddress,
    });
    const quoted = (message.text ?? '')
      .split('\n')
      .map((line) => `> ${line}`)
      .join('\n');
    const sent = await openSendEmail(this.dialog, {
      mailboxId: this.mailboxId()!,
      to: [message.fromAddress],
      subject: subject.slice(0, 200),
      text: `\n\n${quote}\n${quoted}`,
      ...(message.messageId ? { inReplyTo: message.messageId } : {}),
    });
    if (sent) {
      this.notify.confirm(this.transloco.translate('mail.send.sent'));
    }
  }

  /**
   * Forwards the email from the same mailbox (requirement 218, decision 622): "Fwd:" subject, the header block before
   * the text and the attachments, each removable; no recipient yet.
   */
  protected async forward(message: MessageResponse): Promise<void> {
    const header = this.transloco.translate('mail.send.forwardHeader', {
      from: message.from ? `${message.from} <${message.fromAddress}>` : message.fromAddress,
      date: this.date(message.date),
      subject: message.subject,
      to: message.to.join(', '),
    });
    const sent = await openSendEmail(this.dialog, {
      mailboxId: this.mailboxId()!,
      subject: forwardSubject(
        message.subject,
        this.transloco.translate('mail.send.forwardPrefix'),
      ).slice(0, 200),
      // The text of an email is at most 20,000 characters.
      text: `\n\n${header}\n\n${message.text ?? ''}`.slice(0, 20_000),
      forward: {
        folder: this.folder(),
        uid: message.uid,
        attachments: message.attachments.map((a) => ({
          index: a.index,
          fileName: a.fileName || this.transloco.translate('mail.inbox.attachment'),
        })),
      },
    });
    if (sent) {
      this.notify.confirm(this.transloco.translate('mail.send.sent'));
    }
  }

  /**
   * Opens the bill dialog prefilled from an e-invoice attachment with the file attached (requirement 182, decision
   * 517).
   */
  protected async recordBill(
    message: MessageResponse,
    index: number,
    name?: string,
  ): Promise<void> {
    this.busy.set(true);
    try {
      const content = await this.api.invoke(downloadMailboxAttachment, {
        id: this.mailboxId()!,
        uid: message.uid,
        index,
        folder: this.folder(),
      });
      const file = new File([content], name || 'e-invoice.xml', { type: content.type });
      const [{ BillDialog }, eInvoices, properties, costTypes] = await Promise.all([
        import('../bills/bill-dialog'),
        import('../bills/e-invoice'),
        this.api.invoke(listProperties, { size: 100, sort: 'name' }),
        this.api.invoke(listCostTypes),
      ]);
      const proposal = await eInvoices.readEInvoiceFile(this.api, file);
      if (!proposal) {
        this.notify.error(this.transloco.translate('bills.eInvoice.notReadable'));
        return;
      }
      const result = await firstValueFrom(
        this.dialog
          .open(BillDialog, {
            ...dialogSize('l'),
            data: {
              properties: properties.items.map(({ id, name }) => ({ id, name })),
              costTypes,
              ...(proposal.propertyId ? { propertyId: proposal.propertyId } : {}),
              file,
              prefill: eInvoices.eInvoicePrefill(proposal),
              eInvoice: proposal,
            },
          })
          .afterClosed(),
      );
      if (result && result !== 'reload') {
        this.notify.confirm(this.transloco.translate('mail.inbox.billRecorded'));
      }
    } catch (error) {
      this.feedback.failed(error, undefined, () => undefined);
    } finally {
      this.busy.set(false);
    }
  }

  protected async download(message: MessageResponse, index: number, name?: string): Promise<void> {
    const content = await this.api.invoke(downloadMailboxAttachment, {
      id: this.mailboxId()!,
      uid: message.uid,
      index,
      folder: this.folder(),
    });
    saveFile(content, name || 'attachment');
  }

  protected async connect(): Promise<void> {
    await this.openDialog({ mayShare: this.currentUser.isAdmin() });
  }

  protected async edit(mailbox: MailboxResponse): Promise<void> {
    await this.openDialog({ mailbox, mayShare: this.currentUser.isAdmin() });
  }

  protected date(value: string | null | undefined): string {
    return formatDateTime(value, this.transloco.getActiveLang());
  }

  private async openDialog(data: MailboxDialogData): Promise<void> {
    const result = await firstValueFrom(
      this.dialog
        .open<MailboxDialog, MailboxDialogData, MailboxDialogResult>(MailboxDialog, {
          data,
          ...dialogSize('m'),
        })
        .afterClosed(),
    );
    if (result === 'deleted') {
      this.mailboxId.set(null);
      this.mailboxes.reload();
    } else if (result) {
      this.mailboxId.set(result.id);
      this.mailboxes.reload();
    }
  }
}
