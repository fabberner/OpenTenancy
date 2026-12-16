import {
  ChangeDetectionStrategy,
  Component,
  effect,
  inject,
  input,
  resource,
  signal,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { TranslocoDirective } from '@jsverse/transloco';

import {
  Api,
  CostTypeResponse,
  getDefaultStatementPositions,
  resetDefaultStatementPositions,
  saveDefaultStatementPositions,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { confirm } from '../../core/dialog/confirm-dialog';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { HelpLink } from '../../help/help-link';
import {
  EditablePosition,
  editable,
  positionsComplete,
  positionsRequest,
} from './statement-positions';
import { StatementPositionsEditor } from './statement-positions-editor';
import { Notice } from '../../core/layout/notice';

/** Settings › Cost types › Statement positions: the default of all properties (requirement 074). */
@Component({
  selector: 'ot-statement-positions-settings',
  imports: [Notice, HelpLink, MatButtonModule, StatementPositionsEditor, TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; read: 'statementPositions'">
      <div class="ot-title">
        <h2>{{ t('title') }}</h2>
        <ot-help-link chapter="cost-types" anchor="positions" />
      </div>
      <p class="hint">{{ t('intro') }}</p>
      @if (defaults.error()) {
        <ot-notice tone="error" role="alert">{{ t('loadFailed') }}</ot-notice>
      }
      @if (defaults.hasValue()) {
        @if (!defaults.value().defaultStored) {
          <p class="hint" data-testid="positions-preset">{{ t('preset') }}</p>
        }
        <ot-statement-positions-editor
          [(positions)]="positions"
          [costTypes]="costTypes()"
          [editable]="canEdit"
        />
        @if (canEdit) {
          <div class="actions">
            <button
              matButton="filled"
              type="button"
              [disabled]="busy()"
              (click)="save()"
              data-testid="positions-save"
            >
              {{ t('save') }}
            </button>
            @if (defaults.value().defaultStored) {
              <button
                matButton
                type="button"
                [disabled]="busy()"
                (click)="reset()"
                data-testid="positions-reset"
              >
                {{ t('reset') }}
              </button>
            }
          </div>
          @if (incomplete()) {
            <ot-notice tone="error" role="alert">{{ t('nameMissing') }}</ot-notice>
          }
        }
      }
    </ng-container>
  `,
  styles: `
    .actions {
      display: flex;
      flex-wrap: wrap;
      gap: var(--ot-space-2);
      margin-top: var(--ot-space-3);
    }
  `,
})
export class StatementPositionsSettings {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly feedback = inject(SaveFeedback);

  readonly costTypes = input.required<readonly CostTypeResponse[]>();

  protected readonly canEdit = inject(CurrentUserService).canEditAccountingSettings();
  protected readonly defaults = resource({
    loader: () => this.api.invoke(getDefaultStatementPositions),
  });
  protected readonly positions = signal<EditablePosition[]>([]);
  protected readonly busy = signal(false);
  protected readonly incomplete = signal(false);

  constructor() {
    effect(() => {
      if (this.defaults.hasValue()) {
        this.positions.set(editable(this.defaults.value().positions));
      }
    });
  }

  protected async save(): Promise<void> {
    this.incomplete.set(!positionsComplete(this.positions()));
    if (this.incomplete()) {
      return;
    }
    await this.run(() =>
      this.api.invoke(saveDefaultStatementPositions, { body: positionsRequest(this.positions()) }),
    );
  }

  protected async reset(): Promise<void> {
    const confirmed = await confirm(this.dialog, {
      titleKey: 'statementPositions.resetTitle',
      messageKey: 'statementPositions.resetMessage',
      confirmKey: 'statementPositions.reset',
    });
    if (confirmed) {
      await this.run(() => this.api.invoke(resetDefaultStatementPositions));
    }
  }

  private async run(action: () => Promise<unknown>): Promise<void> {
    this.busy.set(true);
    try {
      await action();
      this.feedback.saved();
      this.defaults.reload();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.defaults.reload());
    } finally {
      this.busy.set(false);
    }
  }
}
