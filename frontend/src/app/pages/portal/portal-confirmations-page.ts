import { ChangeDetectionStrategy, Component, inject, resource } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { RouterLink } from '@angular/router';
import { TranslocoDirective } from '@jsverse/transloco';

import { Api, listPortalConfirmations } from '../../api';
import { formatDate } from '../../core/format';
import { HelpLink } from '../../help/help-link';
import { EmptyState } from '../../core/layout/empty-state';
import { PageHeader } from '../../core/layout/page-header';

/**
 * Documents to confirm in the portal (requirement 185, decision 532): each opens the same page as the link in the
 * email.
 */
@Component({
  selector: 'ot-portal-confirmations-page',
  imports: [
    PageHeader,
    EmptyState,
    HelpLink,
    MatButtonModule,
    MatIconModule,
    RouterLink,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; read: 'portal.confirmations'; currentLang as lang">
      <ot-page-header>
        <div class="ot-title">
          <h1>{{ t('title') }}</h1>
          <ot-help-link chapter="portal-tenant" anchor="confirmations" />
        </div>
      </ot-page-header>
      <p>{{ t('intro') }}</p>
      @if (confirmations.hasValue()) {
        <ul class="ot-card-list" data-testid="portal-confirmations">
          @for (c of confirmations.value(); track c.id) {
            <li>
              <div class="ot-list-card" [attr.data-testid]="'portal-confirmation-' + c.id">
                <mat-icon aria-hidden="true">how_to_reg</mat-icon>
                <span class="ot-list-card-body">
                  <span class="ot-list-card-title">{{ t('kinds.' + c.kind) }}: {{ c.title }}</span>
                  <span class="ot-list-card-meta">{{
                    t('validUntil', { date: date(c.validUntil, lang) })
                  }}</span>
                </span>
                <span class="ot-list-card-end">
                  <a
                    matButton="filled"
                    [routerLink]="c.path"
                    data-testid="portal-confirmation-open"
                  >
                    {{ t('open') }}
                  </a>
                </span>
              </div>
            </li>
          } @empty {
            <ot-empty-state [text]="t('empty')" data-testid="portal-confirmations-empty" />
          }
        </ul>
      }
    </ng-container>
  `,
})
export class PortalConfirmationsPage {
  private readonly api = inject(Api);

  protected readonly confirmations = resource({
    loader: () => this.api.invoke(listPortalConfirmations),
  });

  protected date(value: string, lang: string): string {
    return formatDate(value.slice(0, 10), lang);
  }
}
