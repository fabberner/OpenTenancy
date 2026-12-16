import { ChangeDetectionStrategy, Component, computed, inject, resource } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { Router, RouterLink } from '@angular/router';
import { TranslocoDirective } from '@jsverse/transloco';

import { Api } from '../../api/api';
import { listMailboxes } from '../../api/fn/mailboxes/list-mailboxes';
import { listOperatingProblems } from '../../api/fn/operating-problems/list-operating-problems';
import type { OperatingProblemResponse } from '../../api/models/operating-problem-response';
import { HelpLink } from '../../help/help-link';
import { formatDateTime } from '../format';
import { Notice } from '../layout/notice';

/** Where a problem can be solved: the failed record, or the page of the function. */
export function problemLink(
  problem: Pick<OperatingProblemResponse, 'problem' | 'recordId'>,
): string | null {
  switch (problem.problem) {
    case 'CHARGES':
    case 'DUNNING':
    case 'CONSUMPTION':
      return problem.recordId ? `/leases/${problem.recordId}` : null;
    case 'HOUSE_MONEY':
      return problem.recordId ? `/communities/${problem.recordId}` : null;
    case 'PROCESSES':
      return '/processes';
    case 'OWNER_REPORTS':
      return '/accounting/owner-reports';
    case 'EMAIL':
      // Requirement 218: a shared mailbox that sends the emails is checked in the settings.
      return problem.recordId ? '/settings' : '/correspondence?tab=emails';
    case 'EXPORT':
    case 'DOCUMENT_FILES':
    case 'PAPERLESS':
      return '/settings';
    default:
      return null;
  }
}

/**
 * The open technical problems on the overview of administrators (requirement 208, decision 589): what does not work,
 * since when and where to look. Shows nothing while everything works or when the list cannot be loaded.
 */
@Component({
  selector: 'ot-operating-problems',
  imports: [HelpLink, MatButtonModule, Notice, RouterLink, TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (open().length > 0) {
      <ot-notice
        tone="warning"
        data-testid="operating-problems"
        *transloco="let t; read: 'problems'; currentLang as lang"
      >
        <div class="head">
          <strong>{{ t('title') }}</strong>
          <ot-help-link chapter="installation-and-operation" anchor="operating-problems" />
        </div>
        <ul>
          @for (p of open(); track p.problem) {
            <li [attr.data-testid]="'problem-' + p.problem">
              <span>
                @if (p.problem === 'EMAIL' && p.recordId) {
                  {{ t('texts.EMAIL_MAILBOX', { address: mailboxAddress(p.recordId) }) }}
                } @else {
                  {{ t('texts.' + p.problem) }}
                }
                @if (p.failed > 0) {
                  {{ t('failed.' + (p.failed === 1 ? 'one' : 'other'), { count: p.failed }) }}
                }
                {{ t('since', { date: formatDateTime(p.since, lang) }) }}</span
              >
              @if (problemLink(p); as link) {
                <a matButton [routerLink]="router.parseUrl(link)">{{ t('open') }}</a>
              }
            </li>
          }
        </ul>
        <p>{{ t('retry') }}</p>
      </ot-notice>
    }
  `,
  styles: `
    .head {
      display: flex;
      align-items: center;
      gap: var(--ot-space-1);
    }
    ul {
      margin: 0;
      padding: 0;
      list-style: none;
    }
    li {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: var(--ot-space-2);
      margin-block: var(--ot-space-1);
    }
    p {
      margin: 0;
    }
  `,
})
export class OperatingProblems {
  private readonly api = inject(Api);
  protected readonly router = inject(Router);
  private readonly problems = resource({ loader: () => this.api.invoke(listOperatingProblems) });

  protected readonly open = computed(() => (this.problems.hasValue() ? this.problems.value() : []));
  /** The mailboxes, loaded only when the shared mailbox that sends the emails has a problem (requirement 218). */
  private readonly mailboxes = resource({
    params: () => (this.open().some((p) => p.problem === 'EMAIL' && p.recordId) ? {} : undefined),
    loader: () => this.api.invoke(listMailboxes),
  });

  protected mailboxAddress(id: number): string {
    const list = this.mailboxes.hasValue() ? this.mailboxes.value() : [];
    return list.find((m) => m.id === id)?.address ?? '…';
  }
  protected readonly problemLink = problemLink;
  protected readonly formatDateTime = formatDateTime;
}
