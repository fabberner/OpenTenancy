import { RouterLink } from '@angular/router';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  resource,
  signal,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatChipsModule } from '@angular/material/chips';
import { MatExpansionModule } from '@angular/material/expansion';
import { MatIconModule } from '@angular/material/icon';
import { MatListModule } from '@angular/material/list';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import {
  Api,
  DispatchDocumentResponse,
  PortalDispatchResponse,
  PortalDocumentResponse,
  downloadPortalDispatchDocument,
  listPortalDispatches,
  listPortalDocuments,
  markPortalDispatchRead,
} from '../../api';
import { saveFile } from '../../core/files/save-file';
import { formatInstantDate } from '../../core/format';
import { TaskBadgeService } from '../tasks/task-badge.service';
import { documentIcon, downloadShared } from './portal';
import { Notice } from '../../core/layout/notice';
import { EmptyState } from '../../core/layout/empty-state';
import { PageHeader } from '../../core/layout/page-header';
import { HelpLink } from '../../help/help-link';
import { SessionService } from '../../core/auth/session.service';

/**
 * Documents sent by the management with their note (requirement 092) and the documents shared with the portal user
 * (requirement 027): contract, statements, letters, protocols.
 */
/** The portal's categories of documents (requirement 136). */
const DOCUMENT_GROUPS = ['CONTRACT', 'STATEMENT', 'LETTER', 'HOUSE_RULES', 'OTHER'] as const;
type DocumentGroup = (typeof DOCUMENT_GROUPS)[number];

function groupOf(category: string): DocumentGroup {
  switch (category) {
    case 'CONTRACT':
    case 'STATEMENT':
    case 'HOUSE_RULES':
      return category;
    case 'LETTER':
    case 'CONFIRMATION':
      return 'LETTER';
    default:
      return 'OTHER';
  }
}

