import { ChangeDetectionStrategy, Component, inject, resource } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatTableModule } from '@angular/material/table';
import { RouterLink } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { toSignal } from '@angular/core/rxjs-interop';

import { Api, listProcessTemplates } from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { HelpLink } from '../../help/help-link';
import { Status } from '../../core/status/status';
import { PageHeader } from '../../core/layout/page-header';

/** Settings › Process templates (requirement 062): shipped, changed and own templates. */
@Component({
  selector: 'ot-process-templates-page',
  imports: [
    PageHeader,
    Status,
    HelpLink,
    MatButtonModule,
    MatIconModule,
    MatTableModule,
    RouterLink,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrls: ['../properties/property-list-page.scss'],
  template: `
    <ng-container *transloco="let t">
      <ot-page-header>
        <div class="ot-title">
          <h1>{{ t('processes.templates.title') }}</h1>
          <ot-help-link chapter="processes" anchor="templates" />
        </div>
        <ng-container ngProjectAs="[pageHeaderActions]">
          @if (currentUser.canEditProcessTemplates()) {
            <a
              matButton="filled"
              routerLink="/settings/process-templates/new"
              data-testid="process-template-new"
            >
              <mat-icon>add</mat-icon>{{ t('processes.templates.new') }}
            </a>
          }
        </ng-container>
      </ot-page-header>
      <table
        mat-table
        class="table"
        [dataSource]="templates.hasValue() ? templates.value() : []"
        data-testid="process-templates"
      >
        <ng-container matColumnDef="name">
          <th mat-header-cell *matHeaderCellDef>{{ t('processes.templates.name') }}</th>
          <td mat-cell *matCellDef="let tpl">
            <a
              [routerLink]="['/settings/process-templates', tpl.code]"
              [attr.data-testid]="'process-template-link-' + tpl.code"
            >
              {{ tpl.name }}
            </a>
            @if (tpl.description) {
              <div class="hint">{{ tpl.description }}</div>
            }
          </td>
        </ng-container>
        <ng-container matColumnDef="object">
          <th mat-header-cell *matHeaderCellDef>{{ t('processes.templates.objectType') }}</th>
          <td mat-cell *matCellDef="let tpl">{{ t('processes.objectTypes.' + tpl.objectType) }}</td>
        </ng-container>
        <ng-container matColumnDef="steps">
          <th mat-header-cell *matHeaderCellDef>{{ t('processes.templates.steps') }}</th>
          <td mat-cell *matCellDef="let tpl">{{ tpl.steps.length }}</td>
        </ng-container>
        <ng-container matColumnDef="state">
          <th mat-header-cell *matHeaderCellDef>{{ t('processes.templates.state') }}</th>
          <td mat-cell *matCellDef="let tpl">
            <ot-status
              [tone]="tpl.changed ? 'warning' : 'neutral'"
              [attr.data-testid]="'process-template-state-' + tpl.code"
            >
              {{ t('processes.templates.states.' + state(tpl)) }}
            </ot-status>
            @if (tpl.newerShipped) {
              <div class="hint">{{ t('processes.templates.newerShipped') }}</div>
            }
          </td>
        </ng-container>
        <tr mat-header-row *matHeaderRowDef="columns"></tr>
        <tr mat-row *matRowDef="let tpl; columns: columns"></tr>
      </table>
    </ng-container>
  `,
  styles: `
    .spacer {
      flex: 1;
    }
  `,
})
export class ProcessTemplatesPage {
  private readonly api = inject(Api);
  private readonly transloco = inject(TranslocoService);
  protected readonly currentUser = inject(CurrentUserService);
  private readonly language = toSignal(this.transloco.langChanges$, {
    initialValue: this.transloco.getActiveLang(),
  });

  protected readonly templates = resource({
    params: () => ({ language: this.language() }),
    loader: ({ params }) => this.api.invoke(listProcessTemplates, params),
  });
  protected readonly columns = ['name', 'object', 'steps', 'state'];

  protected state(tpl: { shipped: boolean; changed: boolean }): string {
    if (!tpl.shipped) {
      return 'OWN';
    }
    return tpl.changed ? 'CHANGED' : 'SHIPPED';
  }
}
