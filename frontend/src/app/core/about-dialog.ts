import { ChangeDetectionStrategy, Component, computed, inject, resource } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule } from '@angular/material/dialog';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { RouterLink } from '@angular/router';
import { TranslocoDirective, TranslocoPipe } from '@jsverse/transloco';

import { Api } from '../api/api';
import { getPortalMe } from '../api/fn/portal/get-portal-me';
import { getSystemAbout } from '../api/fn/system/get-system-about';
import { CurrentUserService } from './auth/current-user.service';
import { DONATION_URL, donationsAllowed } from './donation/donation';

/** The product website, the same for every installation. */
export const WEBSITE_URL = 'https://opentenancy.org';

/** Where the third-party notices are: the help of the staff area or of the portal. */
export interface AboutDialogData {
  readonly licensesPath: string;
  /** Opened in the portal: the donation link is then only for owners (decision 582). */
  readonly portal?: boolean;
}

/**
 * "About" in "Your menu" (requirement 101): version, license and the source of the running version (AGPL-3.0 § 13),
 * the product website, a note that OpenTenancy is a hobby project (decision 581) and the third-party notices.
 */
@Component({
  selector: 'ot-about-dialog',
  imports: [
    MatButtonModule,
    MatDialogModule,
    MatProgressBarModule,
    RouterLink,
    TranslocoDirective,
    TranslocoPipe,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; read: 'about'">
      <h2 mat-dialog-title>{{ t('title') }}</h2>
      <mat-dialog-content>
        <p class="subtitle" data-testid="about-subtitle">{{ 'app.subtitle' | transloco }}</p>
        @if (about.isLoading()) {
          <mat-progress-bar mode="indeterminate" />
        }
        @if (about.hasValue()) {
          <dl class="facts" data-testid="about">
            <dt>{{ t('version') }}</dt>
            <dd data-testid="about-version">{{ about.value().version }}</dd>
            <dt>{{ t('license') }}</dt>
            <dd data-testid="about-license">
              {{ about.value().license === 'AGPL-3.0-only' ? t('agpl') : about.value().license }}
            </dd>
            <dt>{{ t('source') }}</dt>
            <dd>
              <a
                [href]="about.value().sourceUrl"
                target="_blank"
                rel="noopener noreferrer"
                data-testid="about-source"
                >{{ about.value().sourceUrl }}</a
              >
            </dd>
            <dt>{{ t('website') }}</dt>
            <dd>
              <a
                [href]="websiteUrl"
                target="_blank"
                rel="noopener noreferrer"
                data-testid="about-website"
                >{{ websiteUrl }}</a
              >
            </dd>
            @if (showDonation()) {
              <dt>{{ 'donation.support' | transloco }}</dt>
              <dd>
                <a
                  [href]="donationUrl"
                  target="_blank"
                  rel="noopener noreferrer"
                  data-testid="about-donation"
                  >{{ 'donation.donate' | transloco }}</a
                >
              </dd>
            }
          </dl>
          <p class="hint">{{ t('sourceHint') }}</p>
        }
        <p class="hint" data-testid="about-maintenance">{{ t('maintenance') }}</p>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <a
          matButton
          [routerLink]="data.licensesPath"
          mat-dialog-close
          data-testid="about-licenses"
          >{{ t('notices') }}</a
        >
        <button matButton="filled" type="button" mat-dialog-close>{{ t('close') }}</button>
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .facts {
      display: grid;
      grid-template-columns: max-content 1fr;
      gap: var(--ot-space-2) var(--ot-space-4);
      margin: 0 0 var(--ot-space-4);
    }
    dt {
      color: var(--mat-sys-on-surface-variant);
    }
    dd {
      margin: 0;
      overflow-wrap: anywhere;
    }
    .subtitle {
      margin-top: 0;
      color: var(--mat-sys-on-surface-variant);
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class AboutDialog {
  private readonly api = inject(Api);
  protected readonly data = inject<AboutDialogData>(MAT_DIALOG_DATA);
  private readonly currentUser = inject(CurrentUserService);
  protected readonly websiteUrl = WEBSITE_URL;
  protected readonly donationUrl = inject(DONATION_URL);
  private readonly donations = donationsAllowed(this.donationUrl);
  /** Owners in the portal; in the staff area administrators and managers (permission DONATION_NOTICE). */
  private readonly portalOwner = resource({
    params: () => (this.data.portal && this.donations ? true : undefined),
    loader: () => this.api.invoke(getPortalMe).then((me) => me.owner === true),
  });
  protected readonly showDonation = computed(() =>
    this.data.portal
      ? this.portalOwner.hasValue() && this.portalOwner.value()
      : this.donations && this.currentUser.canSeeDonationNotice(),
  );
  protected readonly about = resource({ loader: () => this.api.invoke(getSystemAbout) });
}
