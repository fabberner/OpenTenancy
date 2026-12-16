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
import { MatRadioModule } from '@angular/material/radio';
import { RouterLink } from '@angular/router';
import { TranslocoDirective } from '@jsverse/transloco';

import {
  Api,
  getPropertyStatementPositions,
  listCostTypes,
  savePropertyStatementPositions,
  usePropertyDefaultStatementPositions,
} from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { HelpLink } from '../../help/help-link';
import {
  EditablePosition,
  editable,
  positionsComplete,
  positionsRequest,
} from './statement-positions';
import { StatementPositionsEditor } from './statement-positions-editor';
import { SectionHeader } from '../../core/layout/section-header';
import { Notice } from '../../core/layout/notice';

/**
 * Property › Utility costs › Statement positions (requirement 074): the default, or own positions as a
 * copy of it; positions whose cost types use different keys are marked.
 */
@Component({
  selector: 'ot-property-statement-positions',
  imports: [
    Notice,
    SectionHeader,
    HelpLink,
    MatButtonModule,
    MatRadioModule,
    RouterLink,
    StatementPositionsEditor,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: '../properties/property-detail-page.scss',
  template: `
    <section
      class="card"
      data-testid="property-positions"
      *transloco="let t; read: 'statementPositions'"
    >
      <ot-section-header>
        <div class="ot-title">
          <h2>{{ t('title') }}</h2>
          <ot-help-link chapter="cost-types" anchor="positions" />
        </div>
      </ot-section-header>
      @if (current.hasValue() && costTypes.hasValue()) {
        @let c = current.value();
        <mat-radio-group
          [value]="c.own"
          [disabled]="!canEdit() || busy()"
          (change)="choose($event.value)"
          [attr.aria-label]="t('title')"
          class="choice"
        >
          <mat-radio-button [value]="false" data-testid="positions-use-default">
            {{ t('useDefault') }}
          </mat-radio-button>
          <mat-radio-button [value]="true" data-testid="positions-own">
            {{ t('own') }}
          </mat-radio-button>
        </mat-radio-group>
        @if (c.own) {
          <p class="hint" data-testid="positions-differ">{{ t('differs') }}</p>
        } @else {
          <p class="hint">
            {{ t('defaultHint') }}
            <a routerLink="/settings/cost-types">{{ t('settingsLink') }}</a>
          </p>
        }
        @if (hasInconsistent()) {
          <ot-notice tone="error" role="alert" data-testid="positions-warning">
            {{ t('inconsistentHint') }}
          </ot-notice>
        }
        <ot-statement-positions-editor
          [(positions)]="positions"
          [costTypes]="costTypes.value()"
          [editable]="canEdit() && c.own"
        />
        @if (canEdit() && c.own) {
          <div class="actions">
            <button
              matButton="filled"
              type="button"
              [disabled]="busy()"
              (click)="save()"
              data-testid="property-positions-save"
            >
              {{ t('save') }}
            </button>
          </div>
          @if (incomplete()) {
            <ot-notice tone="error" role="alert">{{ t('nameMissing') }}</ot-notice>
          }
        }
      }
    </section>
  `,
  styles: `
    .choice {
      display: flex;
      flex-wrap: wrap;
      gap: var(--ot-space-4);
    }
    .actions {
      margin-top: var(--ot-space-3);
    }
  `,
})
export class PropertyStatementPositions {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);

  readonly propertyId = input.required<number>();
  readonly canEdit = input.required<boolean>();

  protected readonly costTypes = resource({ loader: () => this.api.invoke(listCostTypes) });
  protected readonly current = resource({
    params: () => ({ propertyId: this.propertyId() }),
    loader: ({ params }) => this.api.invoke(getPropertyStatementPositions, params),
  });
  protected readonly positions = signal<EditablePosition[]>([]);
  protected readonly busy = signal(false);
  protected readonly incomplete = signal(false);

  constructor() {
    effect(() => {
      if (this.current.hasValue()) {
        this.positions.set(editable(this.current.value().positions));
      }
    });
  }

  protected hasInconsistent(): boolean {
    return this.positions().some((p) => p.consistent === false);
  }

  /** Own positions start as a copy of the default; the default removes them. */
  protected async choose(own: boolean): Promise<void> {
    const propertyId = this.propertyId();
    await this.run(() =>
      own
        ? this.api.invoke(savePropertyStatementPositions, {
            propertyId,
            body: positionsRequest(this.positions()),
          })
        : this.api.invoke(usePropertyDefaultStatementPositions, { propertyId }),
    );
  }

  protected async save(): Promise<void> {
    this.incomplete.set(!positionsComplete(this.positions()));
    if (this.incomplete()) {
      return;
    }
    const propertyId = this.propertyId();
    await this.run(() =>
      this.api.invoke(savePropertyStatementPositions, {
        propertyId,
        body: positionsRequest(this.positions()),
      }),
    );
  }

  private async run(action: () => Promise<unknown>): Promise<void> {
    this.busy.set(true);
    try {
      await action();
      this.feedback.saved();
      this.current.reload();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.current.reload());
    } finally {
      this.busy.set(false);
    }
  }
}
