import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  resource,
  signal,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatChipsModule } from '@angular/material/chips';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { EmptyState } from '../../core/layout/empty-state';
import { firstValueFrom } from 'rxjs';

import {
  Api,
  TimelineEntryResponse,
  deleteNote,
  downloadDocument,
  getNote,
  getTimeline,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { confirm } from '../../core/dialog/confirm-dialog';
import { saveFile } from '../../core/files/save-file';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { HelpLink } from '../../help/help-link';
import { formatInstant } from '../documents/document-files';
import { DispatchDetailDialog } from '../dispatches/dispatch-detail-dialog';
import { NoteDialog, NoteDialogData, NoteDialogResult, NoteLinkOption } from './note-dialog';
import { setPinned } from './note-pins';
import { Notify } from '../../core/notify';
import { dialogSize } from '../../core/dialog/dialog-size';
import { SectionHeader } from '../../core/layout/section-header';
import { Notice } from '../../core/layout/notice';

type EntryType = TimelineEntryResponse['type'];
const TYPES: readonly EntryType[] = ['NOTE', 'LETTER', 'EMAIL', 'DISPATCH'];

/** The object of the timeline: exactly one ID. */
export interface TimelineScope {
  readonly propertyId?: number;
  readonly unitId?: number;
  readonly contactId?: number;
  readonly leaseId?: number;
}

/** Entries of one month, newest first. */
interface MonthGroup {
  readonly key: string;
  readonly label: string;
  readonly entries: readonly TimelineEntryResponse[];
}

const PAGE = 20;

/**
 * The communication timeline of a property, unit, contact or lease (requirement 093): notes, letters, emails and
 * dispatches, newest first and grouped by month, with filters, search and new notes.
 */
@Component({
  selector: 'ot-communication-timeline',
  imports: [
    Notice,
    SectionHeader,
    EmptyState,
    MatTooltipModule,
    HelpLink,
    MatButtonModule,
    MatChipsModule,
    MatIconModule,
    MatProgressBarModule,
    MatSlideToggleModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      <section class="section" data-testid="communication-section">
        <ot-section-header>
          <div class="ot-title">
            <h2>{{ t('communication.title') }}</h2>
            <ot-help-link chapter="communication" anchor="timeline" />
          </div>
          <span class="spacer"></span>
          @if (canWrite()) {
            <button matButton="filled" type="button" data-testid="note-add" (click)="add()">
              <mat-icon>add_comment</mat-icon>
              {{ t('communication.add') }}
            </button>
          }
        </ot-section-header>
        <div class="filters">
          <mat-chip-listbox
            multiple
            [attr.aria-label]="t('communication.filter')"
            [value]="types()"
            (change)="setTypes($event.value)"
            data-testid="timeline-types"
          >
            @for (type of allTypes; track type) {
              <mat-chip-option [value]="type">{{
                t('communication.types.' + type)
              }}</mat-chip-option>
            }
          </mat-chip-listbox>
          <!-- The search field of the lists (requirement 121). -->
          <label class="search ot-search">
            <mat-icon aria-hidden="true">search</mat-icon>
            <input
              type="search"
              [placeholder]="t('communication.search')"
              [attr.aria-label]="t('communication.search')"
              data-testid="timeline-search"
              (input)="search($any($event.target).value)"
            />
          </label>
          @if (!scope().leaseId) {
            <mat-slide-toggle
              [checked]="direct()"
              (change)="direct.set($event.checked); size.set(page)"
              data-testid="timeline-direct"
              >{{ t('communication.onlyThis') }}</mat-slide-toggle
            >
          }
        </div>
        @if (timeline.isLoading()) {
          <mat-progress-bar mode="indeterminate" />
        }
        @if (timeline.error()) {
          <ot-notice tone="error" role="alert">{{ t('common.errors.loadFailed') }}</ot-notice>
        }
        @for (group of groups(); track group.key) {
          <h3 class="month">{{ group.label }}</h3>
          <ul class="entries">
            @for (e of group.entries; track e.type + e.id) {
              <li [attr.data-testid]="'timeline-' + e.type + '-' + e.id">
                <mat-icon class="icon" [attr.aria-label]="t('communication.types.' + e.type)">{{
                  icon(e)
                }}</mat-icon>
                <div class="body">
                  <button type="button" class="title" (click)="open(e)">{{ e.subject }}</button>
                  <div class="meta">
                    {{ formatInstant(e.occurredAt, lang) }}
                    · {{ label(e) }}
                    @if (e.authorName) {
                      · {{ e.authorName }}
                    }
                  </div>
                  @if (e.summary) {
                    <p class="summary">{{ e.summary }}</p>
                  }
                </div>
                <!-- Requirement 125: notes of the object of the page are pinned here and on its overview. -->
                @if (
                  e.type === 'NOTE' && canWrite() && e.pinned !== undefined && e.pinned !== null
                ) {
                  <button
                    matIconButton
                    type="button"
                    [class.pinned]="e.pinned"
                    [attr.aria-pressed]="e.pinned"
                    [attr.aria-label]="t(e.pinned ? 'notes.unpin' : 'notes.pin')"
                    [matTooltip]="t(e.pinned ? 'notes.unpin' : 'notes.pin')"
                    [attr.data-testid]="'note-pin-' + e.id"
                    (click)="togglePin(e)"
                  >
                    <mat-icon>{{ e.pinned ? 'keep' : 'keep_off' }}</mat-icon>
                  </button>
                }
                @if (e.type === 'NOTE' && canWrite()) {
                  <button
                    matIconButton
                    type="button"
                    [attr.aria-label]="t('common.delete')"
                    [matTooltip]="t('common.delete')"
                    [attr.data-testid]="'note-delete-' + e.id"
                    (click)="remove(e)"
                  >
                    <mat-icon>delete</mat-icon>
                  </button>
                }
              </li>
            }
          </ul>
        }
        @if (timeline.hasValue() && timeline.value().totalItems === 0) {
          <ot-empty-state
            icon="forum"
            [text]="t('communication.empty')"
            data-testid="timeline-empty"
          />
        }
        @if (timeline.hasValue() && timeline.value().items.length < timeline.value().totalItems) {
          <button matButton type="button" data-testid="timeline-more" (click)="more()">
            {{ t('communication.more') }}
          </button>
        }
      </section>
    </ng-container>
  `,
  styles: `
    .section {
      margin-top: var(--ot-space-4);
      max-width: 60rem;
    }
    .spacer {
      flex: 1;
    }
    .filters {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: var(--ot-space-2) var(--ot-space-4);
      margin: var(--ot-space-2) 0 var(--ot-space-4);
    }
    .search {
      width: 16rem;
    }
    .month {
      margin: var(--ot-space-4) 0 var(--ot-space-1);
      font: var(--mat-sys-title-small);
      color: var(--mat-sys-on-surface-variant);
    }
    .entries {
      list-style: none;
      margin: 0;
      padding: 0;
    }
    .entries li {
      display: flex;
      gap: var(--ot-space-3);
      align-items: flex-start;
      padding: var(--ot-space-2) 0;
      border-bottom: 1px solid var(--mat-sys-outline-variant);
    }
    .icon {
      margin-top: 0.125rem;
      color: var(--mat-sys-primary);
    }
    .body {
      flex: 1;
      min-width: 0;
    }
    .title {
      padding: 0;
      border: none;
      background: none;
      color: var(--mat-sys-on-surface);
      font: var(--mat-sys-title-small);
      text-align: left;
      cursor: pointer;
      overflow-wrap: anywhere;
    }
    .title:hover,
    .title:focus-visible {
      text-decoration: underline;
    }
    .meta,
    .empty {
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
    }
    .summary {
      margin: var(--ot-space-1) 0 0;
      white-space: pre-line;
      overflow-wrap: anywhere;
    }
    .pinned {
      color: var(--mat-sys-primary);
    }
  `,
})
export class CommunicationTimeline {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly feedback = inject(SaveFeedback);
  private readonly notify = inject(Notify);
  private readonly transloco = inject(TranslocoService);
  protected readonly currentUser = inject(CurrentUserService);

  readonly scope = input.required<TimelineScope>();
  /** The object of the page as first object of a new note. */
  readonly self = input.required<NoteLinkOption>();
  /** Further objects offered in the note dialog, e.g. the tenants and the property of a lease. */
  readonly proposals = input<readonly NoteLinkOption[]>([]);

  protected readonly allTypes = TYPES;
  protected readonly page = PAGE;
  protected readonly types = signal<readonly EntryType[]>([]);
  protected readonly direct = signal(false);
  protected readonly size = signal(PAGE);
  private readonly query = signal('');
  private searchTimer: ReturnType<typeof setTimeout> | undefined;
  protected readonly formatInstant = formatInstant;

  protected readonly canWrite = computed(
    () => this.currentUser.canWriteLetters() && this.currentUser.canSeePersonalData(),
  );

  protected readonly timeline = resource({
    params: () => ({
      ...this.scope(),
      ...(this.types().length ? { types: [...this.types()] } : {}),
      ...(this.query() ? { q: this.query() } : {}),
      direct: this.direct(),
      size: this.size(),
    }),
    loader: ({ params }) => this.api.invoke(getTimeline, { ...params, page: 0 }),
  });

  protected readonly groups = computed<readonly MonthGroup[]>(() => {
    if (!this.timeline.hasValue()) {
      return [];
    }
    const language = this.transloco.getActiveLang();
    const format = new Intl.DateTimeFormat(language === 'de' ? 'de-DE' : 'en-GB', {
      month: 'long',
      year: 'numeric',
      timeZone: 'Europe/Berlin',
    });
    const groups: { key: string; label: string; entries: TimelineEntryResponse[] }[] = [];
    for (const entry of this.timeline.value().items) {
      const label = format.format(new Date(entry.occurredAt));
      const last = groups.at(-1);
      if (last?.label === label) {
        last.entries.push(entry);
      } else {
        groups.push({ key: label, label, entries: [entry] });
      }
    }
    return groups;
  });

  protected setTypes(types: readonly EntryType[]): void {
    this.types.set(types);
    this.size.set(PAGE);
  }

  protected search(value: string): void {
    clearTimeout(this.searchTimer);
    this.searchTimer = setTimeout(() => {
      this.query.set(value.trim());
      this.size.set(PAGE);
    }, 250);
  }

  protected more(): void {
    this.size.update((size) => Math.min(size + PAGE, 100));
  }

  protected icon(entry: TimelineEntryResponse): string {
    switch (entry.type) {
      case 'NOTE':
        return entry.noteKind === 'CALL'
          ? 'call'
          : entry.noteKind === 'EMAIL'
            ? 'mail'
            : entry.noteKind === 'MEETING'
              ? 'groups'
              : 'sticky_note_2';
      case 'LETTER':
        return 'description';
      case 'EMAIL':
        return 'forward_to_inbox';
      default:
        return 'outbox';
    }
  }

  /** Kind and direction of a note, channel of a letter, status of an email, read count of a dispatch. */
  protected label(entry: TimelineEntryResponse): string {
    const t = (key: string, params?: object) => this.transloco.translate(key, params);
    switch (entry.type) {
      case 'NOTE':
        return entry.direction
          ? `${t('communication.kinds.' + entry.noteKind)} (${t('communication.directions.' + entry.direction)})`
          : t('communication.kinds.' + entry.noteKind);
      case 'LETTER':
        return `${t('communication.types.LETTER')} · ${t('letters.channels.' + entry.status)}`;
      case 'EMAIL':
        return `${t('communication.types.EMAIL')} · ${t('letters.emailStatuses.' + entry.status)}`;
      default: {
        if (entry.status === 'WITHDRAWN') {
          return `${t('communication.types.DISPATCH')} · ${t('dispatches.statuses.WITHDRAWN')}`;
        }
        const [read, total] = (entry.status ?? '0/0').split('/');
        return `${t('communication.types.DISPATCH')} · ${t('dispatches.readState', { read, total })}`;
      }
    }
  }

  protected async add(): Promise<void> {
    await this.openNote({ links: [this.self()], proposals: this.proposals() });
  }

  protected async open(entry: TimelineEntryResponse): Promise<void> {
    try {
      if (entry.type === 'NOTE') {
        const note = await this.api.invoke(getNote, { id: entry.id });
        await this.openNote({ note, proposals: this.proposals() });
      } else if (entry.type === 'LETTER' && entry.documentId) {
        const content = await this.api.invoke(downloadDocument, { id: entry.documentId });
        saveFile(new Blob([content], { type: 'application/pdf' }), `${entry.subject}.pdf`);
      } else if (entry.type === 'DISPATCH') {
        await firstValueFrom(
          this.dialog
            .open(DispatchDetailDialog, { data: entry.id, ...dialogSize('l') })
            .afterClosed(),
        );
        this.timeline.reload();
      }
    } catch {
      this.notify.error(this.transloco.translate('common.errors.loadFailed'));
    }
  }

  protected async togglePin(entry: TimelineEntryResponse): Promise<void> {
    try {
      await setPinned(this.api, entry.id, this.scope(), !entry.pinned);
    } catch (error) {
      this.feedback.failed(error, undefined, () => undefined);
    }
    this.timeline.reload();
  }

  protected async remove(entry: TimelineEntryResponse): Promise<void> {
    const confirmed = await confirm(this.dialog, {
      titleKey: 'communication.delete.title',
      messageKey: 'communication.delete.message',
      messageParams: { subject: entry.subject },
      confirmKey: 'common.delete',
    });
    if (!confirmed) {
      return;
    }
    try {
      const note = await this.api.invoke(getNote, { id: entry.id });
      await this.api.invoke(deleteNote, { id: note.id, version: note.version });
      this.feedback.saved();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.timeline.reload());
    } finally {
      this.timeline.reload();
    }
  }

  private async openNote(data: NoteDialogData): Promise<void> {
    const result = await firstValueFrom(
      this.dialog
        .open<NoteDialog, NoteDialogData, NoteDialogResult>(NoteDialog, {
          data,
          ...dialogSize('m'),
        })
        .afterClosed(),
    );
    if (result) {
      if (result.unsupported.length > 0) {
        this.notify.error(
          this.transloco.translate('communication.dialog.attachmentsSkipped', {
            names: result.unsupported.join(', '),
          }),
        );
      }
      this.timeline.reload();
    }
  }
}
