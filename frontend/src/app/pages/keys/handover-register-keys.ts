import { ChangeDetectionStrategy, Component, inject, input, resource, signal } from '@angular/core';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';

import { Api } from '../../api/api';
import { chooseHandoverRegisterKeys } from '../../api/fn/keys/choose-handover-register-keys';
import { getHandoverRegisterKeys } from '../../api/fn/keys/get-handover-register-keys';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { Notice } from '../../core/layout/notice';

/**
 * The register keys a handover protocol hands over (requirement 176, decision 479): at move-in keys in stock, at
 * move-out the keys of the lease; completing the protocol issues or takes them back.
 */
@Component({
  selector: 'ot-handover-register-keys',
  imports: [Notice, MatCheckboxModule, MatIconModule, TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      @if (loaded(); as k) {
        @if (k.available?.length) {
          <div class="register" data-testid="handover-register-keys">
            <p class="hint">
              {{ k.moveIn ? t('keys.handoverIssue') : t('keys.handoverReturn') }}
            </p>
            @for (key of k.available; track key.id) {
              <mat-checkbox
                [checked]="k.chosen.includes(key.id)"
                [disabled]="readOnly() || busy()"
                (change)="toggle(k.chosen, key.id)"
                [attr.data-testid]="'handover-register-key-' + key.id"
              >
                {{ key.keyTypeName }} {{ key.number }}
              </mat-checkbox>
            }
            @if (k.notReturned?.length) {
              <ot-notice tone="warning" role="status" data-testid="handover-keys-not-returned"
                >{{ t('keys.notReturned', { count: k.notReturned.length }) }}
              </ot-notice>
            }
          </div>
        }
      }
    </ng-container>
  `,
  styles: `
    .register {
      display: flex;
      flex-direction: column;
      align-items: flex-start;
      margin-bottom: var(--ot-space-2);
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
      margin: 0;
    }
  `,
})
export class HandoverRegisterKeys {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);

  readonly protocolId = input.required<number>();
  readonly readOnly = input(false);
  protected readonly busy = signal(false);

  protected readonly keys = resource({
    params: () => ({ protocolId: this.protocolId() }),
    loader: ({ params }) => this.api.invoke(getHandoverRegisterKeys, params),
  });

  protected readonly loaded = () => (this.keys.hasValue() ? this.keys.value() : null);

  protected async toggle(chosen: readonly number[], id: number): Promise<void> {
    const keyIds = chosen.includes(id) ? chosen.filter((k) => k !== id) : [...chosen, id];
    this.busy.set(true);
    try {
      const result = await this.api.invoke(chooseHandoverRegisterKeys, {
        protocolId: this.protocolId(),
        body: { keyIds },
      });
      this.keys.set(result);
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.keys.reload());
    } finally {
      this.busy.set(false);
    }
  }
}
