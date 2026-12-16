import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  resource,
  signal,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';

import { Api } from '../../api/api';
import { getKeyRegister } from '../../api/fn/keys/get-key-register';
import { listKeyEvents } from '../../api/fn/keys/list-key-events';
import { recordKeyFound } from '../../api/fn/keys/record-key-found';
import { getProperty } from '../../api/fn/properties/get-property';
import { listUnits } from '../../api/fn/units/list-units';
import type { KeyItemResponse } from '../../api/models/key-item-response';
import type { KeyTypeResponse } from '../../api/models/key-type-response';
import type { LockResponse } from '../../api/models/lock-response';
import type { LossResponse } from '../../api/models/loss-response';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { formatDate } from '../../core/format';
import { HelpLink } from '../../help/help-link';
import { TicketActions } from '../tickets/ticket-actions.service';
import {
  AddKeysDialog,
  AddKeysDialogData,
  KeyLossDialog,
  KeyMoveDialog,
  KeyMoveDialogData,
  KeyTypeDialog,
  KeyTypeDialogData,
  LockPlace,
  LockingSystemDialog,
} from './key-dialogs';

/** The statuses counted in the header of a key type (requirement 176 line 22); destroyed keys are not counted. */
export const COUNTED_STATUSES = ['IN_STOCK', 'ISSUED', 'LOST'] as const;

/** "2 in stock · 1 issued · 1 lost": the counts above zero of a key type, in this order (requirement 216). */
export function keyCounts(
  type: Pick<KeyTypeResponse, 'keys'>,
): { status: (typeof COUNTED_STATUSES)[number]; count: number }[] {
  return COUNTED_STATUSES.map((status) => ({
    status,
    count: type.keys.filter((k) => k.status === status).length,
  })).filter((c) => c.count > 0);
}

/** "House door (Haus A)": a lock with the building or unit it is linked to (requirement 176 line 16). */
export function lockLabel(
  lock: LockResponse,
  buildings: readonly LockPlace[],
  units: readonly LockPlace[],
): string {
  const place = lock.unitId
    ? units.find((u) => u.id === lock.unitId)?.name
    : lock.buildingId
      ? buildings.find((b) => b.id === lock.buildingId)?.name
      : undefined;
  return place ? `${lock.name} (${place})` : lock.name;
}
import { dialogSize } from '../../core/dialog/dialog-size';
import { SectionHeader } from '../../core/layout/section-header';
import { EmptyState } from '../../core/layout/empty-state';

/**
 * The key register of a property (requirement 176): locking systems, key types with their locks and keys, issue,
 * return, loss and the history.
 */
