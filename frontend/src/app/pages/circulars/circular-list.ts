import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatPaginatorModule } from '@angular/material/paginator';
import { MatTableModule } from '@angular/material/table';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';

import { Api, CircularResponse, listCirculars } from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { LIST_TOOLBAR } from '../../core/list/list-toolbar';
import { PAGE_SIZE_OPTIONS, PagedList } from '../../core/list/paged-list';
import { HelpLink } from '../../help/help-link';
import { formatInstant } from '../documents/document-files';
import { CircularDetailDialog, CircularDetailData } from './circular-detail-dialog';
import { CircularDialog, CircularDialogData } from './circular-dialog';
import { CHANNEL_ICONS, CircularChannel } from './circulars';
import { PaginatorVisibility } from '../../core/list/paginator-visibility';
import { dialogSize } from '../../core/dialog/dialog-size';

/** Opens the dialog for a new circular and then the sent circular; resolves to it. */
export async function openCircular(
  dialog: MatDialog,
  data: CircularDialogData,
): Promise<CircularResponse | undefined> {
  const ref = dialog.open<CircularDialog, CircularDialogData, CircularResponse | undefined>(
    CircularDialog,
    { data, ...dialogSize('l'), autoFocus: 'dialog' },
  );
  const sent = await firstValueFrom(ref.afterClosed());
  if (sent) {
    dialog.open<CircularDetailDialog, CircularDetailData>(CircularDetailDialog, {
      data: { id: sent.id },
      ...dialogSize('l'),
      autoFocus: 'dialog',
    });
  }
  return sent;
}

/** The sent circulars of the organization, newest first (requirement 178), on the correspondence page. */
@Component({
  selector: 'ot-circular-list',
  imports: [
    PaginatorVisibility,
    HelpLink,
    LIST_TOOLBAR,
    MatButtonModule,
    MatIconModule,
    MatPaginatorModule,
    MatTableModule,
    MatTooltipModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styles: `
    .actions {
      display: flex;
      justify-content: flex-end;
      align-items: center;
      gap: var(--ot-space-2);
      margin: var(--ot-space-2) 0;
    }
    .table {
      width: 100%;
    }
    tr.mat-mdc-row {
      cursor: pointer;
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
      font-size: 0.875rem;
    }
    .channel-icon {
      font-size: 18px;
      width: 18px;
      height: 18px;
      margin-right: var(--ot-space-1);
    }
    .empty {
      padding: var(--ot-space-4);
    }
  `,
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      <div class="actions">
        <ot-help-link chapter="circulars" anchor="sent" />
        @if (currentUser.canWriteLetters()) {
          <button matButton="filled" type="button" data-testid="circular-new" (click)="create()">
            <mat-icon>campaign</mat-icon>
            {{ t('circulars.create') }}
          </button>
        }
      </div>
      <ot-list-toolbar
        [list]="circulars"
        [searchLabel]="t('circulars.search')"
        searchTestId="circular-search"
      />
      <table mat-table class="table" [dataSource]="circulars.items()" data-testid="circulars">
        <ng-container matColumnDef="createdAt">
          <th mat-header-cell *matHeaderCellDef>{{ t('circulars.fields.sentAt') }}</th>
          <td mat-cell *matCellDef="let c">{{ formatInstant(c.createdAt, lang) }}</td>
        </ng-container>
        <ng-container matColumnDef="subject">
          <th mat-header-cell *matHeaderCellDef>{{ t('circulars.fields.subject') }}</th>
          <td mat-cell *matCellDef="let c">
            {{ c.subject }}
            <div class="hint">{{ c.propertyName }}</div>
          </td>
        </ng-container>
        <ng-container matColumnDef="channels">
          <th mat-header-cell *matHeaderCellDef>{{ t('circulars.fields.channels') }}</th>
          <td mat-cell *matCellDef="let c">
            @for (channel of c.channels; track channel) {
              <span [matTooltip]="t('circulars.channels.' + channel)">
                <mat-icon class="channel-icon">{{ icon(channel) }}</mat-icon>
              </span>
            }
          </td>
        </ng-container>
        <ng-container matColumnDef="recipients">
          <th mat-header-cell *matHeaderCellDef>{{ t('circulars.fields.recipients') }}</th>
          <td mat-cell *matCellDef="let c">
            {{ t('circulars.readOf', { read: c.read, count: c.recipients }) }}
            @if (c.status === 'WITHDRAWN') {
              <div class="hint">{{ t('circulars.statuses.WITHDRAWN') }}</div>
            }
          </td>
        </ng-container>
        <tr mat-header-row *matHeaderRowDef="columns"></tr>
        <tr
          mat-row
          *matRowDef="let c; columns: columns"
          [attr.data-testid]="'circular-' + c.id"
          tabindex="0"
          (click)="open(c)"
          (keydown.enter)="open(c)"
        ></tr>
        <tr class="mat-row" *matNoDataRow>
          <td class="mat-cell empty" [attr.colspan]="columns.length">{{ t('circulars.empty') }}</td>
        </tr>
      </table>
      <mat-paginator
        [length]="circulars.totalItems()"
        [pageIndex]="circulars.pageIndex()"
        [pageSize]="circulars.pageSize()"
        [pageSizeOptions]="pageSizeOptions"
        (page)="circulars.onPage($event)"
      />
    </ng-container>
  `,
})
export class CircularList {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  protected readonly currentUser = inject(CurrentUserService);

  protected readonly circulars = new PagedList<CircularResponse>((query) =>
    this.api.invoke(listCirculars, {
      page: query.page,
      size: query.size,
      sort: query.sort,
      q: query.q,
    }),
  );
  protected readonly columns = ['createdAt', 'subject', 'channels', 'recipients'];
  protected readonly pageSizeOptions = PAGE_SIZE_OPTIONS;
  protected readonly formatInstant = formatInstant;

  protected icon(channel: CircularChannel): string {
    return CHANNEL_ICONS[channel];
  }

  protected async create(): Promise<void> {
    if (await openCircular(this.dialog, {})) {
      this.circulars.reload();
    }
  }

  protected open(c: CircularResponse): void {
    const ref = this.dialog.open<CircularDetailDialog, CircularDetailData>(CircularDetailDialog, {
      data: { id: c.id },
      ...dialogSize('l'),
      autoFocus: 'dialog',
    });
    ref.afterClosed().subscribe(() => this.circulars.reload());
  }
}
