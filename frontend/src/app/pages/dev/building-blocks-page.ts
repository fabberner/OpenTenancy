import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog, MatDialogModule } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatMenuModule } from '@angular/material/menu';
import { MatTableModule } from '@angular/material/table';
import { MatTabsModule } from '@angular/material/tabs';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import { DialogSize, dialogSize } from '../../core/dialog/dialog-size';
import { EmptyState } from '../../core/layout/empty-state';
import { InfoCard } from '../../core/layout/info-card';
import { Notice } from '../../core/layout/notice';
import { PageHeader } from '../../core/layout/page-header';
import { PhoneCards } from '../../core/layout/phone-cards';
import { SectionHeader } from '../../core/layout/section-header';
import {
  FilterChip,
  ListToolbar,
  SearchableList,
  signalFilter,
} from '../../core/list/list-toolbar';
import { ContactChip } from '../../core/list/contact-chip';
import { ViewSwitch } from '../../core/list/view-switch';
import { Notify } from '../../core/notify';
import { Status } from '../../core/status/status';
import { StatusTone } from '../../core/status/status-tones';
import { ThemeService } from '../../core/theme/theme';
import { BuildingBlocksDialog } from './building-blocks-dialog';

interface SampleRow {
  readonly name: string;
  readonly city: string;
  readonly status: string;
  readonly amount: string;
}

/**
 * Every building block of the interface on one page (requirement 197, decision 571), routed only in development
 * builds: `/dev/building-blocks`. The rules for using them are in `docs/developer/ui-guidelines.md`.
 */
