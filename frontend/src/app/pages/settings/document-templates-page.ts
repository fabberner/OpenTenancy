import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, inject, resource } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatChipsModule } from '@angular/material/chips';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { RouterLink } from '@angular/router';
import { TranslocoDirective } from '@jsverse/transloco';

import { Api, DocumentTemplateSummaryResponse, listDocumentTemplates } from '../../api';
import { HelpLink } from '../../help/help-link';
import { Flag } from '../../core/i18n/flag';
import { Status } from '../../core/status/status';
import { PageHeader } from '../../core/layout/page-header';

/** Groups of the list in their order. */
export const TEMPLATE_GROUPS = ['LETTERS', 'WEG', 'PROTOCOLS', 'CONTRACTS', 'EMAILS'] as const;

/** The templates of one group, in the order of the backend. */
export function byGroup(
  templates: readonly DocumentTemplateSummaryResponse[],
): { group: string; templates: DocumentTemplateSummaryResponse[] }[] {
  return TEMPLATE_GROUPS.map((group) => ({
    group,
    templates: templates.filter((t) => t.group === group),
  })).filter((g) => g.templates.length > 0);
}

/**
 * The document templates of the organization (requirement 056): every generated document with its purpose and the
 * status per language – shipped, changed, a newer shipped version, or needs fixing.
 */
@Component({
  selector: 'ot-document-templates-page',
  imports: [
    PageHeader,
    Status,
    Flag,
    DatePipe,
    HelpLink,
    MatButtonModule,
    MatChipsModule,
    MatIconModule,
    MatProgressBarModule,
    RouterLink,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styles: `
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
    h2 {
      font: var(--mat-sys-title-medium);
      margin: var(--ot-space-5) 0 var(--ot-space-2);
    }
    .list {
      display: flex;
      flex-direction: column;
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--mat-sys-corner-medium);
    }
    .row {
      display: grid;
      grid-template-columns: minmax(0, 1fr) auto;
      gap: var(--ot-space-2) var(--ot-space-4);
      align-items: center;
      padding: var(--ot-space-3) var(--ot-space-4);
      border-top: 1px solid var(--mat-sys-outline-variant);
      color: inherit;
      text-decoration: none;
    }
    .row:first-child {
      border-top: none;
    }
    .row:hover {
      background: var(--mat-sys-surface-container-low);
    }
    .name {
      font: var(--mat-sys-title-small);
    }
    .purpose,
    .changed {
      font: var(--mat-sys-body-small);
      color: var(--mat-sys-on-surface-variant);
    }
  `,
  template: `
    <ng-container *transloco="let t">
      <ot-page-header
        ><div class="ot-title">
          <h1>{{ t('templates.documents.title') }}</h1>
          <ot-help-link chapter="templates" anchor="documents" /></div
      ></ot-page-header>
      <p class="hint">{{ t('templates.documents.hint') }}</p>
      @if (templates.isLoading()) {
        <mat-progress-bar mode="indeterminate" />
      }
      @for (group of groups(); track group.group) {
        <h2>{{ t('templates.groups.' + group.group) }}</h2>
        <div class="list" [attr.data-testid]="'template-group-' + group.group">
          @for (template of group.templates; track template.type) {
            @for (language of template.languages; track language.language) {
              <a
                class="row"
                [routerLink]="['/settings/templates', template.type, language.language]"
                [attr.data-testid]="'document-template-' + template.type + '-' + language.language"
              >
                <div>
                  <div class="name">
                    {{ t('templates.types.' + template.type + '.name') }} ·
                    <ot-flag [language]="language.language" />{{
                      t('languages.' + language.language)
                    }}
                  </div>
                  <div class="purpose">
                    {{ t('templates.types.' + template.type + '.purpose') }}
                  </div>
                  @if (language.updatedAt) {
                    <div class="changed">
                      @if (language.updatedBy) {
                        {{
                          t('templates.documents.changedBy', {
                            date: language.updatedAt | date: 'shortDate',
                            name: language.updatedBy,
                          })
                        }}
                      } @else {
                        {{
                          t('templates.documents.changedOn', {
                            date: language.updatedAt | date: 'shortDate',
                          })
                        }}
                      }
                    </div>
                  }
                </div>
                <mat-chip-set>
                  <ot-status
                    [value]="language.status"
                    [hint]="t('templates.statusHints.' + language.status)"
                    [attr.data-testid]="
                      'template-status-' + template.type + '-' + language.language
                    "
                    >{{ t('templates.status.' + language.status) }}</ot-status
                  >
                </mat-chip-set>
              </a>
            }
          }
        </div>
      }
    </ng-container>
  `,
})
export class DocumentTemplatesPage {
  private readonly api = inject(Api);
  protected readonly templates = resource({ loader: () => this.api.invoke(listDocumentTemplates) });
  protected readonly groups = computed(() =>
    this.templates.hasValue() ? byGroup(this.templates.value()) : [],
  );
}
