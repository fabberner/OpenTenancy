import { ChangeDetectionStrategy, Component, inject, input, resource } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';

import { Api } from '../../api/api';
import { listLeaseAppointmentOffers } from '../../api/fn/appointments/list-lease-appointment-offers';
import { withdrawAppointmentOffer } from '../../api/fn/appointments/withdraw-appointment-offer';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { OfferDialog, OfferDialogData } from './offer-dialog';
import { dialogSize } from '../../core/dialog/dialog-size';
import { SectionHeader } from '../../core/layout/section-header';
import { EmptyState } from '../../core/layout/empty-state';

/** Offers of time slots to the tenants of a lease and whether one was booked (requirement 177). */
@Component({
  selector: 'ot-lease-offers',
  imports: [EmptyState, SectionHeader, MatButtonModule, MatIconModule, TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      <section class="offers" data-testid="lease-offers">
        <ot-section-header>
          <h3>{{ t('appointments.offers') }}</h3>
          <span class="spacer"></span>
          @if (currentUser.canEditTasks()) {
            <button matButton type="button" (click)="offer()" data-testid="lease-offer">
              <mat-icon>event_available</mat-icon>{{ t('appointments.offer') }}
            </button>
          }
        </ot-section-header>
        @for (o of list(); track o.id) {
          <div class="offer" [attr.data-testid]="'lease-offer-' + o.id">
            <strong>{{ o.title }}</strong> · {{ t('appointments.offerStatuses.' + o.status) }}
            <ul>
              @for (s of o.slots; track s.id) {
                <li [class.booked]="s.appointmentId">
                  {{ format(s.startsAt, lang) }}
                  @if (s.appointmentId) {
                    · {{ t('appointments.booked') }}
                  }
                </li>
              }
            </ul>
            @if (o.status === 'OPEN' && currentUser.canEditTasks()) {
              <button matButton type="button" (click)="withdraw(o.id)">
                {{ t('appointments.withdraw') }}
              </button>
            }
          </div>
        } @empty {
          <ot-empty-state [text]="t('appointments.noOffers')" />
        }
      </section>
    </ng-container>
  `,
  styles: `
    .spacer {
      flex: 1;
    }
    h3 {
      font: var(--mat-sys-title-small);
      margin: var(--ot-space-2) 0;
    }
    ul {
      margin: var(--ot-space-1) 0;
      padding-left: 18px;
    }
    .booked {
      font-weight: 600;
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class LeaseOffers {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly feedback = inject(SaveFeedback);
  protected readonly currentUser = inject(CurrentUserService);
  readonly leaseId = input.required<number>();
  protected readonly offers = resource({
    params: () => ({ leaseId: this.leaseId() }),
    loader: ({ params }) => this.api.invoke(listLeaseAppointmentOffers, params),
  });
  protected readonly list = () => (this.offers.hasValue() ? (this.offers.value() ?? []) : []);

  protected format(instant: string, lang: string): string {
    const d = new Date(instant);
    return d.toLocaleString(lang, {
      weekday: 'short',
      day: 'numeric',
      month: 'short',
      hour: '2-digit',
      minute: '2-digit',
    });
  }

  protected async offer(): Promise<void> {
    const data: OfferDialogData = { leaseId: this.leaseId() };
    const result = await firstValueFrom(
      this.dialog.open(OfferDialog, { data, ...dialogSize('m') }).afterClosed(),
    );
    if (result) {
      this.offers.reload();
    }
  }

  protected async withdraw(id: number): Promise<void> {
    try {
      await this.api.invoke(withdrawAppointmentOffer, { id });
      this.offers.reload();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.offers.reload());
    }
  }
}
