import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  resource,
  signal,
} from '@angular/core';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { TranslocoDirective } from '@jsverse/transloco';

import {
  Api,
  LetterTemplateResponse,
  getOrganization,
  listLetterTemplates,
  setShippedLetterTemplateActive,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { SaveFeedback } from '../../core/forms/save-feedback.service';

type Category = LetterTemplateResponse['category'];

/** The order of the categories, as in the template list. */
const CATEGORIES: readonly Category[] = [
  'TENANT',
  'CONTACT',
  'CONTRACTOR',
  'RENT_INCREASE',
  'GENERAL',
  'PERMISSION',
  'SALE',
  'SALE_CONSENT',
  'DEPOSIT',
  'CIRCULAR',
];

/**
 * The standard templates in the setup assistant (requirement 222, L49): the shipped letter templates in the
 * organization's letter language, grouped by category, each with a switch. Switching sets all language versions of the
 * template (decision 638); own templates are not listed.
 */
@Component({
  selector: 'ot-setup-templates',
  imports: [MatSlideToggleModule, TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section data-testid="setup-templates" *transloco="let t">
      <h2>{{ t('setup.steps.TEMPLATES.standard') }}</h2>
      <p class="hint">{{ t('setup.steps.TEMPLATES.standardHint') }}</p>
      @for (group of groups(); track group.category) {
        <h3>{{ t('letters.categories.' + group.category) }}</h3>
        <ul>
          @for (template of group.templates; track template.code) {
            <li>
              <mat-slide-toggle
                [checked]="active(template)"
                [disabled]="!canEdit() || busy() === template.code"
                [attr.data-testid]="'setup-template-' + template.code"
                (change)="toggle(template, $event.checked)"
                >{{ template.name }}</mat-slide-toggle
              >
            </li>
          }
        </ul>
      }
    </section>
  `,
  styles: `
    .hint {
      margin-top: 0;
      color: var(--mat-sys-on-surface-variant);
    }
    h3 {
      margin: var(--ot-space-3) 0 var(--ot-space-1);
    }
    ul {
      list-style: none;
      margin: 0;
      padding: 0;
    }
    li {
      padding: var(--ot-space-1) 0;
    }
  `,
})
export class SetupTemplates {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  protected readonly canEdit = inject(CurrentUserService).canEditTemplates;

  private readonly templates = resource({ loader: () => this.api.invoke(listLetterTemplates) });
  private readonly organization = resource({ loader: () => this.api.invoke(getOrganization) });
  /** Switches changed here, by template code, until the list is loaded again. */
  private readonly changed = signal<Record<string, boolean>>({});
  protected readonly busy = signal<string | null>(null);

  protected readonly groups = computed(() => {
    if (!this.templates.hasValue() || !this.organization.hasValue()) {
      return [];
    }
    const language = this.organization.value().language === 'en' ? 'en' : 'de';
    const shipped = this.templates
      .value()
      .filter((template) => template.code && template.language === language);
    return CATEGORIES.map((category) => ({
      category,
      templates: shipped
        .filter((template) => template.category === category)
        .sort((a, b) => a.name.localeCompare(b.name)),
    })).filter((group) => group.templates.length > 0);
  });

  protected active(template: LetterTemplateResponse): boolean {
    return this.changed()[template.code!] ?? template.active;
  }

  protected async toggle(template: LetterTemplateResponse, active: boolean): Promise<void> {
    const code = template.code!;
    this.busy.set(code);
    this.changed.update((changed) => ({ ...changed, [code]: active }));
    try {
      await this.api.invoke(setShippedLetterTemplateActive, { code, body: { active } });
    } catch (error) {
      this.changed.update((changed) => ({ ...changed, [code]: !active }));
      this.feedback.failed(error, undefined, () => this.templates.reload());
    } finally {
      this.busy.set(null);
    }
  }
}
