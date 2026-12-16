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
import { MatCardModule } from '@angular/material/card';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatTooltipModule } from '@angular/material/tooltip';
import { Router } from '@angular/router';
import { TranslocoDirective } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';

import { Api, CardNoteResponse, getNote, getNoteCard } from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { formatInstant } from '../documents/document-files';
import { TimelineScope } from './communication-timeline';
import { NoteDialog, NoteDialogData, NoteDialogResult, NoteLinkOption } from './note-dialog';
import { setPinned } from './note-pins';
import { dialogSize } from '../../core/dialog/dialog-size';

/**
 * The notes of a property, unit, contact or lease on its overview (requirement 125, decision 357): pinned notes first,
 * then the three newest; a note is added or pinned here, all notes are in the communication tab.
 */
@Component({
  selector: 'ot-notes-card',
  imports: [MatButtonModule, MatCardModule, MatIconModule, MatTooltipModule, TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      <mat-card appearance="outlined" class="card" data-testid="notes-card">
        <mat-card-header>
          <mat-card-title>{{ t('notes.title') }}</mat-card-title>
          <span class="spacer"></span>
          @if (canWrite()) {
            <button matButton type="button" data-testid="notes-card-add" (click)="add()">
              <mat-icon>add_comment</mat-icon>
              {{ t('notes.add') }}
            </button>
          }
        </mat-card-header>
        <mat-card-content>
          @if (notes.hasValue()) {
            <ul class="notes">
              @for (n of notes.value(); track n.id) {
                <li [class.pinned]="n.pinnedAt" [attr.data-testid]="'notes-card-' + n.id">
                  @if (canWrite()) {
                    <button
                      matIconButton
                      type="button"
                      class="pin"
                      [attr.aria-pressed]="!!n.pinnedAt"
                      [attr.aria-label]="t(n.pinnedAt ? 'notes.unpin' : 'notes.pin')"
                      [matTooltip]="t(n.pinnedAt ? 'notes.unpin' : 'notes.pin')"
                      [attr.data-testid]="'notes-card-pin-' + n.id"
                      (click)="toggle(n)"
                    >
                      <mat-icon>{{ n.pinnedAt ? 'keep' : 'keep_off' }}</mat-icon>
                    </button>
                  } @else if (n.pinnedAt) {
                    <mat-icon class="pin" [attr.aria-label]="t('notes.pinned')">keep</mat-icon>
                  }
                  <div class="body">
                    <button type="button" class="subject" (click)="open(n)">{{ n.subject }}</button>
                    <div class="meta">
                      {{ formatInstant(n.occurredAt, lang) }}
                      · {{ t('communication.kinds.' + n.kind) }}
                      @if (n.authorName) {
                        · {{ n.authorName }}
                      }
                    </div>
                    @if (n.summary) {
                      <p class="summary" [class.open]="expanded().has(n.id)">{{ n.summary }}</p>
                      @if (n.summary.length > 160) {
                        <button
                          matButton
                          type="button"
                          class="more"
                          [attr.data-testid]="'notes-card-more-' + n.id"
                          (click)="expand(n.id)"
                        >
                          {{ t(expanded().has(n.id) ? 'notes.less' : 'notes.more') }}
                        </button>
                      }
                    }
                  </div>
                </li>
              } @empty {
                <li class="empty">{{ t('notes.empty') }}</li>
              }
            </ul>
          }
          <button matButton type="button" data-testid="notes-card-all" (click)="all()">
            {{ t('notes.all') }}
          </button>
        </mat-card-content>
      </mat-card>
    </ng-container>
  `,
  styles: `
    .card {
      margin-top: var(--ot-space-4);
    }
    /* In the tile grid of an overview the grid sets the spacing (requirement 133). */
    :host-context(.tiles) .card {
      margin-top: 0;
    }
    mat-card-header {
      align-items: center;
    }
    .spacer {
      flex: 1;
    }
    .notes {
      list-style: none;
      margin: 0;
      padding: 0;
    }
    .notes li {
      display: flex;
      gap: var(--ot-space-2);
      align-items: flex-start;
      padding: var(--ot-space-2) 0;
      border-bottom: 1px solid var(--mat-sys-outline-variant);
    }
    .notes li.empty {
      color: var(--mat-sys-on-surface-variant);
      border: none;
    }
    .pinned .pin {
      color: var(--mat-sys-primary);
    }
    mat-icon.pin {
      margin: var(--ot-space-2);
    }
    .body {
      flex: 1;
      min-width: 0;
    }
    .subject {
      padding: 0;
      border: none;
      background: none;
      color: var(--mat-sys-on-surface);
      font: var(--mat-sys-title-small);
      text-align: start;
      cursor: pointer;
      overflow-wrap: anywhere;
    }
    .subject:hover,
    .subject:focus-visible {
      text-decoration: underline;
    }
    .meta {
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
    }
    .summary {
      margin: var(--ot-space-1) 0 0;
      white-space: pre-line;
      overflow-wrap: anywhere;
      display: -webkit-box;
      -webkit-line-clamp: 3;
      -webkit-box-orient: vertical;
      overflow: hidden;
    }
    .summary.open {
      display: block;
    }
  `,
})
export class NotesCard {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly feedback = inject(SaveFeedback);
  private readonly router = inject(Router);
  private readonly currentUser = inject(CurrentUserService);

  readonly scope = input.required<TimelineScope>();
  /** The object of the page as first object of a new note. */
  readonly self = input.required<NoteLinkOption>();
  readonly proposals = input<readonly NoteLinkOption[]>([]);

  protected readonly canWrite = computed(
    () => this.currentUser.canWriteLetters() && this.currentUser.canSeePersonalData(),
  );
  protected readonly expanded = signal<ReadonlySet<number>>(new Set());
  protected readonly formatInstant = formatInstant;

  protected readonly notes = resource({
    params: () => this.scope(),
    loader: ({ params }) => this.api.invoke(getNoteCard, params),
  });

  protected expand(id: number): void {
    const next = new Set(this.expanded());
    if (!next.delete(id)) {
      next.add(id);
    }
    this.expanded.set(next);
  }

  protected async toggle(note: CardNoteResponse): Promise<void> {
    try {
      await setPinned(this.api, note.id, this.scope(), !note.pinnedAt);
    } catch (error) {
      this.feedback.failed(error, undefined, () => undefined);
    }
    this.notes.reload();
  }

  protected async add(): Promise<void> {
    await this.openNote({ links: [this.self()], proposals: this.proposals() });
  }

  protected async open(note: CardNoteResponse): Promise<void> {
    await this.openNote({
      note: await this.api.invoke(getNote, { id: note.id }),
      proposals: this.proposals(),
    });
  }

  /** All notes: the communication tab of the page, filtered to notes. */
  protected all(): void {
    void this.router.navigate([], {
      queryParams: { tab: 'communication' },
      queryParamsHandling: 'merge',
    });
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
      this.notes.reload();
    }
  }
}
