import {
  ChangeDetectionStrategy,
  Component,
  OnDestroy,
  effect,
  inject,
  input,
  resource,
  signal,
  untracked,
} from '@angular/core';
import { FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { PageHeader } from '../../core/layout/page-header';

import {
  Api,
  PortalDocumentResponse,
  addPortalTicketPhoto,
  commentPortalTicket,
  objectPortalTicketDone,
  downloadPortalDocument,
  getPortalTicket,
} from '../../api';
import { formatDate, formatDateTime } from '../../core/format';
import { problemOf } from '../../core/forms/problem';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { notBlank } from '../../core/forms/validation-messages';
import { place } from './portal';
import { MAX_PHOTO_BYTES, PHOTO_TYPES } from './portal-report-page';
import { Status } from '../../core/status/status';
import { Notice } from '../../core/layout/notice';
import { HelpLink } from '../../help/help-link';

/**
 * A damage report in the portal (requirement 027): status, the history the reporter may see (creation, status
 * changes, visible comments), photos, and while it is open a comment form and more photos.
 */
@Component({
  selector: 'ot-portal-ticket-page',
  imports: [
    HelpLink,
    Notice,
    Status,
    PageHeader,
    ReactiveFormsModule,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatProgressBarModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; read: 'portal'">
      @if (!details.hasValue()) {
        <ot-page-header [crumbs]="[{ label: t('nav.tickets'), link: '/portal/tickets' }]" />
      }
      @if (details.isLoading()) {
        <mat-progress-bar mode="indeterminate" />
      }
      @if (details.error()) {
        <ot-notice tone="error" role="alert">{{ t('loadFailed') }}</ot-notice>
      }
      @if (failedPhotos()) {
        <ot-notice tone="error" role="alert">
          {{ t('photoErrors.uploadFailed', { count: failedPhotos() }) }}
        </ot-notice>
      }
      @if (details.hasValue()) {
        @let ticket = details.value().ticket;
        <!-- Requirement 195: title, status and help in the page header, as on the detail pages of the staff app. -->
        <ot-page-header [crumbs]="[{ label: t('nav.tickets'), link: '/portal/tickets' }]">
          <div class="ot-title">
            <h1 data-testid="portal-ticket-title">{{ ticket.title }}</h1>
            <ot-help-link chapter="portal-tenant" anchor="damage-reports" />
          </div>
          <ot-status
            [value]="ticket.status"
            [hint]="t('ticketStatusHints.' + ticket.status)"
            data-testid="portal-ticket-status"
            >{{ t('ticketStatuses.' + ticket.status) }}</ot-status
          >
        </ot-page-header>
        <p class="meta">
          {{ ticket.reference }} · {{ placeOf(ticket) }} · {{ date(ticket.reportedAt) }}
          @if (ticket.urgent) {
            · <strong>{{ t('report.urgent') }}</strong>
          }
        </p>
        @if (ticket.description) {
          <p class="description">{{ ticket.description }}</p>
        }

        @if (details.value().photos.length > 0) {
          <h2>{{ t('report.photos') }}</h2>
          <div class="photos">
            @for (photo of details.value().photos; track photo.id) {
              @if (previews()[photo.id]; as url) {
                <img [src]="url" [alt]="photo.fileName" class="photo" />
              } @else {
                <button matButton type="button" (click)="preview(photo)">
                  <mat-icon>image</mat-icon>{{ photo.fileName }}
                </button>
              }
            }
          </div>
        }
        @if (details.value().photosLeft) {
          <input
            #fileInput
            type="file"
            hidden
            [accept]="photoTypes"
            data-testid="portal-ticket-photo"
            (change)="addPhoto(fileInput)"
          />
          <button
            matButton="outlined"
            type="button"
            [disabled]="busy()"
            (click)="fileInput.click()"
          >
            <mat-icon>add_a_photo</mat-icon>{{ t('report.addPhoto') }}
          </button>
          @if (photoError(); as key) {
            <ot-notice tone="error" role="alert">{{ t('photoErrors.' + key) }}</ot-notice>
          }
        }

        <h2>{{ t('tickets.history') }}</h2>
        <ol class="history">
          @for (event of details.value().events; track event.id) {
            <li [class.own]="event.own" data-testid="portal-ticket-event">
              <span class="when">{{ dateTime(event.createdAt) }}</span>
              @switch (event.type) {
                @case ('CREATED') {
                  <span>{{ t('tickets.events.created') }}</span>
                }
                @case ('STATUS') {
                  <span>
                    {{
                      t('tickets.events.status', { status: t('ticketStatuses.' + event.newStatus) })
                    }}
                  </span>
                }
                <!-- Requirement 184: the contractor's date and "done", the tenant's objection. -->
                @case ('CONTRACTOR_DONE') {
                  <span data-testid="portal-ticket-contractor-done">{{
                    t('tickets.events.contractorDone')
                  }}</span>
                }
                @case ('CONTRACTOR_DATE') {
                  <span>{{ t('tickets.events.contractorDate') }}</span>
                }
                @case ('NOT_DONE') {
                  <span>{{ t('tickets.events.notDone') }}</span>
                }
                @default {
                  <span class="who">
                    {{ event.own ? t('tickets.events.you') : t('tickets.events.management') }}:
                  </span>
                }
              }
              @if (event.text) {
                <p class="text">{{ event.text }}</p>
              }
            </li>
          }
        </ol>

        @if (details.value().ticket.status === 'WAITING' && reportedDone()) {
          <p class="hint" data-testid="portal-ticket-done-hint">{{ t('tickets.doneHint') }}</p>
          <button
            matButton="outlined"
            type="button"
            [disabled]="busy() || text.invalid"
            data-testid="portal-ticket-not-done"
            (click)="notDone()"
          >
            {{ t('tickets.notDone') }}
          </button>
        }
        @if (open()) {
          <form class="comment" (submit)="$event.preventDefault(); comment()">
            <mat-form-field>
              <mat-label>{{ t('tickets.comment') }}</mat-label>
              <textarea
                matInput
                rows="3"
                maxlength="4000"
                [formControl]="text"
                data-testid="portal-ticket-comment"
              ></textarea>
            </mat-form-field>
            <button
              matButton="filled"
              type="submit"
              [disabled]="busy()"
              data-testid="portal-ticket-comment-submit"
            >
              {{ t('tickets.send') }}
            </button>
          </form>
        }
      }
    </ng-container>
  `,
  styles: `
    .meta,
    .when {
      color: var(--mat-sys-on-surface-variant);
    }
    .description,
    .text {
      white-space: pre-line;
    }
    .photos {
      display: flex;
      flex-wrap: wrap;
      gap: var(--ot-space-2);
      margin-bottom: var(--ot-space-2);
    }
    .photo {
      max-width: 100%;
      width: 12rem;
      border-radius: 8px;
    }
    .history {
      list-style: none;
      padding: 0;
    }
    .history li {
      padding: var(--ot-space-2) var(--ot-space-3);
      margin-bottom: var(--ot-space-2);
      border-radius: 8px;
      background: var(--mat-sys-surface-container);
    }
    .history li.own {
      background: var(--mat-sys-secondary-container);
    }
    .when {
      display: block;
      font: var(--mat-sys-body-small);
    }
    .text {
      margin: var(--ot-space-1) 0 0;
    }
    .comment {
      display: flex;
      flex-direction: column;
      max-width: 40rem;
    }
    .comment button {
      align-self: flex-start;
    }
  `,
})
export class PortalTicketPage implements OnDestroy {
  private readonly api = inject(Api);
  private readonly transloco = inject(TranslocoService);
  private readonly feedback = inject(SaveFeedback);

  /** The ticket (route parameter). */
  readonly id = input.required<string>();
  /** Photos of a new report that could not be uploaded (query parameter from the report page). */
  readonly failedPhotos = input<string>();

  protected readonly photoTypes = PHOTO_TYPES;
  protected readonly details = resource({
    params: () => ({ id: Number(this.id()) }),
    loader: ({ params }) => this.api.invoke(getPortalTicket, { id: params.id }),
  });
  protected readonly text = new FormControl('', {
    nonNullable: true,
    validators: [Validators.required, notBlank],
  });
  protected readonly busy = signal(false);
  protected readonly photoError = signal<string | null>(null);
  /** Object URLs of loaded photos by document ID. */
  protected readonly previews = signal<Record<number, string>>({});
  protected readonly placeOf = place;
  private readonly requested = new Set<number>();

  constructor() {
    // Photos are shown as thumbnails; each is loaded once.
    effect(() => {
      const photos = this.details.hasValue() ? this.details.value().photos : [];
      untracked(() =>
        photos
          .filter((photo) => !this.requested.has(photo.id))
          .forEach((photo) => {
            this.requested.add(photo.id);
            void this.preview(photo);
          }),
      );
    });
  }

  protected open(): boolean {
    const status = this.details.hasValue() ? this.details.value().ticket.status : 'DONE';
    return status !== 'DONE' && status !== 'CANCELLED';
  }

  protected async preview(photo: PortalDocumentResponse): Promise<void> {
    try {
      const content = await this.api.invoke(downloadPortalDocument, { id: photo.id });
      this.previews.update((all) => ({ ...all, [photo.id]: URL.createObjectURL(content) }));
    } catch {
      // The button stays; the photo can be loaded again by clicking it.
      this.requested.delete(photo.id);
    }
  }

  /** The contractor reported the repair done (requirement 184): the reporter may object. */
  protected reportedDone(): boolean {
    const events = this.details.hasValue() ? this.details.value().events : [];
    return events.some((e) => e.type === 'CONTRACTOR_DONE');
  }

  /** "Not done" with the text of the comment field (decision 530). */
  protected async notDone(): Promise<void> {
    if (this.text.invalid || !this.text.value.trim()) {
      this.text.markAsTouched();
      return;
    }
    this.busy.set(true);
    try {
      const updated = await this.api.invoke(objectPortalTicketDone, {
        id: Number(this.id()),
        body: { text: this.text.value.trim() },
      });
      this.details.set(updated);
      this.text.reset();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.details.reload());
    } finally {
      this.busy.set(false);
    }
  }

  protected async comment(): Promise<void> {
    if (this.text.invalid) {
      this.text.markAsTouched();
      return;
    }
    this.busy.set(true);
    try {
      const updated = await this.api.invoke(commentPortalTicket, {
        id: Number(this.id()),
        body: { text: this.text.value.trim() },
      });
      this.details.set(updated);
      this.text.reset();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.details.reload());
    } finally {
      this.busy.set(false);
    }
  }

  protected async addPhoto(input: HTMLInputElement): Promise<void> {
    const file = input.files?.[0];
    input.value = '';
    this.photoError.set(null);
    if (!file) {
      return;
    }
    if (!PHOTO_TYPES.split(',').includes(file.type)) {
      this.photoError.set('FileType');
      return;
    }
    if (file.size > MAX_PHOTO_BYTES) {
      this.photoError.set('FileSize');
      return;
    }
    this.busy.set(true);
    try {
      await this.api.invoke(addPortalTicketPhoto, { id: Number(this.id()), body: { file } });
      this.details.reload();
    } catch (error) {
      const problem = problemOf(error);
      this.photoError.set(
        problem?.code === 'PORTAL_LIMIT'
          ? 'tooMany'
          : (problem?.errors?.[0]?.code ?? 'uploadFailedOne') === 'FileType'
            ? 'FileType'
            : 'uploadFailedOne',
      );
    } finally {
      this.busy.set(false);
    }
  }

  protected date(value: string): string {
    return formatDate(value, this.transloco.getActiveLang());
  }

  protected dateTime(value: string): string {
    return formatDateTime(value, this.transloco.getActiveLang());
  }

  ngOnDestroy(): void {
    Object.values(this.previews()).forEach((url) => URL.revokeObjectURL(url));
  }
}