@Component({
  selector: 'ot-building-blocks-page',
  imports: [
    ContactChip,
    EmptyState,
    FilterChip,
    InfoCard,
    ListToolbar,
    MatButtonModule,
    MatDialogModule,
    MatIconModule,
    MatMenuModule,
    MatTableModule,
    MatTabsModule,
    MatTooltipModule,
    Notice,
    PageHeader,
    PhoneCards,
    SectionHeader,
    Status,
    TranslocoDirective,
    ViewSwitch,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; read: 'dev.blocks'">
      <ot-page-header [crumbs]="[{ label: t('parent'), link: '/' }]">
        <h1>{{ t('title') }}</h1>
        <ot-status tone="info">{{ t('devOnly') }}</ot-status>
        <ng-container ngProjectAs="[pageHeaderActions]">
          <button matButton type="button" (click)="notify.confirm(t('saved'))">
            <mat-icon>check</mat-icon>{{ t('secondary') }}
          </button>
          <button matButton="filled" type="button" data-testid="blocks-main-action">
            <mat-icon>add</mat-icon>{{ t('mainAction') }}
          </button>
          <button
            matIconButton
            type="button"
            data-testid="page-more"
            [matMenuTriggerFor]="more"
            [attr.aria-label]="t('more')"
            [matTooltip]="t('more')"
          >
            <mat-icon>more_vert</mat-icon>
          </button>
          <mat-menu #more="matMenu">
            <button mat-menu-item type="button">
              <mat-icon>archive</mat-icon>{{ t('archive') }}
            </button>
            <button mat-menu-item type="button">
              <mat-icon>delete</mat-icon>{{ t('delete') }}
            </button>
          </mat-menu>
        </ng-container>
      </ot-page-header>
      <p class="hint">{{ t('intro') }}</p>

      <ot-section-header
        ><h2>{{ t('appearance') }}</h2></ot-section-header
      >
      <nav class="ot-segments" [attr.aria-label]="t('appearance')" data-testid="blocks-theme">
        @for (choice of theme.choices; track choice) {
          <a
            class="ot-segment"
            href=""
            [class.active]="theme.choice() === choice"
            [attr.aria-current]="theme.choice() === choice ? 'page' : null"
            (click)="$event.preventDefault(); theme.choose(choice)"
          >
            @if (theme.choice() === choice) {
              <mat-icon aria-hidden="true">check</mat-icon>
            }
            {{ t('themes.' + choice) }}
          </a>
        }
      </nav>

      <ot-section-header
        ><h2>{{ t('tabs') }}</h2></ot-section-header
      >
      <mat-tab-group mat-stretch-tabs="false" class="ot-segment-tabs">
        <mat-tab>
          <ng-template mat-tab-label
            ><mat-icon class="ot-tab-icon">list</mat-icon>{{ t('tabOne') }}</ng-template
          >
          <p class="hint">{{ t('tabsHint') }}</p>
        </mat-tab>
        <mat-tab>
          <ng-template mat-tab-label
            ><mat-icon class="ot-tab-icon">history</mat-icon>{{ t('tabTwo') }}</ng-template
          >
        </mat-tab>
      </mat-tab-group>

      <ot-section-header
        ><h2>{{ t('list') }}</h2></ot-section-header
      >
      <div class="toolbar-row">
        <ot-list-toolbar [list]="list" [searchLabel]="t('search')">
          <ot-filter-chip
            [list]="filters"
            name="city"
            [label]="t('city')"
            [options]="cityOptions"
          />
          <ot-contact-chip [list]="filters" [label]="t('contact')" />
        </ot-list-toolbar>
        <ot-view-switch
          [options]="[
            { value: 'table', icon: 'table_rows', label: t('table') },
            { value: 'tiles', icon: 'grid_view', label: t('tiles') },
          ]"
          [(value)]="view"
          [label]="t('view')"
        />
      </div>
      <table mat-table otPhoneCards="name" [phoneHidden]="['city']" [dataSource]="rows">
        <ng-container matColumnDef="name">
          <th mat-header-cell *matHeaderCellDef>{{ t('name') }}</th>
          <td mat-cell *matCellDef="let r">{{ r.name }}</td>
        </ng-container>
        <ng-container matColumnDef="city">
          <th mat-header-cell *matHeaderCellDef>{{ t('city') }}</th>
          <td mat-cell *matCellDef="let r">{{ r.city }}</td>
        </ng-container>
        <ng-container matColumnDef="status">
          <th mat-header-cell *matHeaderCellDef>{{ t('status') }}</th>
          <td mat-cell *matCellDef="let r">
            <ot-status [value]="r.status">{{ t('statuses.' + r.status) }}</ot-status>
          </td>
        </ng-container>
        <ng-container matColumnDef="amount">
          <th mat-header-cell *matHeaderCellDef class="number">{{ t('amount') }}</th>
          <td mat-cell *matCellDef="let r" class="number">{{ r.amount }}</td>
        </ng-container>
        <ng-container matColumnDef="actions">
          <th mat-header-cell *matHeaderCellDef></th>
          <td mat-cell *matCellDef="let r" class="row-actions">
            <button
              matIconButton
              type="button"
              [attr.aria-label]="t('edit')"
              [matTooltip]="t('edit')"
            >
              <mat-icon>edit</mat-icon>
            </button>
            <button
              matIconButton
              type="button"
              [matMenuTriggerFor]="rowMenu"
              [attr.aria-label]="t('more')"
              [matTooltip]="t('more')"
            >
              <mat-icon>more_vert</mat-icon>
            </button>
            <mat-menu #rowMenu="matMenu">
              <button mat-menu-item type="button">
                <mat-icon>delete</mat-icon>{{ t('delete') }}
              </button>
            </mat-menu>
          </td>
        </ng-container>
        <tr mat-header-row *matHeaderRowDef="columns"></tr>
        <tr mat-row *matRowDef="let r; columns: columns"></tr>
      </table>

      <ot-section-header
        ><h2>{{ t('cardList') }}</h2></ot-section-header
      >
      <ul class="ot-card-list">
        @for (r of rows; track r.name) {
          <li>
            <a class="ot-list-card" href="" (click)="$event.preventDefault()">
              <mat-icon aria-hidden="true">apartment</mat-icon>
              <span class="ot-list-card-body">
                <span class="ot-list-card-title">{{ r.name }}</span>
                <span class="ot-list-card-meta">{{ r.city }} · {{ r.amount }}</span>
              </span>
              <span class="ot-list-card-end"
                ><ot-status [value]="r.status">{{ t('statuses.' + r.status) }}</ot-status></span
              >
            </a>
          </li>
        }
      </ul>

      <ot-section-header
        ><h2>{{ t('status') }}</h2></ot-section-header
      >
      <div class="row">
        @for (tone of tones; track tone) {
          <ot-status [tone]="tone">{{ t('tones.' + tone) }}</ot-status>
        }
      </div>

      <ot-section-header
        ><h2>{{ t('notices') }}</h2></ot-section-header
      >
      <ot-notice tone="info">{{ t('noticeInfo') }}</ot-notice>
      <ot-notice tone="success">{{ t('noticeSuccess') }}</ot-notice>
      <ot-notice tone="warning">{{ t('noticeWarning') }}</ot-notice>
      <ot-notice tone="error">{{ t('noticeError') }}</ot-notice>

      <ot-section-header
        ><h2>{{ t('empty') }}</h2></ot-section-header
      >
      <ot-empty-state [text]="t('emptyText')" />

      <ot-section-header
        ><h2>{{ t('cards') }}</h2></ot-section-header
      >
      <div class="cards">
        <ot-info-card [title]="t('infoCard')">
          <dl class="facts">
            <dt>{{ t('name') }}</dt>
            <dd>{{ rows[0].name }}</dd>
            <dt>{{ t('city') }}</dt>
            <dd>{{ rows[0].city }}</dd>
          </dl>
        </ot-info-card>
      </div>

      <ot-section-header>
        <h2>{{ t('dialogs') }}</h2>
      </ot-section-header>
      <div class="row">
        @for (size of sizes; track size) {
          <button matButton="outlined" type="button" (click)="openDialog(size)">
            {{ t('dialogSize', { size }) }}
          </button>
        }
        <button matButton type="button" (click)="notify.error(t('failed'))">
          {{ t('errorMessage') }}
        </button>
      </div>
    </ng-container>
  `,
  styles: `
    .toolbar-row {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: var(--ot-space-2);
    }
    .toolbar-row ot-list-toolbar {
      flex: 1 1 20rem;
    }
    .row {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: var(--ot-space-2);
    }
    .cards {
      max-width: 28rem;
    }
  `,
})
export class BuildingBlocksPage {
  protected readonly notify = inject(Notify);
  protected readonly theme = inject(ThemeService);
  private readonly dialog = inject(MatDialog);
  private readonly transloco = inject(TranslocoService);

  protected readonly view = signal('table');
  protected readonly columns = ['name', 'city', 'status', 'amount', 'actions'];
  protected readonly rows: readonly SampleRow[] = [
    { name: 'Ahornweg 5', city: 'Berlin', status: 'ACTIVE', amount: '1.155,00 €' },
    { name: 'Lindenhof', city: 'Potsdam', status: 'OVERDUE', amount: '820,00 €' },
  ];
  protected readonly tones: readonly StatusTone[] = [
    'neutral',
    'info',
    'success',
    'warning',
    'error',
  ];
  protected readonly sizes: readonly DialogSize[] = ['s', 'm', 'l'];

  private readonly search = signal('');
  private readonly city = signal<string | null>(null);
  private readonly contact = signal<string | null>(null);
  protected readonly filters = signalFilter({ city: this.city, contactId: this.contact });
  protected readonly cityOptions = [
    { value: 'Berlin', label: 'Berlin' },
    { value: 'Potsdam', label: 'Potsdam' },
  ];
  /** A list without data for the toolbar: search and "Reset filters". */
  protected readonly list: SearchableList = {
    searchValue: this.search,
    hasActiveFilters: signal(false),
    search: (text) => this.search.set(text),
    clearFilters: () => {
      this.search.set('');
      this.city.set(null);
      this.contact.set(null);
    },
  };

  protected openDialog(size: DialogSize): void {
    this.dialog.open(BuildingBlocksDialog, {
      ...dialogSize(size),
      data: this.transloco.translate('dev.blocks.dialogSize', { size }),
    });
  }
}
