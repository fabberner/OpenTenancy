import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';

import type { PublicListingResponse } from '../../api';

/** The listing as the public pages show it (requirement 180): pictures, key data, energy details and contact. */
@Component({
  selector: 'ot-public-listing-view',
  imports: [MatIconModule, TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      @let l = listing();
      <header>
        <p class="organization">{{ l.organization }}</p>
        <h1 data-testid="public-listing-title">{{ l.title }}</h1>
        <p class="address">{{ l.address }}</p>
      </header>
      @if (l.pictureIds.length && token()) {
        <div class="gallery">
          @for (id of l.pictureIds; track id) {
            <img
              [src]="'/api/v1/public/listings/' + token() + '/pictures/' + id"
              alt=""
              loading="lazy"
            />
          }
        </div>
      }
      <dl class="facts" data-testid="public-listing-facts">
        @for (f of l.facts; track f.label) {
          <dt>{{ f.label }}</dt>
          <dd>{{ f.value }}</dd>
        }
      </dl>
      @if (l.description) {
        <h2>{{ t('publicListing.description') }}</h2>
        <p class="text">{{ l.description }}</p>
      }
      @if (l.features.length) {
        <h2>{{ t('publicListing.features') }}</h2>
        <ul>
          @for (f of l.features; track f) {
            <li>{{ f }}</li>
          }
        </ul>
      }
      <h2>{{ t('publicListing.energy') }}</h2>
      <dl class="facts">
        @for (f of l.energy; track f.label) {
          <dt>{{ f.label }}</dt>
          <dd>{{ f.value }}</dd>
        }
      </dl>
      @if (l.energyWarning) {
        <p class="hint">{{ t('publicListing.energyIncomplete') }}</p>
      }
      @if (l.viewingNote) {
        <h2>{{ t('publicListing.viewing') }}</h2>
        <p class="text">{{ l.viewingNote }}</p>
      }
      <p class="contact">
        <mat-icon aria-hidden="true">domain</mat-icon>
        {{ l.organization }}
        @if (l.organizationEmail) {
          · <a [href]="'mailto:' + l.organizationEmail">{{ l.organizationEmail }}</a>
        }
      </p>
    </ng-container>
  `,
  styleUrl: './public-pages.scss',
})
export class PublicListingView {
  readonly listing = input.required<PublicListingResponse>();
  /** The listing link; the applicant's page has none and shows no pictures. */
  readonly token = input('');
}