@Component({
  selector: 'ot-portal-documents-page',
  imports: [
    HelpLink,
    PageHeader,
    EmptyState,
    Notice,
    RouterLink,
    MatTooltipModule,
    MatButtonModule,
    MatChipsModule,
    MatExpansionModule,
    MatIconModule,
    MatListModule,
    MatProgressBarModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; read: 'portal'">
      <ot-page-header>
        <div class="ot-title">
          <h1>{{ t('documents.title') }}</h1>
          @if (helpChapter() === 'portal-owner') {
            <ot-help-link chapter="portal-owner" anchor="documents" />
          } @else {
            <ot-help-link chapter="portal-tenant" anchor="documents" />
          }
        </div>
      </ot-page-header>
      @if (dispatches.hasValue() && dispatches.value().totalItems > 0) {
        <section class="dispatches" data-testid="portal-dispatches">
          <h2>{{ t('dispatches.title') }}</h2>
          <mat-accordion>
            @for (d of dispatches.value().items; track d.id) {
              <mat-expansion-panel
                [attr.data-testid]="'portal-dispatch-' + d.id"
                (opened)="opened(d)"
              >
                <mat-expansion-panel-header>
                  <mat-panel-title>
                    @if (!d.readAt && !read().has(d.id)) {
                      <span class="new" data-testid="portal-dispatch-new">{{
                        t('dispatches.new')
                      }}</span>
                    }
                    {{ d.subject }}
                  </mat-panel-title>
                  <mat-panel-description>{{ instant(d.sentAt) }}</mat-panel-description>
                </mat-expansion-panel-header>
                @if (d.tags.length > 0) {
                  <mat-chip-set [attr.aria-label]="t('dispatches.tags')">
                    @for (tag of d.tags; track tag) {
                      <mat-chip>{{ tag }}</mat-chip>
                    }
                  </mat-chip-set>
                }
                @if (d.note) {
                  <p class="note">{{ d.note }}</p>
                }
                <mat-list>
                  @for (doc of d.documents; track doc.documentId) {
                    <mat-list-item>
                      <mat-icon matListItemIcon>description</mat-icon>
                      <span matListItemTitle>{{ doc.fileName }}</span>
                      <button
                        matIconButton
                        matListItemMeta
                        type="button"
                        [attr.aria-label]="t('documents.download')"
                        [matTooltip]="t('documents.download')"
                        [attr.data-testid]="'portal-dispatch-download-' + doc.documentId"
                        (click)="downloadDispatched(d, doc)"
                      >
                        <mat-icon>download</mat-icon>
                      </button>
                    </mat-list-item>
                  }
                </mat-list>
                <p class="hint">
                  {{ t('dispatches.questions') }}
                  <a
                    routerLink="/portal/requests/new"
                    [queryParams]="{ type: 'OTHER', about: d.id }"
                    [attr.data-testid]="'portal-dispatch-request-' + d.id"
                    >{{ t('dispatches.questionsLink') }}</a
                  >
                </p>
              </mat-expansion-panel>
            }
          </mat-accordion>
          @if (dispatches.value().items.length < dispatches.value().totalItems) {
            <button matButton type="button" (click)="moreDispatches()">
              {{ t('documents.more') }}
            </button>
          }
        </section>
        <h2>{{ t('dispatches.shared') }}</h2>
      }
      @if (documents.isLoading()) {
        <mat-progress-bar mode="indeterminate" />
      }
      @if (documents.error()) {
        <ot-notice tone="error" role="alert">{{ t('loadFailed') }}</ot-notice>
      }
      @if (documents.hasValue()) {
        @if (documents.value().totalItems === 0) {
          <ot-empty-state [text]="t('documents.empty')" data-testid="portal-documents-empty" />
        }
        <!-- Requirement 136: the documents in categories, newest first in each. -->
        @for (group of groups(); track group.key) {
          <h3 class="group" [attr.data-testid]="'portal-documents-' + group.key">
            {{ t('documents.groups.' + group.key) }}
          </h3>
          @if (group.key === 'STATEMENT') {
            <p class="hint">
              <a
                routerLink="/portal/help/portal-utility-statement"
                data-testid="portal-statement-help"
                >{{ t('documents.statementHelp') }}</a
              >
            </p>
          }
          <ul class="ot-card-list">
            @for (document of group.items; track document.id) {
              <li>
                <div class="ot-list-card" data-testid="portal-document">
                  <mat-icon aria-hidden="true">{{ icon(document.category) }}</mat-icon>
                  <span class="ot-list-card-body">
                    <span class="ot-list-card-title">{{
                      document.description ?? document.fileName
                    }}</span>
                    <span class="ot-list-card-meta"
                      >{{ t('categories.' + document.category) }} ·
                      {{ instant(document.sharedAt) }}</span
                    >
                  </span>
                  <span class="ot-list-card-end"
                    ><button
                      matIconButton
                      type="button"
                      [attr.aria-label]="t('documents.download')"
                      [matTooltip]="t('documents.download')"
                      [attr.data-testid]="'portal-download-' + document.id"
                      (click)="download(document)"
                    >
                      <mat-icon>download</mat-icon>
                    </button></span
                  >
                </div>
              </li>
            }
          </ul>
        }
        @if (documents.value().items.length < documents.value().totalItems) {
          <button matButton type="button" (click)="more()">{{ t('documents.more') }}</button>
        }
      }
    </ng-container>
  `,
  styles: `
    .group {
      margin: var(--ot-space-5) 0 0;
      font: var(--mat-sys-title-medium);
    }
    .dispatches {
      margin-bottom: var(--ot-space-5);
    }
    h2 {
      font: var(--mat-sys-title-medium);
    }
    .new {
      margin-right: var(--ot-space-2);
      padding: 0 0.4rem;
      border-radius: 0.75rem;
      background: var(--mat-sys-primary);
      color: var(--mat-sys-on-primary);
      font: var(--mat-sys-label-medium);
    }
    .note {
      white-space: pre-line;
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
    }
  `,
})
export class PortalDocumentsPage {
  private readonly session = inject(SessionService);
  /** Owners without lease read the owner chapter of the portal help. */
  protected readonly helpChapter = computed(() =>
    this.session.portalRole() === 'OWNER' ? 'portal-owner' : 'portal-tenant',
  );
  private readonly api = inject(Api);
  private readonly transloco = inject(TranslocoService);
  private readonly badge = inject(TaskBadgeService);
  private readonly size = signal(20);
  private readonly dispatchSize = signal(10);
  /** Dispatches opened on this page, shown as read without reloading the list. */
  protected readonly read = signal<ReadonlySet<number>>(new Set());

  protected readonly dispatches = resource({
    params: () => ({ size: this.dispatchSize() }),
    loader: ({ params }) => this.api.invoke(listPortalDispatches, { page: 0, size: params.size }),
  });

  protected readonly documents = resource({
    params: () => ({ size: this.size() }),
    loader: ({ params }) => this.api.invoke(listPortalDocuments, { page: 0, size: params.size }),
  });
  protected readonly icon = documentIcon;
  /** The loaded documents in their portal categories (requirement 136), in a fixed order. */
  protected readonly groups = computed(() => {
    const items = this.documents.hasValue() ? this.documents.value().items : [];
    return DOCUMENT_GROUPS.map((key) => ({
      key,
      items: items.filter((d) => groupOf(d.category) === key),
    })).filter((group) => group.items.length > 0);
  });

  protected moreDispatches(): void {
    this.dispatchSize.update((size) => Math.min(size + 10, 100));
  }

  /** Opening a dispatch stores the read confirmation (decision 273). */
  protected async opened(dispatch: PortalDispatchResponse): Promise<void> {
    if (dispatch.readAt || this.read().has(dispatch.id)) {
      return;
    }
    this.read.update((ids) => new Set([...ids, dispatch.id]));
    await this.api.invoke(markPortalDispatchRead, { id: dispatch.id }).catch(() => undefined);
    this.badge.refresh();
  }

  protected async downloadDispatched(
    dispatch: PortalDispatchResponse,
    document: DispatchDocumentResponse,
  ): Promise<void> {
    const content = await this.api.invoke(downloadPortalDispatchDocument, {
      id: dispatch.id,
      documentId: document.documentId,
    });
    saveFile(content, document.fileName);
    void this.opened(dispatch);
  }

  protected more(): void {
    this.size.update((size) => Math.min(size + 20, 100));
  }

  protected instant(value: string | null | undefined): string {
    return formatInstantDate(value, this.transloco.getActiveLang());
  }

  protected download(document: PortalDocumentResponse): void {
    void downloadShared(this.api, document);
  }
}
