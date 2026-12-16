import { Injectable, inject } from '@angular/core';
import { FormGroup } from '@angular/forms';
import { TranslocoService } from '@jsverse/transloco';

import { Notify } from '../notify';

import { PROBLEM_CODES, Problem, applyServerErrors, problemOf } from './problem';
import { validationMessage } from './validation-messages';

/** Uniform user feedback after saving a form: confirmation, field errors, conflicts. */
@Injectable({ providedIn: 'root' })
export class SaveFeedback {
  private readonly notify = inject(Notify);
  private readonly transloco = inject(TranslocoService);

  saved(): void {
    this.notify.confirm(this.transloco.translate('common.saved'));
  }

  /**
   * Explains why saving failed. Validation errors are shown at the form fields (if a form is
   * given); a conflict (someone else saved in the meantime) offers to reload via `reload`. Other
   * conflicts (e.g. an archived property) show their translated code.
   */
  failed(error: unknown, form: FormGroup | undefined, reload: () => void): void {
    const problem = problemOf(error);
    if (problem?.code === PROBLEM_CODES.concurrentModification) {
      this.notify
        .withAction(
          this.transloco.translate('common.errors.concurrentModification'),
          this.transloco.translate('common.reload'),
        )
        .onAction()
        .subscribe(() => reload());
      return;
    }
    if (problem?.code === PROBLEM_CODES.validationFailed) {
      const unmatched = form ? applyServerErrors(form, problem) : [...(problem.errors ?? [])];
      if (unmatched.length === 0) {
        return;
      }
      // Errors without a form field (e.g. a date checked by the server): show the first one.
      const message = validationMessage({ server: unmatched[0].code });
      if (message && message.key !== 'validation.invalid') {
        this.notify.error(this.transloco.translate(message.key, message.params));
        return;
      }
    }
    const conflict = this.conflictMessage(error);
    if (conflict) {
      this.notify.error(conflict);
      return;
    }
    // An unexpected error names the request, so the operator finds it in the log (requirement 128).
    if (problem?.requestId && problem.status >= 500) {
      // With "Close", so the reference stays until it has been noted.
      this.notify.withAction(
        this.transloco.translate('common.errors.saveFailedReference', {
          reference: problem.requestId,
        }),
        this.transloco.translate('common.close'),
      );
      return;
    }
    this.notify.error(this.transloco.translate('common.errors.saveFailed'));
  }

  /**
   * The text of a conflict (409 with a known code), or null. A broken template names itself (requirement 217, L41):
   * the problem carries `template` (the type, or `LAYOUT`) and `language`.
   */
  conflictMessage(error: unknown): string | null {
    const problem = problemOf(error) as (Problem & { template?: string; language?: string }) | null;
    if (problem?.status !== 409 || !problem.code) {
      return null;
    }
    if (problem.code === 'TEMPLATE_BROKEN' && problem.template) {
      if (problem.template === 'LAYOUT') {
        return this.transloco.translate('common.errors.layoutBroken');
      }
      const name = this.transloco.translate(`templates.types.${problem.template}.name`);
      return this.transloco.translate('common.errors.templateBroken', {
        name,
        language: this.transloco.translate(`languages.${problem.language ?? 'de'}`),
      });
    }
    const key = `common.errors.codes.${problem.code}`;
    const message = this.transloco.translate(key);
    return message === key ? null : message;
  }
}
