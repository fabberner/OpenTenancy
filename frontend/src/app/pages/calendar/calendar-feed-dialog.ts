import { ChangeDetectionStrategy, Component, inject, resource, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialogModule } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective } from '@jsverse/transloco';

import { Api } from '../../api/api';
import { deleteCalendarFeed } from '../../api/fn/appointments/delete-calendar-feed';
import { getCalendarFeed } from '../../api/fn/appointments/get-calendar-feed';
import { renewCalendarFeed } from '../../api/fn/appointments/renew-calendar-feed';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { HelpLink } from '../../help/help-link';

/**
 * The personal calendar subscription (requirement 177, decisions 484–487, ADR-052): a secret address for Outlook,
 * Google or Apple; renewing invalidates the old one.
 */
@Component({
  selector: 'ot-calendar-feed-dialog',
  imports: [
    HelpLink,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatTooltipModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title class="ot-title">
        {{ t('appointments.feed.title') }}
        <ot-help-link chapter="calendar" anchor="subscribe" />
      </h2>
      <mat-dialog-content>
        <p>{{ t('appointments.feed.intro') }}</p>
        <p class="hint">{{ t('appointments.feed.privacy') }}</p>
        @if (url(); as u) {
          <mat-form-field class="url">
            <mat-label>{{ t('appointments.feed.address') }}</mat-label>
            <input matInput [value]="u" readonly data-testid="feed-url" />
            <button
              matIconButton
              matSuffix
              type="button"
              (click)="copy(u)"
              [attr.aria-label]="t('appointments.feed.copy')"
              [matTooltip]="t('appointments.feed.copy')"
            >
              <mat-icon>content_copy</mat-icon>
            </button>
          </mat-form-field>
          <p class="hint">{{ t('appointments.feed.onlyNow') }}</p>
        } @else if (feed.value()?.active) {
          <p data-testid="feed-active">{{ t('appointments.feed.active') }}</p>
        }
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        @if (feed.value()?.active) {
          <button matButton type="button" (click)="remove()" data-testid="feed-remove">
            {{ t('appointments.feed.remove') }}
          </button>
        }
        <button matButton="filled" type="button" (click)="renew()" data-testid="feed-renew">
          {{ feed.value()?.active ? t('appointments.feed.renew') : t('appointments.feed.create') }}
        </button>
        <button matButton type="button" mat-dialog-close>{{ t('common.close') }}</button>
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .url {
      width: 100%;
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class CalendarFeedDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  protected readonly url = signal<string | null>(null);
  protected readonly feed = resource({ loader: () => this.api.invoke(getCalendarFeed) });

  protected async renew(): Promise<void> {
    try {
      const result = await this.api.invoke(renewCalendarFeed);
      this.url.set(result.url ?? null);
      this.feed.reload();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.feed.reload());
    }
  }

  protected async remove(): Promise<void> {
    try {
      await this.api.invoke(deleteCalendarFeed);
      this.url.set(null);
      this.feed.reload();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.feed.reload());
    }
  }

  protected async copy(url: string): Promise<void> {
    await navigator.clipboard.writeText(url);
  }
}
