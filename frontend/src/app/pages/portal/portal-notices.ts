import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  resource,
  signal,
} from '@angular/core';
import { MatExpansionModule } from '@angular/material/expansion';
import { MatIconModule } from '@angular/material/icon';
import { RouterLink } from '@angular/router';
import { TranslocoDirective } from '@jsverse/transloco';

import { Api } from '../../api/api';
import { listPortalCirculars } from '../../api/fn/portal/list-portal-circulars';
import { markPortalCircularRead } from '../../api/fn/portal/mark-portal-circular-read';
import type { PortalCircularResponse } from '../../api/models/portal-circular-response';
import { formatDate } from '../../core/format';
import { HelpLink } from '../../help/help-link';
import { noticeParagraphs } from '../circulars/circulars';
import { EmptyState } from '../../core/layout/empty-state';
import { PageHeader } from '../../core/layout/page-header';

/**
 * Notices of the management (requirement 178): circulars as expandable entries; opening one marks it read, which the
 * management sees. With {@code currentOnly} (portal start page) only the ones in their display period.
 */
@Component({
  selector: 'ot-portal-notices',
  imports: [EmptyState, MatExpansionModule, MatIconModule, RouterLink, TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styles: `
    /* mat-accordion is an inline element: without display block its margin had no effect and the notices touched the
       cards below them (requirement 189). */
    .notices {
      display: block;
      margin-bottom: var(--ot-space-4);
    }
    .notice p {
      white-space: pre-line;
    }
    .unread mat-panel-title {
      font-weight: 600;
    }
    .icon {
      flex: 0 0 auto;
      margin-right: var(--ot-space-2);
      color: var(--mat-sys-primary);
    }
    mat-panel-title {
      flex: 1 1 auto;
      min-width: 0;
      align-items: center;
    }
    mat-panel-description {
      flex: 0 0 auto;
      justify-content: flex-end;
    }
    mat-expansion-panel-header {
      height: auto;
      min-height: 48px;
      padding-top: var(--ot-space-2);
      padding-bottom: var(--ot-space-2);
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
  `,
  template: `
    <ng-container *transloco="let t; read: 'portal.notices'; currentLang as lang">
      @if (shown().length > 0) {
        <mat-accordion
          class="notices"
          [attr.data-testid]="currentOnly() ? 'portal-home-notices' : 'portal-notices'"
        >
          @for (n of shown(); track n.id) {
            <mat-expansion-panel
              class="notice"
              [class.unread]="!isRead(n)"
              (opened)="read(n)"
              [attr.data-testid]="'portal-notice-' + n.id"
            >
              <mat-expansion-panel-header>
                <mat-panel-title>
                  <mat-icon class="icon">campaign</mat-icon>{{ n.subject }}
                </mat-panel-title>
                <mat-panel-description>
                  {{ isRead(n) ? date(n.visibleFrom, lang) : t('new') }}
                </mat-panel-description>
              </mat-expansion-panel-header>
              @for (paragraph of paragraphs(n); track $index) {
                <p>
                  @for (span of paragraph; track $index) {
                    @if (span.bold) {
                      <strong>{{ span.text }}</strong>
                    } @else {
                      {{ span.text }}
                    }
                  }
                </p>
              }
              <p class="hint">{{ n.propertyName }}</p>
            </mat-expansion-panel>
          }
        </mat-accordion>
        @if (currentOnly() && older() > 0) {
          <p>
            <a routerLink="/portal/notices">{{ t('older', { count: older() }) }}</a>
          </p>
        }
      } @else if (!currentOnly() && notices.hasValue()) {
        <ot-empty-state [text]="t('none')" data-testid="portal-notices-empty" />
      }
    </ng-container>
  `,
})
export class PortalNotices {
  private readonly api = inject(Api);

  readonly currentOnly = input(false);
  protected readonly notices = resource({ loader: () => this.api.invoke(listPortalCirculars) });
  /** Read in this view before the list is loaded again. */
  private readonly readNow = signal<ReadonlySet<number>>(new Set());
  private readonly all = computed(() => (this.notices.hasValue() ? this.notices.value() : []));
  protected readonly shown = computed(() =>
    this.currentOnly() ? this.all().filter((n) => n.current) : this.all(),
  );
  protected readonly older = computed(() => this.all().filter((n) => !n.current).length);

  protected isRead(n: PortalCircularResponse): boolean {
    return !!n.readAt || this.readNow().has(n.id);
  }

  protected paragraphs(n: PortalCircularResponse) {
    return noticeParagraphs(n.body);
  }

  protected date(iso: string, lang: string): string {
    return formatDate(iso, lang);
  }

  protected async read(n: PortalCircularResponse): Promise<void> {
    if (this.isRead(n)) {
      return;
    }
    this.readNow.update((ids) => new Set([...ids, n.id]));
    try {
      await this.api.invoke(markPortalCircularRead, { id: n.id });
    } catch {
      // Reading is shown again as unread on the next visit; nothing to tell the tenant.
    }
  }
}

/** All notices of the management in the portal (requirement 178). */
@Component({
  selector: 'ot-portal-notices-page',
  imports: [HelpLink, PageHeader, PortalNotices, TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <ot-page-header>
        <div class="ot-title">
          <h1>{{ t('portal.notices.title') }}</h1>
          <ot-help-link chapter="portal-tenant" anchor="notices" />
        </div>
      </ot-page-header>
      <ot-portal-notices />
    </ng-container>
  `,
})
export class PortalNoticesPage {}