@Component({
  selector: 'ot-key-register',
  imports: [
    EmptyState,
    SectionHeader,
    HelpLink,
    MatButtonModule,
    MatCheckboxModule,
    MatIconModule,
    MatTooltipModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: '../reports/report-sections.scss',
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      <ot-section-header>
        <div class="ot-title">
          <h2>{{ t('keys.title') }}</h2>
          <ot-help-link chapter="keys" anchor="register" />
        </div>
        <span class="spacer"></span>
        @if (canEdit()) {
          <button matButton type="button" (click)="addSystem()" data-testid="key-system-add">
            <mat-icon>lock</mat-icon>{{ t('keys.addSystem') }}
          </button>
          <button matButton="filled" type="button" (click)="addType()" data-testid="key-type-add">
            <mat-icon>add</mat-icon>{{ t('keys.addType') }}
          </button>
        }
      </ot-section-header>
      @if (register.value(); as r) {
        @for (s of r.systems; track s.id) {
          <p class="system" [attr.data-testid]="'key-system-' + s.id">
            <mat-icon inline>lock</mat-icon>
            <strong>{{ s.name }}</strong>
            @if (s.manufacturer) {
              · {{ s.manufacturer }}
            }
            @if (s.systemNumber) {
              · {{ t('keys.fields.systemNumber') }} {{ s.systemNumber }}
            }
            @if (s.securityCardLocation) {
              · {{ t('keys.fields.securityCard') }}: {{ s.securityCardLocation }}
            }
          </p>
        }
        @if (selected().length && canEdit()) {
          <div class="selection" data-testid="key-selection">
            {{ t('keys.selected', { count: selected().length }) }}
            @if (selectedStatus() === 'IN_STOCK') {
              <button
                matButton="filled"
                type="button"
                (click)="move('ISSUE')"
                data-testid="key-issue"
              >
                <mat-icon>key</mat-icon>{{ t('keys.issue') }}
              </button>
            }
            @if (selectedStatus() === 'ISSUED') {
              <button
                matButton="filled"
                type="button"
                (click)="move('RETURN')"
                data-testid="key-return"
              >
                <mat-icon>assignment_return</mat-icon>{{ t('keys.return') }}
              </button>
            }
            <button matButton type="button" (click)="selected.set([])">
              {{ t('common.cancel') }}
            </button>
          </div>
        }
        @for (type of r.types; track type.id) {
          <section class="section key-type" [attr.data-testid]="'key-type-' + type.id">
            <ot-section-header>
              <h3>
                {{ type.name }}
                <span class="hint">
                  · {{ t('keys.kinds.' + type.kind) }}
                  @if (type.lockingSystemName) {
                    · {{ type.lockingSystemName }}
                  }
                </span>
              </h3>
              <span class="counts hint" [attr.data-testid]="'key-counts-' + type.id">
                @for (c of keyCounts(type); track c.status; let last = $last) {
                  {{ t('keys.counts.' + c.status, { count: c.count }) }}{{ last ? '' : ' · ' }}
                }
              </span>
              <span class="spacer"></span>
              @if (canEdit()) {
                <button
                  matButton
                  type="button"
                  (click)="more(type)"
                  [attr.data-testid]="'key-more-' + type.id"
                >
                  <mat-icon>add</mat-icon>{{ t('keys.addKeys') }}
                </button>
                <button
                  matIconButton
                  type="button"
                  (click)="editType(type)"
                  [attr.aria-label]="t('common.edit')"
                  [matTooltip]="t('common.edit')"
                >
                  <mat-icon>edit</mat-icon>
                </button>
              }
            </ot-section-header>
            @if (type.locks.length) {
              <p class="hint">{{ t('keys.opens') }}: {{ lockNames(type) }}</p>
            }
            <div class="table-box">
              <table class="report-table">
                <thead>
                  <tr>
                    <th></th>
                    <th>{{ t('keys.fields.number') }}</th>
                    <th>{{ t('keys.fields.status') }}</th>
                    <th>{{ t('keys.fields.holder') }}</th>
                    <th></th>
                  </tr>
                </thead>
                <tbody>
                  @for (k of type.keys; track k.id) {
                    <tr [attr.data-testid]="'key-' + type.id + '-' + k.number">
                      <td>
                        @if (canEdit() && (k.status === 'IN_STOCK' || k.status === 'ISSUED')) {
                          <mat-checkbox
                            [checked]="selected().includes(k.id)"
                            (change)="toggle(k)"
                            [aria-label]="type.name + ' ' + k.number"
                          />
                        }
                      </td>
                      <td>{{ k.number }}</td>
                      <td [class]="'key-status key-status-' + k.status">
                        <mat-icon inline>{{ statusIcon(k.status) }}</mat-icon>
                        {{ t('keys.statuses.' + k.status) }}
                      </td>
                      <td>
                        {{ k.holder ?? '–' }}
                        @if (k.issuedOn) {
                          <span class="hint">· {{ formatDate(k.issuedOn, lang) }}</span>
                        }
                      </td>
                      <td class="actions">
                        @if (canEdit()) {
                          @if (k.status === 'LOST') {
                            <button matButton type="button" (click)="found(k)">
                              {{ t('keys.found') }}
                            </button>
                          } @else {
                            <button
                              matButton
                              type="button"
                              (click)="loss(type, k)"
                              [attr.data-testid]="'key-loss-' + k.id"
                            >
                              {{ t('keys.loss') }}
                            </button>
                          }
                        }
                      </td>
                    </tr>
                  } @empty {
                    <tr>
                      <td colspan="5">{{ t('keys.noKeys') }}</td>
                    </tr>
                  }
                </tbody>
              </table>
            </div>
          </section>
        } @empty {
          <ot-empty-state [text]="t('keys.empty')" data-testid="keys-empty" />
        }
        @if (events.value()?.length) {
          <section class="section">
            <h3>{{ t('keys.history') }}</h3>
            <ul class="events" data-testid="key-events">
              @for (e of events.value() ?? []; track e.id) {
                <li>
                  {{ formatDate(e.date, lang) }} · {{ t('keys.events.' + e.kind) }} ·
                  {{ e.keyTypeName }} {{ e.number }}
                  @if (e.holder) {
                    · {{ e.holder }}
                  }
                  @if (e.note) {
                    <span class="hint">· {{ e.note }}</span>
                  }
                </li>
              }
            </ul>
          </section>
        }
      }
    </ng-container>
  `,
  styles: `
    .spacer {
      flex: 1;
    }
    .system {
      margin: var(--ot-space-1) 0;
    }
    .selection {
      position: sticky;
      top: 0;
      z-index: 1;
      display: flex;
      align-items: center;
      gap: var(--ot-space-2);
      padding: var(--ot-space-2) var(--ot-space-3);
      border-radius: 12px;
      background: var(--mat-sys-secondary-container);
      margin: var(--ot-space-2) 0;
    }
    h3 {
      margin: 0;
      font: var(--mat-sys-title-medium);
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
    .key-status-LOST {
      color: var(--mat-sys-error);
    }
    .actions {
      text-align: right;
    }
    .events {
      margin: 0;
      padding-left: 18px;
    }
    .counts {
      margin-left: var(--ot-space-2);
    }
  `,
})
export class KeyRegister {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly feedback = inject(SaveFeedback);
  private readonly tickets = inject(TicketActions);
  private readonly transloco = inject(TranslocoService);
  private readonly currentUser = inject(CurrentUserService);

  readonly propertyId = input.required<number>();
  readonly archived = input(false);

  protected readonly canEdit = computed(
    () => this.currentUser.canEditMasterData() && !this.archived(),
  );
  protected readonly selected = signal<number[]>([]);
  protected readonly register = resource({
    params: () => ({ propertyId: this.propertyId() }),
    loader: ({ params }) => this.api.invoke(getKeyRegister, params),
  });
  protected readonly events = resource({
    params: () => ({ propertyId: this.propertyId() }),
    loader: ({ params }) => this.api.invoke(listKeyEvents, params),
  });
  /** Buildings and units of the property, the places a lock can be linked to. */
  private readonly places = resource({
    params: () => ({ propertyId: this.propertyId() }),
    loader: async ({ params }) => {
      const [property, units] = await Promise.all([
        this.api.invoke(getProperty, { id: params.propertyId }),
        this.api.invoke(listUnits, params),
      ]);
      return {
        buildings: property.buildings.map(({ id, name }) => ({ id, name })),
        units: units.map(({ id, name }) => ({ id, name })),
      };
    },
  });
  private readonly buildings = computed<readonly LockPlace[]>(() =>
    this.places.hasValue() ? this.places.value().buildings : [],
  );
  private readonly units = computed<readonly LockPlace[]>(() =>
    this.places.hasValue() ? this.places.value().units : [],
  );
  protected readonly keyCounts = keyCounts;
  private readonly allKeys = computed(() =>
    (this.register.value()?.types ?? []).flatMap((t) => t.keys.map((k) => ({ key: k, type: t }))),
  );
  /** All selected keys have one status, so they can be issued or returned together. */
  protected readonly selectedStatus = computed(() => {
    const statuses = new Set(
      this.allKeys()
        .filter((k) => this.selected().includes(k.key.id))
        .map((k) => k.key.status),
    );
    return statuses.size === 1 ? [...statuses][0] : null;
  });
  protected readonly formatDate = formatDate;

  protected statusIcon(status: KeyItemResponse['status']): string {
    switch (status) {
      case 'ISSUED':
        return 'person';
      case 'LOST':
        return 'report';
      case 'DESTROYED':
        return 'block';
      default:
        return 'inventory_2';
    }
  }

  protected lockNames(type: KeyTypeResponse): string {
    return type.locks.map((l) => lockLabel(l, this.buildings(), this.units())).join(', ');
  }

  protected toggle(key: KeyItemResponse): void {
    this.selected.update((ids) =>
      ids.includes(key.id) ? ids.filter((id) => id !== key.id) : [...ids, key.id],
    );
  }

  private reload(): void {
    this.register.reload();
    this.events.reload();
  }

  protected async addSystem(): Promise<void> {
    const saved = await firstValueFrom(
      this.dialog
        .open(LockingSystemDialog, { data: this.propertyId(), ...dialogSize('s') })
        .afterClosed(),
    );
    if (saved) {
      this.reload();
    }
  }

  protected async addType(): Promise<void> {
    await this.typeDialog({
      propertyId: this.propertyId(),
      systems: this.register.value()?.systems ?? [],
      buildings: this.buildings,
      units: this.units,
    });
  }

  protected async editType(type: KeyTypeResponse): Promise<void> {
    await this.typeDialog({
      propertyId: this.propertyId(),
      systems: this.register.value()?.systems ?? [],
      type,
      buildings: this.buildings,
      units: this.units,
    });
  }

  private async typeDialog(data: KeyTypeDialogData): Promise<void> {
    const saved = await firstValueFrom(
      this.dialog.open(KeyTypeDialog, { data, ...dialogSize('s') }).afterClosed(),
    );
    if (saved) {
      this.reload();
    }
  }

  /** "Add keys" with a number (requirement 216). */
  protected async more(type: KeyTypeResponse): Promise<void> {
    const data: AddKeysDialogData = { typeId: type.id, typeName: type.name };
    const added = await firstValueFrom(
      this.dialog.open(AddKeysDialog, { data, ...dialogSize('s') }).afterClosed(),
    );
    if (added) {
      this.reload();
    }
  }

  protected async move(mode: 'ISSUE' | 'RETURN'): Promise<void> {
    const keys = this.allKeys()
      .filter((k) => this.selected().includes(k.key.id))
      .map((k) => ({ id: k.key.id, label: `${k.type.name} ${k.key.number}` }));
    const data: KeyMoveDialogData = { propertyId: this.propertyId(), mode, keys };
    const result = await firstValueFrom(
      this.dialog.open(KeyMoveDialog, { data, ...dialogSize('m') }).afterClosed(),
    );
    if (result) {
      this.selected.set([]);
      this.reload();
    }
  }

  protected async loss(type: KeyTypeResponse, key: KeyItemResponse): Promise<void> {
    const result = await firstValueFrom(
      this.dialog
        .open<KeyLossDialog, unknown, LossResponse | { loss: LossResponse; ticket: true }>(
          KeyLossDialog,
          { data: { id: key.id, label: `${type.name} ${key.number}` }, ...dialogSize('s') },
        )
        .afterClosed(),
    );
    this.reload();
    if (result && 'ticket' in result) {
      const loss = result.loss;
      await this.tickets.edit({
        propertyId: this.propertyId(),
        prefill: {
          title: this.transloco.translate('keys.cylinderTitle', {
            key: `${loss.keyTypeName} ${loss.number}`,
          }),
          description: this.transloco.translate('keys.cylinderDescription', {
            locks: loss.affectedLocks.join(', '),
          }),
        },
      });
    }
  }

  protected async found(key: KeyItemResponse): Promise<void> {
    try {
      await this.api.invoke(recordKeyFound, { id: key.id, body: {} });
      this.feedback.saved();
      this.reload();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.reload());
    }
  }
}
