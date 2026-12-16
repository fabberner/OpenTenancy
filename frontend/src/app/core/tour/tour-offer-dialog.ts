import { ChangeDetectionStrategy, Component } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialogModule } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';

/** What the user chose: take the tour, be asked at the next login, or never again. */
export type TourOfferChoice = 'start' | 'later' | 'never';

/** Offers the tour after the first login (requirement 052). */
@Component({
  selector: 'ot-tour-offer-dialog',
  imports: [MatButtonModule, MatDialogModule, MatIconModule, TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; read: 'tour.offer'">
      <h2 mat-dialog-title>{{ t('title') }}</h2>
      <mat-dialog-content>
        <p>{{ t('text') }}</p>
      </mat-dialog-content>
      <mat-dialog-actions class="actions">
        <button matButton type="button" data-testid="tour-never" [mat-dialog-close]="'never'">
          {{ t('never') }}
        </button>
        <span class="spacer"></span>
        <button matButton type="button" data-testid="tour-later" [mat-dialog-close]="'later'">
          {{ t('later') }}
        </button>
        <button
          matButton="filled"
          type="button"
          data-testid="tour-start"
          [mat-dialog-close]="'start'"
          cdkFocusInitial
        >
          <mat-icon>explore</mat-icon>
          {{ t('start') }}
        </button>
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .actions {
      flex-wrap: wrap;
    }
    .spacer {
      flex: 1;
    }
  `,
})
export class TourOfferDialog {}
