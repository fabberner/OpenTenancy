import { ChangeDetectionStrategy, Component, inject, resource, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';

import { Api } from '../../api/api';
import { bookPortalAppointment } from '../../api/fn/portal/book-portal-appointment';
import { cancelPortalAppointment } from '../../api/fn/portal/cancel-portal-appointment';
import { listPortalAppointmentOffers } from '../../api/fn/portal/list-portal-appointment-offers';
import { listPortalAppointments } from '../../api/fn/portal/list-portal-appointments';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { HelpLink } from '../../help/help-link';
import { EmptyState } from '../../core/layout/empty-state';
import { PageHeader } from '../../core/layout/page-header';

/**
 * Appointments in the portal (requirement 177, decision 486): the management's offers to choose from and the booked
 * appointments, which can be cancelled up to 24 hours before.
 */
@Component({
  selector: 'ot-portal-appointments-page',
  imports: [
    PageHeader,
    EmptyState,
    HelpLink,
    MatButtonModule,
    MatCardModule,
    MatIconModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      <ot-page-header>
        <div class="ot-title">
          <h1>{{ t('portal.appointments.title') }}</h1>
          <ot-help-link chapter="portal-tenant" anchor="appointments" />
        </div>
      </ot-page-header>
      @for (o of offerList(); track o.id) {
        <mat-card appearance="outlined" class="card" [attr.data-testid]="'portal-offer-' + o.id">
          <mat-card-header>
            <mat-icon matCardAvatar>event</mat-icon>
            <mat-card-title>{{ o.title }}</mat-card-title>
            <mat-card-subtitle>{{ t('portal.appointments.choose') }}</mat-card-subtitle>
          </mat-card-header>
          <mat-card-content>
            @if (o.place) {
              <p>{{ t('portal.appointments.place') }}: {{ o.place }}</p>
            }
            @if (o.note) {
              <p>{{ o.note }}</p>
            }
            <div class="slots">
              @for (s of o.slots; track s.id) {
                <button
                  matButton="tonal"
                  type="button"
                  [disabled]="busy()"
                  (click)="book(o.id, s.id)"
                  [attr.data-testid]="'portal-slot-' + s.id"
                >
                  {{ format(s.startsAt, s.endsAt, lang) }}
                </button>
              }
            </div>
          </mat-card-content>
        </mat-card>
      }
      <h2>{{ t('portal.appointments.booked') }}</h2>
      @for (a of appointmentList(); track a.id) {
        <div
          class="appointment"
          [class.cancelled]="a.cancelled"
          [attr.data-testid]="'portal-appointment-' + a.id"
        >
          <mat-icon>{{ a.cancelled ? 'event_busy' : 'event_available' }}</mat-icon>
          <div>
            <strong>{{ a.title }}</strong>
            <div>{{ format(a.startsAt, a.endsAt, lang) }}</div>
            @if (a.place) {
              <div class="hint">{{ a.place }}</div>
            }
            @if (a.cancelled) {
              <div class="hint">{{ t('portal.appointments.cancelled') }}</div>
            }
          </div>
          <span class="spacer"></span>
          @if (a.cancellable) {
            <button matButton type="button" (click)="cancel(a.id)" [disabled]="busy()">
              {{ t('portal.appointments.cancel') }}
            </button>
          }
        </div>
      } @empty {
        <ot-empty-state
          [text]="t('portal.appointments.none')"
          data-testid="portal-appointments-empty"
        />
      }
    </ng-container>
  `,
  styles: `
    .card {
      margin-bottom: var(--ot-space-4);
    }
    .slots {
      display: flex;
      flex-wrap: wrap;
      gap: var(--ot-space-2);
    }
    .appointment {
      display: flex;
      align-items: flex-start;
      gap: var(--ot-space-3);
      padding: var(--ot-space-2) 0;
      border-bottom: 1px solid var(--mat-sys-outline-variant);
    }
    .appointment.cancelled {
      opacity: 0.7;
    }
    .spacer {
      flex: 1;
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class PortalAppointmentsPage {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  protected readonly busy = signal(false);
  protected readonly offers = resource({
    loader: () => this.api.invoke(listPortalAppointmentOffers),
  });
  protected readonly appointments = resource({
    loader: () => this.api.invoke(listPortalAppointments),
  });
  protected readonly offerList = () => (this.offers.hasValue() ? (this.offers.value() ?? []) : []);
  protected readonly appointmentList = () =>
    this.appointments.hasValue() ? (this.appointments.value() ?? []) : [];

  protected format(start: string, end: string, lang: string): string {
    const s = new Date(start);
    const e = new Date(end);
    const day = s.toLocaleDateString(lang, { weekday: 'short', day: 'numeric', month: 'short' });
    const time = (d: Date) => d.toLocaleTimeString(lang, { hour: '2-digit', minute: '2-digit' });
    return `${day}, ${time(s)} – ${time(e)}`;
  }

  protected async book(offerId: number, slotId: number): Promise<void> {
    await this.run(() => this.api.invoke(bookPortalAppointment, { offerId, slotId }));
  }

  protected async cancel(id: number): Promise<void> {
    await this.run(() => this.api.invoke(cancelPortalAppointment, { id }));
  }

  private async run(action: () => Promise<unknown>): Promise<void> {
    this.busy.set(true);
    try {
      await action();
      this.feedback.saved();
    } catch (error) {
      this.feedback.failed(error, undefined, () => undefined);
    } finally {
      this.busy.set(false);
      this.offers.reload();
      this.appointments.reload();
    }
  }
}
