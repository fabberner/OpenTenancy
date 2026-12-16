import { ChangeDetectionStrategy, Component, inject, resource } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatListModule } from '@angular/material/list';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { EmptyState } from '../../core/layout/empty-state';
import { InfoCard } from '../../core/layout/info-card';
import { PageHeader } from '../../core/layout/page-header';
import { firstValueFrom } from 'rxjs';
import { PortalPictureGroups } from './portal-picture-groups';

import {
  Api,
  OwnerStatementEntry,
  PendingSubsidyEndResponse,
  confirmPortalSubsidyEnd,
  downloadPortalOwnerStatement,
  getPortalMe,
  listPortalCommunities,
  listPortalOwnerStatements,
  listPortalProperties,
  listPortalSubsidyEnds,
} from '../../api';
import { saveFile } from '../../core/files/save-file';
import { formatDate, formatMoney } from '../../core/format';
import { HelpLink } from '../../help/help-link';
import { SubsidyEndData, SubsidyEndDialog } from '../properties/subsidy-end-dialog';
import { PortalPropertyUnits } from './portal-property-units';

/**
 * The owner part of the portal (requirement 032): properties and units the user owns, final owner statements with
 * report, and the WEG communities of their units.
 */
@Component({
  selector: 'ot-portal-ownership-page',
  imports: [
    PageHeader,
    InfoCard,
    EmptyState,
    MatTooltipModule,
    PortalPictureGroups,
    HelpLink,
    PortalPropertyUnits,
    RouterLink,
    MatButtonModule,
    MatCardModule,
    MatIconModule,
    MatListModule,
    MatProgressBarModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; read: 'portal'">
      <!-- Requirement 135: the page header of the app, "Development" as action on the right. -->
      <ot-page-header>
        <div class="ot-title">
          <h1>{{ t('owner.title') }}</h1>
          <ot-help-link chapter="portal-owner" anchor="properties" />
        </div>
        <ng-container ngProjectAs="[pageHeaderActions]">
          @if (me.hasValue() && me.value().development) {
            <a matButton routerLink="/portal/development" data-testid="ownership-to-development">
              <mat-icon>monitoring</mat-icon>{{ t('development.title') }}
            </a>
          }
        </ng-container>
      </ot-page-header>
      @if (subsidyEnds.hasValue()) {
        @for (e of subsidyEnds.value(); track e.unitId) {
          <mat-card
            appearance="outlined"
            class="card subsidy-end"
            [attr.data-testid]="'portal-subsidy-end-' + e.unitId"
          >
            <mat-card-header>
              <mat-icon mat-card-avatar>gavel</mat-icon>
              <mat-card-title>{{ t('owner.subsidyEnd.title') }}</mat-card-title>
              <mat-card-subtitle>{{ e.propertyName }} · {{ e.unitName }}</mat-card-subtitle>
            </mat-card-header>
            <mat-card-content>
              <p>{{ t('owner.subsidyEnd.text', { date: date(e.bindingUntil) }) }}</p>
            </mat-card-content>
            <mat-card-actions>
              <button
                matButton="filled"
                type="button"
                [attr.data-testid]="'portal-subsidy-confirm-' + e.unitId"
                (click)="confirmSubsidyEnd(e)"
              >
                {{ t('owner.subsidyEnd.confirm') }}
              </button>
              <ot-help-link chapter="portal-owner" anchor="subsidy-end" />
            </mat-card-actions>
          </mat-card>
        }
      }
      @if (properties.isLoading()) {
        <mat-progress-bar mode="indeterminate" />
      }
      @if (properties.hasValue() && properties.value().length === 0) {
        <ot-empty-state
          icon="apartment"
          [text]="t('owner.none')"
          data-testid="portal-no-ownership"
        />
      }
      <!-- Requirement 135: units, associations and statements as cards in one grid. -->
      <div class="tiles" data-testid="portal-properties">
        @if (properties.hasValue()) {
          @for (p of properties.value(); track $index) {
            <ot-info-card [title]="p.unitId ? p.propertyName + ' · ' + p.unitName : p.propertyName">
              <p class="line">
                {{ t('owner.share', { share: p.shareNumerator + '/' + p.shareDenominator }) }}
                @if (p.validTo) {
                  · {{ t('owner.until', { date: date(p.validTo) }) }}
                }
              </p>
              @if (p.unitId) {
                <a
                  matButton
                  [routerLink]="['/portal/units', p.unitId]"
                  [attr.data-testid]="'portal-unit-link-' + p.unitId"
                  >{{ t('owner.openUnit') }}</a
                >
              } @else {
                <ot-portal-property-units [propertyId]="p.propertyId" />
              }
            </ot-info-card>
          }
        }
        @if (communities.hasValue()) {
          @for (c of communities.value(); track c.id) {
            <ot-info-card [title]="c.name">
              <p class="line">
                {{ c.propertyName }}
                @if (c.boardMember) {
                  · {{ t('owner.boardMember') }}
                }
              </p>
              <a
                matButton
                [routerLink]="['/portal/communities', c.id]"
                [attr.data-testid]="'portal-community-' + c.id"
              >
                {{ t('owner.openCommunity') }}
              </a>
            </ot-info-card>
          }
        }
        @if (statements.hasValue() && statements.value().length > 0) {
          <ot-info-card [title]="t('owner.statements')">
            <mat-list data-testid="portal-owner-statements">
              @for (s of statements.value(); track s.shareId) {
                <mat-list-item>
                  <mat-icon matListItemIcon>receipt_long</mat-icon>
                  <span matListItemTitle
                    >{{ s.propertyName }} · {{ date(s.periodFrom) }} – {{ date(s.periodTo) }}</span
                  >
                  <span matListItemLine>{{
                    t('owner.closing', { amount: money(s.closingBalance) })
                  }}</span>
                  <button
                    matIconButton
                    matListItemMeta
                    type="button"
                    (click)="download(s)"
                    [attr.aria-label]="t('owner.download')"
                    [matTooltip]="t('owner.download')"
                  >
                    <mat-icon>download</mat-icon>
                  </button>
                </mat-list-item>
              }
            </mat-list>
          </ot-info-card>
        }
      </div>
      <ot-portal-picture-groups />
    </ng-container>
  `,
  styles: `
    .card {
      margin-bottom: var(--ot-space-4);
    }
    .subsidy-end {
      max-width: 40rem;
    }
    .line {
      margin: 0 0 var(--ot-space-2);
      color: var(--mat-sys-on-surface-variant);
    }
    .tiles {
      margin-bottom: var(--ot-space-4);
    }
  `,
})
export class PortalOwnershipPage {
  private readonly api = inject(Api);
  private readonly transloco = inject(TranslocoService);
  private readonly dialog = inject(MatDialog);

  protected readonly me = resource({ loader: () => this.api.invoke(getPortalMe) });
  protected readonly properties = resource({
    loader: () => this.api.invoke(listPortalProperties, {}),
  });
  protected readonly communities = resource({
    loader: () => this.api.invoke(listPortalCommunities, {}),
  });
  protected readonly statements = resource({
    loader: () => this.api.invoke(listPortalOwnerStatements, {}),
  });
  /** Subsidy bindings of own units that ended and wait for a confirmation (requirement 048). */
  protected readonly subsidyEnds = resource({
    loader: () => this.api.invoke(listPortalSubsidyEnds),
  });

  protected async confirmSubsidyEnd(end: PendingSubsidyEndResponse): Promise<void> {
    const confirmed = await firstValueFrom(
      this.dialog
        .open<SubsidyEndDialog, SubsidyEndData, boolean>(SubsidyEndDialog, {
          data: {
            unitName: end.unitName,
            bindingUntil: end.bindingUntil,
            version: end.version,
            confirm: (body) =>
              this.api.invoke(confirmPortalSubsidyEnd, { unitId: end.unitId, body }),
          },
        })
        .afterClosed(),
    );
    if (confirmed) {
      this.subsidyEnds.reload();
    }
  }

  protected date(value: string): string {
    return formatDate(value, this.transloco.getActiveLang());
  }

  protected money(value: number): string {
    return formatMoney(value, this.transloco.getActiveLang());
  }

  protected async download(statement: OwnerStatementEntry): Promise<void> {
    const content = await this.api.invoke(downloadPortalOwnerStatement, {
      shareId: statement.shareId,
    });
    saveFile(
      new Blob([content], { type: 'application/pdf' }),
      `Eigentuemerabrechnung-${statement.periodTo}.pdf`,
    );
  }
}
