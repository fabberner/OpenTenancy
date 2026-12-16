import { ChangeDetectionStrategy, Component, inject, input, resource } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { Router, RouterLink } from '@angular/router';
import { TranslocoDirective } from '@jsverse/transloco';
import { EmptyState } from '../../core/layout/empty-state';
import { firstValueFrom } from 'rxjs';

import { Api, SaleResponse, listSales } from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { formatDate } from '../../core/format';
import { HelpLink } from '../../help/help-link';
import { SaleWizard, SaleWizardData } from './sale-wizard';
import { Jurisdiction } from '../../core/jurisdiction/jurisdiction';
import { dialogSize } from '../../core/dialog/dialog-size';
import { SectionHeader } from '../../core/layout/section-header';
import { Status } from '../../core/status/status';

/** The sales of a property or unit and "Record sale" (requirement 063). */
@Component({
  selector: 'ot-sale-section',
  imports: [
    Status,
    SectionHeader,
    EmptyState,
    HelpLink,
    MatButtonModule,
    MatIconModule,
    RouterLink,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrls: ['../properties/property-detail-page.scss'],
  template: `
    <section class="card" data-testid="sale-section" *transloco="let t; currentLang as lang">
      <ot-section-header>
        <div class="ot-title">
          <h2>{{ t('sales.title') }}</h2>
          <ot-help-link chapter="ownership" anchor="owner-change" />
        </div>
        @if (currentUser.canRecordSales() && !archived()) {
          <!-- Requirement 133: "add" in a section is a text button with "+". -->
          <button matButton type="button" data-testid="sale-add" (click)="record()">
            <mat-icon>add</mat-icon>{{ t('sales.record') }}
          </button>
        }
      </ot-section-header>
      @if (sales.hasValue() && sales.value().length === 0) {
        <ot-empty-state icon="sell" [text]="t('sales.empty')" data-testid="sale-empty" />
      } @else if (sales.hasValue()) {
        <ul class="sales">
          @for (s of sales.value(); track s.id) {
            <li [attr.data-testid]="'sale-' + s.id">
              <a [routerLink]="['/sales', s.id]">
                {{ t('sales.summary', { date: formatDate(s.transferDate, lang) }) }}
              </a>
              · {{ itemsText(s) }}
              @if (s.status === 'CANCELLED') {
                <ot-status value="CANCELLED" [hint]="t('sales.statusHints.CANCELLED')">{{
                  t('sales.statuses.CANCELLED')
                }}</ot-status>
              }
            </li>
          }
        </ul>
      }
    </section>
  `,
  styles: `
    .sales {
      margin: 0;
      padding-left: 1.25rem;
    }
  `,
})
export class SaleSection {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly router = inject(Router);
  protected readonly currentUser = inject(CurrentUserService);

  readonly propertyId = input.required<number>();
  /** On a unit page: its sales, and the wizard preselects it. */
  readonly unitId = input<number | undefined>(undefined);
  readonly archived = input(false);
  /** Of the property (requirement 064). */
  readonly jurisdiction = input<Jurisdiction>('DE');

  protected readonly sales = resource({
    params: () => ({
      propertyId: this.propertyId(),
      ...(this.unitId() ? { unitId: this.unitId() } : {}),
    }),
    loader: ({ params }) => this.api.invoke(listSales, params),
  });
  protected readonly formatDate = formatDate;

  protected itemsText(sale: SaleResponse): string {
    return sale.items
      .map(
        (i) =>
          `${i.unitName ?? sale.propertyName}: ${i.sellerName} → ${i.buyers.map((b) => b.name).join(', ')}`,
      )
      .join('; ');
  }

  protected async record(): Promise<void> {
    const sale = await firstValueFrom(
      this.dialog
        .open<SaleWizard, SaleWizardData, SaleResponse | undefined>(SaleWizard, {
          data: {
            propertyId: this.propertyId(),
            unitId: this.unitId(),
            jurisdiction: this.jurisdiction(),
          },
          ...dialogSize('l'),
        })
        .afterClosed(),
    );
    if (sale) {
      await this.router.navigate(['/sales', sale.id]);
    }
  }
}
