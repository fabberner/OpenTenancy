import { ChangeDetectionStrategy, Component, inject, resource } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatMenuModule } from '@angular/material/menu';
import { MatTableModule } from '@angular/material/table';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';

import {
  Api,
  ChecklistTemplateResponse,
  createChecklistTemplate,
  deleteChecklistTemplate,
  listChecklistTemplates,
  resetChecklistTemplate,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { confirm } from '../../core/dialog/confirm-dialog';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { HelpLink } from '../../help/help-link';
import { ChecklistDialog, ChecklistDialogData } from './checklist-dialog';
import { dialogSize } from '../../core/dialog/dialog-size';
import { PageHeader } from '../../core/layout/page-header';

/**
 * Settings › Checklists (requirement 179, decision 494): the shipped "General inspection" and own checklists of site
 * inspections; administrators change, copy and reset them.
 */
@Component({
  selector: 'ot-checklists-page',
  imports: [
    PageHeader,
    HelpLink,
    MatButtonModule,
    MatIconModule,
    MatMenuModule,
    MatTableModule,
    MatTooltipModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrls: ['../properties/property-list-page.scss'],
  template: `
    <ng-container *transloco="let t">
      <ot-page-header>
        <div class="ot-title">
          <h1>{{ t('checklists.title') }}</h1>
          <ot-help-link chapter="site-inspection" anchor="checklists" />
        </div>
      </ot-page-header>
      <p class="intro">{{ t('checklists.intro') }}</p>
      <table
        mat-table
        class="table"
        [dataSource]="templates.value() ?? []"
        data-testid="checklists"
      >
        <ng-container matColumnDef="name">
          <th mat-header-cell *matHeaderCellDef>{{ t('checklists.name') }}</th>
          <td mat-cell *matCellDef="let c">
            <a
              href=""
              (click)="$event.preventDefault(); edit(c)"
              [attr.data-testid]="'checklist-link-' + c.id"
              >{{ c.name }}</a
            >
          </td>
        </ng-container>
        <ng-container matColumnDef="language">
          <th mat-header-cell *matHeaderCellDef>{{ t('checklists.language') }}</th>
          <td mat-cell *matCellDef="let c">{{ t('language.' + c.language) }}</td>
        </ng-container>
        <ng-container matColumnDef="points">
          <th mat-header-cell *matHeaderCellDef>{{ t('checklists.points') }}</th>
          <td mat-cell *matCellDef="let c">
            {{
              t('checklists.sectionsAndPoints', { sections: c.sections.length, points: c.points })
            }}
          </td>
        </ng-container>
        <ng-container matColumnDef="state">
          <th mat-header-cell *matHeaderCellDef>{{ t('checklists.state') }}</th>
          <td mat-cell *matCellDef="let c">
            {{ t(c.shipped ? 'checklists.shipped' : 'checklists.own') }}
          </td>
        </ng-container>
        <ng-container matColumnDef="actions">
          <th mat-header-cell *matHeaderCellDef></th>
          <td mat-cell *matCellDef="let c" class="row-actions">
            @if (currentUser.canDesignTemplates()) {
              <button
                matIconButton
                type="button"
                [matMenuTriggerFor]="menu"
                [attr.aria-label]="t('checklists.more')"
                [matTooltip]="t('checklists.more')"
                [attr.data-testid]="'checklist-menu-' + c.id"
              >
                <mat-icon>more_vert</mat-icon>
              </button>
              <mat-menu #menu="matMenu">
                <button
                  mat-menu-item
                  type="button"
                  (click)="copy(c)"
                  [attr.data-testid]="'checklist-copy-' + c.id"
                >
                  <mat-icon>content_copy</mat-icon>{{ t('checklists.copy') }}
                </button>
                @if (c.shipped) {
                  <button
                    mat-menu-item
                    type="button"
                    (click)="reset(c)"
                    [attr.data-testid]="'checklist-reset-' + c.id"
                  >
                    <mat-icon>restart_alt</mat-icon>{{ t('checklists.reset') }}
                  </button>
                } @else {
                  <button mat-menu-item type="button" (click)="remove(c)">
                    <mat-icon>delete</mat-icon>{{ t('common.delete') }}
                  </button>
                }
              </mat-menu>
            }
          </td>
        </ng-container>
        <tr mat-header-row *matHeaderRowDef="columns"></tr>
        <tr mat-row *matRowDef="let c; columns: columns"></tr>
      </table>
    </ng-container>
  `,
  styles: `
    .intro {
      color: var(--mat-sys-on-surface-variant);
      max-width: 48rem;
    }
    .row-actions {
      text-align: right;
    }
  `,
})
export class ChecklistsPage {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly feedback = inject(SaveFeedback);
  private readonly transloco = inject(TranslocoService);
  protected readonly currentUser = inject(CurrentUserService);

  protected readonly templates = resource({
    loader: () => this.api.invoke(listChecklistTemplates, {}),
  });
  protected readonly columns = ['name', 'language', 'points', 'state', 'actions'];

  protected async edit(template: ChecklistTemplateResponse): Promise<void> {
    const saved = await firstValueFrom(
      this.dialog
        .open<ChecklistDialog, ChecklistDialogData, boolean>(ChecklistDialog, {
          data: { template, readOnly: !this.currentUser.canDesignTemplates() },
          ...dialogSize('l'),
        })
        .afterClosed(),
    );
    if (saved) {
      this.templates.reload();
    }
  }

  protected async copy(template: ChecklistTemplateResponse): Promise<void> {
    try {
      const copy = await this.api.invoke(createChecklistTemplate, {
        body: {
          name: this.transloco
            .translate('checklists.copyName', { name: template.name })
            .slice(0, 200),
          language: template.language,
          sections: template.sections,
        },
      });
      this.templates.reload();
      await this.edit(copy);
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.templates.reload());
    }
  }

  protected async reset(template: ChecklistTemplateResponse): Promise<void> {
    if (
      !(await confirm(this.dialog, {
        titleKey: 'checklists.reset',
        messageKey: 'checklists.resetText',
        confirmKey: 'checklists.reset',
      }))
    ) {
      return;
    }
    try {
      await this.api.invoke(resetChecklistTemplate, {
        id: template.id,
        body: { version: template.version },
      });
      this.feedback.saved();
      this.templates.reload();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.templates.reload());
    }
  }

  protected async remove(template: ChecklistTemplateResponse): Promise<void> {
    if (
      !(await confirm(this.dialog, {
        titleKey: 'checklists.delete',
        messageKey: 'checklists.deleteText',
        messageParams: { name: template.name },
        confirmKey: 'common.delete',
      }))
    ) {
      return;
    }
    try {
      await this.api.invoke(deleteChecklistTemplate, {
        id: template.id,
        version: template.version,
      });
      this.templates.reload();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.templates.reload());
    }
  }
}
