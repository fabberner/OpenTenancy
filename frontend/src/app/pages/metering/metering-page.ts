import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  inject,
  resource,
  signal,
  untracked,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';

import {
  Api,
  MeteringBillingUnitResponse,
  MeteringResidentialUnitResponse,
  MeteringServiceResponse,
  deleteMeteringService,
  downloadConsumptionLetters,
  fetchMeteringService,
  generateConsumptionInformation,
  listMeteringBillingUnits,
  listMeteringServices,
  listProperties,
  listUnits,
  mapMeteringBillingUnit,
  mapMeteringResidentialUnit,
  testMeteringService,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { ConfirmDialog } from '../../core/dialog/confirm-dialog';
import { saveFile } from '../../core/files/save-file';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';
import { MonthField, MonthPicker } from '../../core/forms/month-picker';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { HelpLink } from '../../help/help-link';
import { MeteringImportDialog } from './metering-import-dialog';
import { MeteringServiceDialog } from './metering-service-dialog';
import { Notify } from '../../core/notify';
import { dialogSize } from '../../core/dialog/dialog-size';
import { EmptyState } from '../../core/layout/empty-state';
import { PageHeader } from '../../core/layout/page-header';

/** The previous month as "YYYY-MM": the month the information is about. */
function previousMonth(): string {
  const today = new Date();
  const month = new Date(today.getFullYear(), today.getMonth() - 1, 1);
  return `${month.getFullYear()}-${String(month.getMonth() + 1).padStart(2, '0')}`;
}

/**
 * Settings › Metering services (requirement 183, decisions 522–525): accesses to metering companies through the bved
 * web service or files, the mapping of their billing and residential units to properties and units, the import of
 * files and the monthly information to the tenants.
 */
@Component({
  selector: 'ot-metering-page',
  imports: [
    PageHeader,
    EmptyState,
    DATE_PICKER,
    FormsModule,
    HelpLink,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    MatTooltipModule,
    MonthField,
    MonthPicker,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styles: `
    .header {
      display: flex;
      align-items: center;
      gap: var(--ot-space-2);
      flex-wrap: wrap;
    }
    .spacer {
      flex: 1;
    }
    .services {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(min(100%, 20rem), 1fr));
      gap: var(--ot-space-3);
    }
    .service {
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: 12px;
      padding: var(--ot-space-3) var(--ot-space-4);
      cursor: pointer;
    }
    .service.selected {
      border-color: var(--mat-sys-primary);
      box-shadow: inset 0 0 0 1px var(--mat-sys-primary);
    }
    .service h3 {
      margin: 0 0 var(--ot-space-1);
      font: var(--mat-sys-title-medium);
    }
    .meta {
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
      margin: 2px 0;
    }
    .problem {
      color: var(--mat-sys-error);
      font: var(--mat-sys-body-small);
    }
    .actions {
      display: flex;
      flex-wrap: wrap;
      gap: var(--ot-space-1);
      margin-top: var(--ot-space-2);
    }
    table {
      border-collapse: collapse;
      width: 100%;
    }
    th,
    td {
      text-align: left;
      vertical-align: middle;
      padding: var(--ot-space-1) var(--ot-space-3) var(--ot-space-1) 0;
      border-bottom: 1px solid var(--mat-sys-outline-variant);
      font: var(--mat-sys-body-medium);
    }
    th {
      font: var(--mat-sys-title-small);
    }
    tr.billing td {
      background: var(--mat-sys-surface-container-low);
    }
    td.residential {
      padding-left: var(--ot-space-5);
    }
    td mat-form-field {
      width: 100%;
      min-width: 10rem;
    }
    .codes {
      color: var(--mat-sys-error);
      font: var(--mat-sys-body-small);
    }
    .information {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: var(--ot-space-2) var(--ot-space-4);
    }
    .scroll {
      overflow-x: auto;
    }
  `,
  template: `
    <ng-container *transloco="let t; read: 'metering'">
      <ot-page-header>
        <div class="ot-title">
          <h1>{{ t('title') }}</h1>
          <ot-help-link chapter="consumption-information" anchor="metering-services" />
        </div>
        <ng-container ngProjectAs="[pageHeaderActions]">
          @if (currentUser.isAdmin()) {
            <button matButton="filled" type="button" data-testid="metering-add" (click)="edit()">
              <mat-icon>add</mat-icon>{{ t('add') }}
            </button>
          }
        </ng-container>
      </ot-page-header>
      <p class="meta">{{ t('intro') }}</p>

      @if (services.hasValue()) {
        @if (services.value().length === 0) {
          <ot-empty-state [text]="t('empty')" data-testid="metering-empty" />
        }
        <div class="services">
          @for (s of services.value(); track s.id) {
            <div
              class="service"
              role="button"
              tabindex="0"
              [class.selected]="selectedId() === s.id"
              [attr.data-testid]="'metering-service-' + s.id"
              (click)="selectedId.set(s.id)"
              (keydown.enter)="selectedId.set(s.id)"
            >
              <h3>{{ s.name }}</h3>
              <p class="meta">{{ t('authTypes.' + s.authType) }}</p>
              <p class="meta">
                {{ t('counts', { billingUnits: s.billingUnits, unmapped: s.unmapped }) }}
              </p>
              @if (s.lastFetchAt) {
                <p class="meta">{{ t('lastFetch', { at: dateTime(s.lastFetchAt) }) }}</p>
              }
              @if (s.lastProblem) {
                <p class="problem" [attr.data-testid]="'metering-problem-' + s.id">
                  {{ t('problems.' + s.lastProblem, { failures: s.failures }) }}
                </p>
              }
              <div class="actions">
                @if (s.authType !== 'FILE') {
                  <button
                    matButton
                    type="button"
                    [disabled]="busy()"
                    [attr.data-testid]="'metering-test-' + s.id"
                    (click)="test(s); $event.stopPropagation()"
                  >
                    {{ t('test') }}
                  </button>
                  <button
                    matButton
                    type="button"
                    [disabled]="busy()"
                    [attr.data-testid]="'metering-fetch-' + s.id"
                    (click)="fetch(s); $event.stopPropagation()"
                  >
                    {{ t('fetch') }}
                  </button>
                }
                <button
                  matButton
                  type="button"
                  [disabled]="busy()"
                  [attr.data-testid]="'metering-import-' + s.id"
                  (click)="importFile(s); $event.stopPropagation()"
                >
                  {{ t('importFile') }}
                </button>
                @if (currentUser.isAdmin()) {
                  <button
                    matIconButton
                    type="button"
                    [matTooltip]="t('edit')"
                    [attr.aria-label]="t('edit')"
                    [attr.data-testid]="'metering-edit-' + s.id"
                    (click)="edit(s); $event.stopPropagation()"
                  >
                    <mat-icon>edit</mat-icon>
                  </button>
                  <button
                    matIconButton
                    type="button"
                    [matTooltip]="t('delete')"
                    [attr.aria-label]="t('delete')"
                    [attr.data-testid]="'metering-delete-' + s.id"
                    (click)="remove(s); $event.stopPropagation()"
                  >
                    <mat-icon>delete</mat-icon>
                  </button>
                }
              </div>
            </div>
          }
        </div>
      }

      @if (selected(); as s) {
        <section class="ot-section" data-testid="metering-units">
          <h2>{{ t('units.title', { name: s.name }) }}</h2>
          <p class="meta">{{ t('units.hint') }}</p>
          @if (billingUnits.hasValue()) {
            @if (billingUnits.value().length === 0) {
              <ot-empty-state [text]="t('units.empty')" />
            } @else {
              <div class="scroll">
                <table class="ot-table">
                  <tr>
                    <th>{{ t('units.number') }}</th>
                    <th>{{ t('units.ourNumber') }}</th>
                    <th>{{ t('units.assignedTo') }}</th>
                    <th>{{ t('units.lastPeriod') }}</th>
                  </tr>
                  @for (b of billingUnits.value(); track b.id) {
                    <tr class="billing" [attr.data-testid]="'metering-billing-unit-' + b.mscNumber">
                      <td>{{ b.mscNumber }}</td>
                      <td>{{ b.pmNumber }}</td>
                      <td>
                        <mat-form-field subscriptSizing="dynamic">
                          <mat-label>{{ t('units.property') }}</mat-label>
                          <mat-select
                            [value]="b.propertyId ?? null"
                            [attr.data-testid]="'metering-property-' + b.mscNumber"
                            (selectionChange)="mapProperty(b, $event.value)"
                          >
                            <mat-option [value]="null">{{ t('units.none') }}</mat-option>
                            @for (p of properties(); track p.id) {
                              <mat-option [value]="p.id">{{ p.name }}</mat-option>
                            }
                          </mat-select>
                        </mat-form-field>
                      </td>
                      <td>
                        @if (!b.consumptionData) {
                          <span class="codes">{{ t('units.notEnabled') }}</span>
                        }
                        @for (code of b.remarkCodes; track code) {
                          <span class="codes">{{ t('remarkCodes.' + code) }}</span>
                        }
                      </td>
                    </tr>
                    @for (r of b.residentialUnits; track r.id) {
                      <tr [attr.data-testid]="'metering-residential-unit-' + r.mscNumber">
                        <td class="residential">{{ r.mscNumber }}</td>
                        <td>{{ r.pmNumber }}</td>
                        <td>
                          @if (b.propertyId) {
                            <mat-form-field subscriptSizing="dynamic">
                              <mat-label>{{ t('units.unit') }}</mat-label>
                              <mat-select
                                [value]="r.unitId ?? null"
                                [attr.data-testid]="'metering-unit-' + r.mscNumber"
                                (selectionChange)="mapUnit(r, $event.value)"
                              >
                                <mat-option [value]="null">{{ t('units.none') }}</mat-option>
                                @for (u of unitsOf(b.propertyId); track u.id) {
                                  <mat-option [value]="u.id">{{ u.name }}</mat-option>
                                }
                              </mat-select>
                            </mat-form-field>
                          } @else {
                            <span class="meta">{{ t('units.propertyFirst') }}</span>
                          }
                        </td>
                        <td>
                          {{ r.lastPeriod ?? '–' }}
                          @for (code of r.remarkCodes; track code) {
                            <span class="codes">{{ t('remarkCodes.' + code) }}</span>
                          }
                        </td>
                      </tr>
                    }
                  }
                </table>
              </div>
            }
          }
        </section>
      }

      <section class="ot-section" data-testid="metering-information">
        <h2>{{ t('information.title') }}</h2>
        <p class="meta">{{ t('information.hint') }}</p>
        <div class="information">
          <mat-form-field otMonthField subscriptSizing="dynamic">
            <mat-label>{{ t('information.month') }}</mat-label>
            <input
              matInput
              [matDatepicker]="monthPicker"
              [ngModel]="month()"
              (ngModelChange)="month.set($event ?? '')"
              data-testid="metering-month"
            />
            <mat-datepicker-toggle matIconSuffix [for]="monthPicker" />
            <mat-datepicker #monthPicker otMonthPicker />
          </mat-form-field>
          <button
            matButton="outlined"
            type="button"
            [disabled]="busy() || !month()"
            data-testid="metering-generate"
            (click)="generate()"
          >
            {{ t('information.generate') }}
          </button>
          @if (currentUser.canWriteLetters()) {
            <button
              matButton
              type="button"
              [disabled]="busy() || !month()"
              data-testid="metering-letters"
              (click)="letters()"
            >
              <mat-icon>print</mat-icon>{{ t('information.letters') }}
            </button>
          }
        </div>
      </section>
    </ng-container>
  `,
})
export class MeteringPage {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly notify = inject(Notify);
  private readonly transloco = inject(TranslocoService);
  private readonly feedback = inject(SaveFeedback);
  protected readonly currentUser = inject(CurrentUserService);

  protected readonly busy = signal(false);
  protected readonly selectedId = signal<number | null>(null);
  protected readonly month = signal(previousMonth());

  protected readonly services = resource({
    loader: () => this.api.invoke(listMeteringServices),
  });
  protected readonly selected = computed(() => {
    if (!this.services.hasValue()) {
      return undefined;
    }
    const list = this.services.value();
    return list.find((s) => s.id === this.selectedId()) ?? list[0];
  });
  protected readonly billingUnits = resource({
    params: () => {
      const s = this.selected();
      return s ? { id: s.id } : undefined;
    },
    loader: ({ params }) => this.api.invoke(listMeteringBillingUnits, { id: params.id }),
  });
  private readonly propertyList = resource({
    loader: () => this.api.invoke(listProperties, { size: 100, sort: 'name' }),
  });
  protected readonly properties = computed(() =>
    this.propertyList.hasValue() ? this.propertyList.value().items : [],
  );
  /** Units of the mapped properties, loaded once per property. */
  private readonly units = signal<Record<number, readonly { id: number; name: string }[]>>({});

  constructor() {
    // The units of the properties the billing units are assigned to, loaded once per property.
    effect(() => {
      if (!this.billingUnits.hasValue()) {
        return;
      }
      const ids = [
        ...new Set(
          this.billingUnits
            .value()
            .map((b) => b.propertyId)
            .filter((id): id is number => id != null),
        ),
      ];
      for (const id of ids.filter((id) => !untracked(this.units)[id])) {
        void this.api.invoke(listUnits, { propertyId: id }).then((list) =>
          this.units.update((all) => ({
            ...all,
            [id]: list.map((u) => ({ id: u.id, name: u.name })),
          })),
        );
      }
    });
  }

  protected unitsOf(propertyId: number): readonly { id: number; name: string }[] {
    return this.units()[propertyId] ?? [];
  }

  protected dateTime(value: string): string {
    return new Intl.DateTimeFormat(this.transloco.getActiveLang(), {
      dateStyle: 'medium',
      timeStyle: 'short',
      timeZone: 'Europe/Berlin',
    }).format(new Date(value));
  }

  protected async edit(service?: MeteringServiceResponse): Promise<void> {
    const saved = await firstValueFrom(
      this.dialog
        .open(MeteringServiceDialog, { data: { service }, ...dialogSize('m') })
        .afterClosed(),
    );
    if (saved) {
      this.services.reload();
      if (saved !== 'reload') {
        this.selectedId.set(saved.id);
      }
    }
  }

  protected async remove(service: MeteringServiceResponse): Promise<void> {
    const confirmed = await firstValueFrom(
      this.dialog
        .open(ConfirmDialog, {
          data: {
            titleKey: 'metering.deleteTitle',
            messageKey: 'metering.deleteMessage',
            messageParams: { name: service.name },
            confirmKey: 'metering.delete',
          },
        })
        .afterClosed(),
    );
    if (!confirmed) {
      return;
    }
    await this.run(async () => {
      await this.api.invoke(deleteMeteringService, { id: service.id, version: service.version });
      this.selectedId.set(null);
      this.services.reload();
    });
  }

  protected async test(service: MeteringServiceResponse): Promise<void> {
    await this.run(async () => {
      const result = await this.api.invoke(testMeteringService, { id: service.id });
      this.message('metering.tested', { count: result.billingUnits });
    });
  }

  protected async fetch(service: MeteringServiceResponse): Promise<void> {
    this.selectedId.set(service.id);
    await this.run(async () => {
      const result = await this.api.invoke(fetchMeteringService, { id: service.id });
      this.message('metering.fetched', { values: result.values, unmapped: result.unmapped });
      this.services.reload();
      this.billingUnits.reload();
    });
  }

  protected async importFile(service: MeteringServiceResponse): Promise<void> {
    this.selectedId.set(service.id);
    const imported = await firstValueFrom(
      this.dialog
        .open(MeteringImportDialog, { data: { service }, ...dialogSize('m') })
        .afterClosed(),
    );
    if (imported) {
      this.services.reload();
      this.billingUnits.reload();
    }
  }

  protected async mapProperty(unit: MeteringBillingUnitResponse, propertyId: number | null) {
    await this.run(async () => {
      await this.api.invoke(mapMeteringBillingUnit, {
        id: unit.id,
        body: { ...(propertyId ? { propertyId } : {}), version: unit.version },
      });
      this.billingUnits.reload();
      this.services.reload();
    });
  }

  protected async mapUnit(unit: MeteringResidentialUnitResponse, unitId: number | null) {
    await this.run(async () => {
      await this.api.invoke(mapMeteringResidentialUnit, {
        id: unit.id,
        body: { ...(unitId ? { unitId } : {}), version: unit.version },
      });
      this.billingUnits.reload();
      this.services.reload();
    });
  }

  protected async generate(): Promise<void> {
    await this.run(async () => {
      const result = await this.api.invoke(generateConsumptionInformation, {
        month: this.month().slice(0, 7),
      });
      this.message('metering.information.generated', {
        portal: result.portal,
        email: result.email,
        letter: result.letter,
      });
    });
  }

  protected async letters(): Promise<void> {
    await this.run(async () => {
      const month = this.month().slice(0, 7);
      const pdf = await this.api.invoke(downloadConsumptionLetters, { month });
      if (!pdf || pdf.size === 0) {
        this.message('metering.information.noLetters', {});
        return;
      }
      saveFile(pdf, `consumption-letters-${month}.pdf`);
    });
  }

  private async run(work: () => Promise<void>): Promise<void> {
    this.busy.set(true);
    try {
      await work();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.services.reload());
    } finally {
      this.busy.set(false);
    }
  }

  private message(key: string, params: Record<string, unknown>): void {
    this.notify.confirm(this.transloco.translate(key, params));
  }
}
