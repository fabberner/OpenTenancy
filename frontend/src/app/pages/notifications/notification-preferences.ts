import {
  ChangeDetectionStrategy,
  Component,
  Injectable,
  computed,
  inject,
  signal,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import {
  MAT_DIALOG_DATA,
  MatDialog,
  MatDialogModule,
  MatDialogRef,
} from '@angular/material/dialog';
import { TranslocoDirective } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';

import {
  Api,
  PreferenceResponse,
  getNotificationDefaults,
  getNotificationPreferences,
  setNotificationDefaults,
  setNotificationPreferences,
} from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { PaperlessStatus } from '../paperless/paperless-status';
import {
  DELIVERIES,
  Delivery,
  NOTIFICATION_KINDS,
  availableKinds,
  NotificationKind,
} from '../../core/notifications/notification-kinds';
import { dialogSize } from '../../core/dialog/dialog-size';

/** Whose choices: the user's own, or the organization's defaults (administrators). */
export type PreferencesMode = 'own' | 'defaults';

interface PreferencesData {
  readonly mode: PreferencesMode;
  readonly current: readonly PreferenceResponse[];
}

/**
 * Per occasion: an email right away, in the daily summary at 7:00 or not at all; the bell always shows them
 * (requirement 143, decision 382).
 */
@Component({
  selector: 'ot-notification-preferences-dialog',
  imports: [MatButtonModule, MatButtonToggleModule, MatDialogModule, TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>
        {{
          t(
            data.mode === 'own'
              ? 'notifications.preferences.title'
              : 'notifications.preferences.defaultsTitle'
          )
        }}
      </h2>
      <mat-dialog-content>
        <p class="hint">
          {{
            t(
              data.mode === 'own'
                ? 'notifications.preferences.hint'
                : 'notifications.preferences.defaultsHint'
            )
          }}
        </p>
        <table class="preferences" data-testid="notification-preferences">
          <thead>
            <tr>
              <th scope="col">{{ t('notifications.kind') }}</th>
              <th scope="col">{{ t('notifications.preferences.email') }}</th>
            </tr>
          </thead>
          <tbody>
            @for (kind of kinds(); track kind) {
              <tr>
                <th scope="row" [id]="'pref-' + kind">
                  {{ t('notifications.kindNames.' + kind) }}
                </th>
                <td>
                  <mat-button-toggle-group
                    hideSingleSelectionIndicator
                    [value]="choices()[kind]"
                    (change)="choose(kind, $event.value)"
                    [attr.aria-labelledby]="'pref-' + kind"
                    [attr.data-testid]="'pref-' + kind"
                  >
                    @for (delivery of deliveries; track delivery) {
                      <mat-button-toggle
                        [value]="delivery"
                        [attr.data-testid]="'pref-' + kind + '-' + delivery"
                        >{{ t('notifications.deliveries.' + delivery) }}</mat-button-toggle
                      >
                    }
                  </mat-button-toggle-group>
                </td>
              </tr>
            }
          </tbody>
        </table>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
        <button
          matButton="filled"
          type="button"
          data-testid="notification-preferences-save"
          [disabled]="saving()"
          (click)="save()"
        >
          {{ t('common.save') }}
        </button>
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
    .preferences {
      border-collapse: collapse;
      width: 100%;
    }
    .preferences th,
    .preferences td {
      padding: var(--ot-space-2) var(--ot-space-2) var(--ot-space-2) 0;
      text-align: left;
      vertical-align: middle;
    }
    .preferences tbody th {
      font: var(--mat-sys-body-medium);
    }
    .preferences thead th {
      font: var(--mat-sys-label-medium);
      color: var(--mat-sys-on-surface-variant);
    }
    mat-button-toggle-group {
      --mat-standard-button-toggle-height: 36px;
    }
  `,
})
export class NotificationPreferencesDialog {
  protected readonly data = inject<PreferencesData>(MAT_DIALOG_DATA);
  private readonly ref = inject<MatDialogRef<NotificationPreferencesDialog, boolean>>(MatDialogRef);
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly paperless = inject(PaperlessStatus);
  protected readonly kinds = computed(() => availableKinds(this.paperless.connected()));
  protected readonly deliveries = DELIVERIES;
  protected readonly saving = signal(false);
  protected readonly choices = signal<Record<NotificationKind, Delivery>>(
    Object.fromEntries(this.data.current.map((p) => [p.kind, p.delivery])) as Record<
      NotificationKind,
      Delivery
    >,
  );

  protected choose(kind: NotificationKind, delivery: Delivery): void {
    this.choices.update((choices) => ({ ...choices, [kind]: delivery }));
  }

  protected async save(): Promise<void> {
    this.saving.set(true);
    const body = {
      preferences: NOTIFICATION_KINDS.map((kind) => ({ kind, delivery: this.choices()[kind] })),
    };
    try {
      await this.api.invoke(
        this.data.mode === 'own' ? setNotificationPreferences : setNotificationDefaults,
        { body },
      );
      this.feedback.saved();
      this.ref.close(true);
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.ref.close(false));
    } finally {
      this.saving.set(false);
    }
  }
}

/** Opens the preferences: from the user menu and the notifications page (own), the organization settings (defaults). */
@Injectable({ providedIn: 'root' })
export class NotificationPreferences {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);

  async edit(mode: PreferencesMode): Promise<boolean> {
    const current =
      mode === 'own'
        ? await this.api.invoke(getNotificationPreferences)
        : await this.api.invoke(getNotificationDefaults);
    const saved = await firstValueFrom(
      this.dialog
        .open<NotificationPreferencesDialog, PreferencesData, boolean>(
          NotificationPreferencesDialog,
          {
            data: { mode, current },
            ...dialogSize('m'),
          },
        )
        .afterClosed(),
    );
    return saved === true;
  }
}
