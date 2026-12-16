import { Injectable, inject } from '@angular/core';
import { TranslocoService } from '@jsverse/transloco';

import { LetterTemplateResponse } from '../../api';
import { Notify } from '../../core/notify';

export type TemplateCategory = LetterTemplateResponse['category'];

export const TEMPLATE_CATEGORIES: readonly TemplateCategory[] = [
  'TENANT',
  'CONTACT',
  'CONTRACTOR',
  'RENT_INCREASE',
  'GENERAL',
  'PERMISSION',
  'CIRCULAR',
];

/** Whom a letter goes to; exactly one is set (requirement 019). */
export interface LetterTarget {
  readonly leaseId?: number;
  readonly contactId?: number;
  /** The contractor of the ticket. */
  readonly ticketId?: number;
  readonly rentIncreaseId?: number;
}

/** The template categories that fit a target. */
export function categoriesFor(target: LetterTarget): readonly TemplateCategory[] {
  if (target.leaseId) {
    return ['TENANT', 'GENERAL'];
  }
  if (target.contactId) {
    return ['CONTACT', 'GENERAL'];
  }
  if (target.ticketId) {
    return ['CONTRACTOR'];
  }
  return ['RENT_INCREASE'];
}

/** Confirms a queued email and names the recipients without address, who need the letter by post. */
@Injectable({ providedIn: 'root' })
export class EmailFeedback {
  private readonly notify = inject(Notify);
  private readonly transloco = inject(TranslocoService);

  queued(withoutEmail: readonly string[]): void {
    const message = withoutEmail.length
      ? this.transloco.translate('letters.email.queuedWithout', { names: withoutEmail.join(', ') })
      : this.transloco.translate('letters.email.queued');
    if (withoutEmail.length) {
      this.notify.error(message);
    } else {
      this.notify.confirm(message);
    }
  }
}
