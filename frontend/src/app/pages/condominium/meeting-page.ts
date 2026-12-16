import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  inject,
  input,
  resource,
  signal,
} from '@angular/core';
import { FormArray, FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';

import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective } from '@jsverse/transloco';
import { PageHeader } from '../../core/layout/page-header';

import {
  AgendaItemRequest,
  AgendaItemResponse,
  Api,
  MeetingResponse,
  MeetingUnit,
  VoteDto,
  cancelMeeting,
  closeMeeting,
  downloadMeetingInvitation,
  downloadMeetingMinutes,
  getMeeting,
  inviteMeeting,
  listBudgets,
  listCommunityStatements,
  listCostTypes,
  saveAgenda,
  saveAttendance,
  saveVotes,
  updateMeeting,
  uploadSignedMinutes,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { saveFile } from '../../core/files/save-file';
import { formatDate, formatDateTime, formatDecimal } from '../../core/format';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { BUDGET_KEYS } from './community-page';
import { HelpLink } from '../../help/help-link';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';

type Effect = 'NONE' | 'BUDGET' | 'STATEMENT' | 'LEVY' | 'KEY';
type Choice = VoteDto['choice'] | '';
type Mode = NonNullable<MeetingUnit['mode']>;

/** "2027-05-10T18:00" in Berlin time for a datetime-local input. */
export function localDateTime(value: string): string {
  const parts = new Intl.DateTimeFormat('sv-SE', {
    timeZone: 'Europe/Berlin',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
  }).format(new Date(value));
  return parts.replace(' ', 'T');
}

function itemForm(item?: AgendaItemResponse) {
  const effect: Effect = item?.budgetId
    ? 'BUDGET'
    : item?.statementId
      ? 'STATEMENT'
      : item?.specialLevy
        ? 'LEVY'
        : item?.keyChange
          ? 'KEY'
          : 'NONE';
  return new FormGroup({
    id: new FormControl<number | null>(item?.id ?? null),
    title: new FormControl(item?.title ?? '', {
      nonNullable: true,
      validators: Validators.required,
    }),
    proposal: new FormControl(item?.proposal ?? '', { nonNullable: true }),
    kind: new FormControl<AgendaItemRequest['kind']>(item?.kind ?? 'RESOLUTION', {
      nonNullable: true,
    }),
    majority: new FormControl<AgendaItemRequest['majority']>(item?.majority ?? 'SIMPLE', {
      nonNullable: true,
    }),
    effect: new FormControl<Effect>(effect, { nonNullable: true }),
    budgetId: new FormControl<number | null>(item?.budgetId ?? null),
    statementId: new FormControl<number | null>(item?.statementId ?? null),
    levyPurpose: new FormControl(item?.specialLevy?.purpose ?? '', { nonNullable: true }),
    levyAmount: new FormControl<number | null>(item?.specialLevy?.amount ?? null),
    levyKey: new FormControl<string>(item?.specialLevy?.allocationKey ?? 'CO_OWNERSHIP_SHARE', {
      nonNullable: true,
    }),
    levyDue: new FormControl(item?.specialLevy?.dueDate ?? '', { nonNullable: true }),
    keyCostTypeId: new FormControl<number | null>(item?.keyChange?.costTypeId ?? null),
    keyKey: new FormControl(item?.keyChange?.allocationKey ?? 'CO_OWNERSHIP_SHARE', {
      nonNullable: true,
    }),
    keyFrom: new FormControl(item?.keyChange?.validFrom ?? '', { nonNullable: true }),
  });
}

type ItemForm = ReturnType<typeof itemForm>;

/**
 * An owners' meeting (requirement 031): details, agenda with linked budget, statement, levy or key change,
 * invitation, attendance and votes with the live result, closing with minutes and register entries.
 */
@Component({
  selector: 'ot-meeting-page',
  imports: [
    PageHeader,
    MatTooltipModule,
    DATE_PICKER,
    HelpLink,
    ReactiveFormsModule,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatProgressBarModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: '../properties/property-detail-page.scss',
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      @if (meeting.isLoading()) {
        <mat-progress-bar mode="indeterminate" />
      }
      @if (meeting.hasValue()) {
        @let d = meeting.value();
        @let m = d.meeting;
        <!-- Requirement 133: the common page header. -->
        <ot-page-header
          [crumbs]="[{ label: d.communityName, link: ['/communities', m.communityId] }]"
        >
          <div class="ot-title">
            <h1 data-testid="meeting-title">
              {{ t('meetings.kinds.' + m.kind) }} · {{ formatDateTime(m.startsAt, lang) }}
            </h1>
            <ot-help-link chapter="weg-meetings" anchor="meeting" />
          </div>
        </ot-page-header>
        <p data-testid="meeting-status">
          {{ t('meetings.statuses.' + m.status) }} · {{ m.place }}
          @if (m.online) {
            · {{ t('meetings.online') }}
          }
          · {{ t('meetings.principles.' + d.votingPrinciple) }}
        </p>
        @if (open() && d.lateInvitation) {
          <p class="warn" role="alert" data-testid="meeting-late">{{ t('meetings.late') }}</p>
        }
        <div class="actions">
          <button matButton="tonal" type="button" (click)="downloadInvitation()">
            <mat-icon>picture_as_pdf</mat-icon>{{ t('meetings.invitationPdf') }}
          </button>
          @if (m.status === 'HELD') {
            <button
              matButton="tonal"
              type="button"
              (click)="downloadMinutes()"
              data-testid="meeting-minutes"
            >
              <mat-icon>picture_as_pdf</mat-icon>{{ t('meetings.minutesPdf') }}
            </button>
          }
          @if (canEdit() && m.status === 'PLANNED') {
            <button
              matButton="filled"
              type="button"
              (click)="invite()"
              [disabled]="busy()"
              data-testid="meeting-invite"
            >
              <mat-icon>send</mat-icon>{{ t('meetings.invite') }}
            </button>
          }
          @if (canEdit() && open()) {
            <button matButton type="button" (click)="cancel()" [disabled]="busy()">
              {{ t('meetings.cancel') }}
            </button>
          }
        </div>
        @if (byPost().length > 0) {
          <p class="hint" data-testid="meeting-by-post">
            {{ t('meetings.byPost', { names: byPost().join('; ') }) }}
          </p>
        }

        @if (canEdit() && open()) {
          <h2>{{ t('meetings.details') }}</h2>
          <form
            class="inline"
            [formGroup]="detailsForm"
            (submit)="$event.preventDefault(); saveDetails()"
          >
            <mat-form-field>
              <mat-label>{{ t('meetings.kind') }}</mat-label>
              <mat-select formControlName="kind">
                <mat-option value="ORDINARY">{{ t('meetings.kinds.ORDINARY') }}</mat-option>
                <mat-option value="EXTRAORDINARY">{{
                  t('meetings.kinds.EXTRAORDINARY')
                }}</mat-option>
              </mat-select>
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('meetings.startsAt') }}</mat-label>
              <input matInput type="datetime-local" formControlName="startsAt" />
            </mat-form-field>
            <mat-form-field class="wide">
              <mat-label>{{ t('meetings.place') }}</mat-label>
              <input matInput formControlName="place" />
            </mat-form-field>
            <mat-checkbox formControlName="online">{{ t('meetings.online') }}</mat-checkbox>
            <button matButton="tonal" type="submit" [disabled]="busy()">
              {{ t('common.save') }}
            </button>
          </form>
        }

        <h2>{{ t('meetings.agenda') }}</h2>
        @if (canEdit() && open()) {
          <form (submit)="$event.preventDefault(); saveItems()">
            @for (item of items.controls; track $index; let i = $index) {
              <div class="item" [formGroup]="item" [attr.data-testid]="'agenda-' + i">
                <div class="inline">
                  <strong>TOP {{ i + 1 }}</strong>
                  <mat-form-field class="wide">
                    <mat-label>{{ t('meetings.itemTitle') }}</mat-label>
                    <input matInput formControlName="title" data-testid="item-title" />
                  </mat-form-field>
                  <mat-form-field>
                    <mat-label>{{ t('meetings.itemKind') }}</mat-label>
                    <mat-select formControlName="kind">
                      <mat-option value="RESOLUTION">{{
                        t('meetings.itemKinds.RESOLUTION')
                      }}</mat-option>
                      <mat-option value="INFORMATION">{{
                        t('meetings.itemKinds.INFORMATION')
                      }}</mat-option>
                    </mat-select>
                  </mat-form-field>
                  <mat-form-field>
                    <mat-label>{{ t('meetings.majority') }}</mat-label>
                    <mat-select formControlName="majority">
                      @for (maj of majorities; track maj) {
                        <mat-option [value]="maj">{{ t('meetings.majorities.' + maj) }}</mat-option>
                      }
                    </mat-select>
                  </mat-form-field>
                  <button
                    matIconButton
                    type="button"
                    (click)="items.removeAt(i)"
                    [attr.aria-label]="t('common.delete')"
                    [matTooltip]="t('common.delete')"
                  >
                    <mat-icon>delete</mat-icon>
                  </button>
                </div>
                <mat-form-field class="full">
                  <mat-label>{{ t('meetings.proposal') }}</mat-label>
                  <textarea
                    matInput
                    rows="2"
                    formControlName="proposal"
                    data-testid="item-proposal"
                  ></textarea>
                </mat-form-field>
                @if (item.controls.kind.value === 'RESOLUTION') {
                  <div class="inline">
                    <mat-form-field>
                      <mat-label>{{ t('meetings.effect') }}</mat-label>
                      <mat-select formControlName="effect" [attr.data-testid]="'item-effect-' + i">
                        @for (e of effects; track e) {
                          <mat-option [value]="e">{{ t('meetings.effects.' + e) }}</mat-option>
                        }
                      </mat-select>
                    </mat-form-field>
                    @switch (item.controls.effect.value) {
                      @case ('BUDGET') {
                        <mat-form-field>
                          <mat-label>{{ t('condominium.budget') }}</mat-label>
                          <mat-select formControlName="budgetId">
                            @for (b of budgets.value() ?? []; track b.id) {
                              <mat-option [value]="b.id"
                                >{{ b.year }} ·
                                {{ t('condominium.budgetStatuses.' + b.status) }}</mat-option
                              >
                            }
                          </mat-select>
                        </mat-form-field>
                      }
                      @case ('STATEMENT') {
                        <mat-form-field>
                          <mat-label>{{ t('condominium.statements.title') }}</mat-label>
                          <mat-select formControlName="statementId">
                            @for (s of statements.value() ?? []; track s.id) {
                              <mat-option [value]="s.id"
                                >{{ s.year }} ·
                                {{ t('condominium.statements.statuses.' + s.status) }}</mat-option
                              >
                            }
                          </mat-select>
                        </mat-form-field>
                      }
                      @case ('LEVY') {
                        <mat-form-field>
                          <mat-label>{{ t('condominium.purpose') }}</mat-label>
                          <input matInput formControlName="levyPurpose" />
                        </mat-form-field>
                        <mat-form-field>
                          <mat-label>{{ t('condominium.amount') }}</mat-label>
                          <input matInput type="number" step="0.01" formControlName="levyAmount" />
                        </mat-form-field>
                        <mat-form-field>
                          <mat-label>{{ t('condominium.key') }}</mat-label>
                          <mat-select formControlName="levyKey">
                            @for (k of keys; track k) {
                              <mat-option [value]="k">{{ t('condominium.keys.' + k) }}</mat-option>
                            }
                          </mat-select>
                        </mat-form-field>
                        <mat-form-field>
                          <mat-label>{{ t('condominium.dueDate') }}</mat-label>
                          <input
                            [matDatepicker]="pickerLevydue"
                            matInput
                            formControlName="levyDue"
                          />
                          <mat-datepicker-toggle matIconSuffix [for]="pickerLevydue" />
                          <mat-datepicker #pickerLevydue />
                        </mat-form-field>
                      }
                      @case ('KEY') {
                        <mat-form-field>
                          <mat-label>{{ t('condominium.costType') }}</mat-label>
                          <mat-select formControlName="keyCostTypeId">
                            @for (c of costTypes.value() ?? []; track c.id) {
                              <mat-option [value]="c.id">{{ c.name }}</mat-option>
                            }
                          </mat-select>
                        </mat-form-field>
                        <mat-form-field>
                          <mat-label>{{ t('condominium.key') }}</mat-label>
                          <mat-select formControlName="keyKey">
                            @for (k of communityKeys; track k) {
                              <mat-option [value]="k">{{
                                t('condominium.statements.keys.' + k)
                              }}</mat-option>
                            }
                          </mat-select>
                        </mat-form-field>
                        <mat-form-field>
                          <mat-label>{{ t('meetings.validFrom') }}</mat-label>
                          <input
                            [matDatepicker]="pickerKeyfrom"
                            matInput
                            formControlName="keyFrom"
                          />
                          <mat-datepicker-toggle matIconSuffix [for]="pickerKeyfrom" />
                          <mat-datepicker #pickerKeyfrom />
                        </mat-form-field>
                      }
                    }
                  </div>
                }
              </div>
            }
            <div class="actions">
              <button
                matButton
                type="button"
                (click)="items.push(newItem())"
                data-testid="item-add"
              >
                <mat-icon>add</mat-icon>{{ t('meetings.addItem') }}
              </button>
              <button
                matButton="filled"
                type="submit"
                [disabled]="busy()"
                data-testid="agenda-save"
              >
                {{ t('meetings.saveAgenda') }}
              </button>
            </div>
          </form>
        } @else {
          <ol class="agenda">
            @for (item of d.items; track item.id) {
              <li>
                <strong>{{ item.title }}</strong>
                @if (item.proposal) {
                  <div>{{ item.proposal }}</div>
                }
                @if (item.resolution) {
                  <div class="hint">
                    {{ t('meetings.registered', { number: item.resolution.number }) }} ·
                    {{ t('meetings.results.' + item.resolution.result) }}
                  </div>
                }
              </li>
            }
          </ol>
        }

        @if (d.items.length > 0 && m.status !== 'CANCELLED') {
          <h2>{{ t('meetings.attendance') }}</h2>
          <p class="hint" data-testid="meeting-represented">
            {{
              t('meetings.represented', {
                weight: formatDecimal(d.representedWeight, lang, 4),
                total: formatDecimal(d.totalWeight, lang, 4),
                shares: formatDecimal(d.representedShares, lang, 4),
                totalShares: formatDecimal(d.totalShares, lang, 4),
              })
            }}
          </p>
          <table class="table" data-testid="meeting-attendance">
            <thead>
              <tr>
                <th>{{ t('condominium.unit') }}</th>
                <th class="number">{{ t('condominium.share') }}</th>
                <th>{{ t('condominium.owners') }}</th>
                <th>{{ t('meetings.mode') }}</th>
              </tr>
            </thead>
            <tbody>
              @for (u of d.units; track u.unitId) {
                <tr>
                  <td>{{ u.name }}</td>
                  <td class="number">{{ formatDecimal(u.share, lang, 4) }}</td>
                  <td>{{ ownerNames(u) }}</td>
                  <td>
                    @if (canEdit() && open()) {
                      <div class="inline">
                        <mat-select
                          class="mode"
                          [value]="modes()[u.unitId] ?? 'ABSENT'"
                          (selectionChange)="setMode(u.unitId, $event.value)"
                          [attr.data-testid]="'mode-' + u.name"
                          [attr.aria-label]="t('meetings.mode')"
                        >
                          @for (mo of modeOptions; track mo) {
                            <mat-option [value]="mo">{{ t('meetings.modes.' + mo) }}</mat-option>
                          }
                        </mat-select>
                        @if (modes()[u.unitId] === 'PROXY') {
                          <input
                            class="proxy"
                            [value]="proxies()[u.unitId] ?? ''"
                            (input)="setProxy(u.unitId, $any($event.target).value)"
                            [attr.aria-label]="t('meetings.proxyHolder')"
                            [placeholder]="t('meetings.proxyHolder')"
                          />
                        }
                      </div>
                    } @else {
                      {{ t('meetings.modes.' + (u.mode ?? 'ABSENT')) }}
                      @if (u.proxyHolder) {
                        · {{ u.proxyHolder }}
                      }
                    }
                  </td>
                </tr>
              }
            </tbody>
          </table>
          @if (canEdit() && open()) {
            <button
              matButton="tonal"
              type="button"
              (click)="saveModes()"
              [disabled]="busy()"
              data-testid="attendance-save"
            >
              {{ t('meetings.saveAttendance') }}
            </button>
          }

          <h2>{{ t('meetings.votes') }}</h2>
          @for (item of resolutionItems(); track item.id) {
            <div class="vote" [attr.data-testid]="'vote-' + item.position">
              <h3>TOP {{ item.position }}: {{ item.title }}</h3>
              <p class="hint">{{ t('meetings.majorities.' + item.majority) }}</p>
              @if (canEdit() && open()) {
                <table class="table">
                  <tbody>
                    @for (u of representedUnits(); track u.unitId) {
                      @for (o of u.owners; track o.contactId) {
                        <tr>
                          <td>{{ u.name }}</td>
                          <td>{{ o.name }}</td>
                          <td>
                            <mat-select
                              class="mode"
                              [value]="choice(item.id, u.unitId, o.contactId)"
                              (selectionChange)="
                                setChoice(item.id, u.unitId, o.contactId, $event.value)
                              "
                              [attr.data-testid]="'choice-' + item.position + '-' + u.name"
                              [attr.aria-label]="t('meetings.choice')"
                            >
                              <mat-option value="">–</mat-option>
                              @for (c of choices; track c) {
                                <mat-option [value]="c">{{
                                  t('meetings.choices.' + c)
                                }}</mat-option>
                              }
                            </mat-select>
                          </td>
                        </tr>
                      }
                    }
                  </tbody>
                </table>
                <button
                  matButton="tonal"
                  type="button"
                  (click)="saveItemVotes(item)"
                  [disabled]="busy()"
                  [attr.data-testid]="'votes-save-' + item.position"
                >
                  {{ t('meetings.saveVotes') }}
                </button>
              }
              @if (item.result; as r) {
                <p
                  [class.accepted]="r.accepted"
                  [class.warn]="!r.accepted"
                  [attr.data-testid]="'result-' + item.position"
                >
                  {{ t('meetings.results.' + (r.accepted ? 'ACCEPTED' : 'REJECTED')) }}:
                  {{
                    t('meetings.count', {
                      yes: formatDecimal(r.yes, lang, 4),
                      no: formatDecimal(r.no, lang, 4),
                      abstain: formatDecimal(r.abstain, lang, 4),
                    })
                  }}
                  @if (r.invalid > 0) {
                    · {{ t('meetings.invalid', { count: formatDecimal(r.invalid, lang, 4) }) }}
                  }
                  @for (e of r.errors; track e) {
                    · {{ t('meetings.errors.' + e) }}
                  }
                </p>
              }
            </div>
          }

          @if (canEdit() && open()) {
            <h2>{{ t('meetings.close') }}</h2>
            <p class="hint">{{ t('meetings.closeHint') }}</p>
            <form
              class="inline"
              [formGroup]="closeForm"
              (submit)="$event.preventDefault(); close()"
            >
              <mat-form-field>
                <mat-label>{{ t('meetings.chair') }}</mat-label>
                <input matInput formControlName="chairName" data-testid="close-chair" />
              </mat-form-field>
              <mat-form-field>
                <mat-label>{{ t('meetings.writer') }}</mat-label>
                <input matInput formControlName="minutesWriter" />
              </mat-form-field>
              <button
                matButton="filled"
                type="submit"
                [disabled]="busy()"
                data-testid="meeting-close"
              >
                {{ t('meetings.closeAction') }}
              </button>
            </form>
          }
        }

        @if (m.status === 'HELD' && canEdit()) {
          <h2>{{ t('meetings.signedMinutes') }}</h2>
          @if (m.signedMinutesDocumentId) {
            <p data-testid="signed-minutes">{{ t('meetings.signedUploaded') }}</p>
          }
          <input
            type="file"
            accept="application/pdf,image/*"
            (change)="upload($any($event.target).files)"
          />
        }
      }
    </ng-container>
  `,
  styles: `
    .actions,
    .inline {
      display: flex;
      flex-wrap: wrap;
      gap: var(--ot-space-2);
      align-items: baseline;
      margin: var(--ot-space-2) 0;
    }
    .wide {
      min-width: 280px;
    }
    .full {
      width: 100%;
    }
    .item {
      border-left: 3px solid var(--mat-sys-outline-variant);
      padding-left: var(--ot-space-3);
      margin-bottom: var(--ot-space-3);
    }
    .mode {
      width: 160px;
    }
    .proxy {
      width: 160px;
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
    .warn {
      color: var(--mat-sys-error);
    }
    .accepted {
      color: var(--mat-sys-primary);
    }
  `,
})
export class MeetingPage {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  protected readonly currentUser = inject(CurrentUserService);

  readonly id = input.required<string>();

  protected readonly formatDate = formatDate;
  protected readonly formatDateTime = formatDateTime;
  protected readonly formatDecimal = formatDecimal;
  protected readonly keys = BUDGET_KEYS;
  protected readonly communityKeys = ['CO_OWNERSHIP_SHARE', 'UNITS', 'AREA', 'DIRECT'];
  protected readonly majorities: AgendaItemRequest['majority'][] = [
    'SIMPLE',
    'QUALIFIED',
    'UNANIMOUS',
  ];
  protected readonly effects: Effect[] = ['NONE', 'BUDGET', 'STATEMENT', 'LEVY', 'KEY'];
  protected readonly modeOptions: Mode[] = ['PRESENT', 'ONLINE', 'PROXY', 'ABSENT'];
  protected readonly choices: VoteDto['choice'][] = ['YES', 'NO', 'ABSTAIN'];
  protected readonly busy = signal(false);
  protected readonly byPost = signal<string[]>([]);
  protected readonly modes = signal<Record<number, Mode>>({});
  protected readonly proxies = signal<Record<number, string>>({});
  protected readonly votes = signal<Record<string, Choice>>({});

  protected readonly meeting = resource({
    params: () => ({ id: Number(this.id()) }),
    loader: ({ params }) => this.api.invoke(getMeeting, params),
  });
  private readonly communityId = computed(() =>
    this.meeting.hasValue() ? this.meeting.value().meeting.communityId : undefined,
  );
  protected readonly budgets = resource({
    params: () => (this.communityId() ? { id: this.communityId()! } : undefined),
    loader: ({ params }) => this.api.invoke(listBudgets, params),
  });
  protected readonly statements = resource({
    params: () => (this.communityId() ? { id: this.communityId()! } : undefined),
    loader: ({ params }) => this.api.invoke(listCommunityStatements, params),
  });
  protected readonly costTypes = resource({ loader: () => this.api.invoke(listCostTypes, {}) });
  protected readonly open = computed(
    () =>
      this.meeting.hasValue() &&
      (this.meeting.value().meeting.status === 'PLANNED' ||
        this.meeting.value().meeting.status === 'INVITED'),
  );
  protected readonly resolutionItems = computed(() =>
    this.meeting.hasValue()
      ? this.meeting.value().items.filter((i) => i.kind === 'RESOLUTION')
      : [],
  );
  protected readonly representedUnits = computed(() =>
    this.meeting.hasValue()
      ? this.meeting.value().units.filter((u) => u.mode !== undefined && u.mode !== 'ABSENT')
      : [],
  );

  protected readonly detailsForm = new FormGroup({
    kind: new FormControl<'ORDINARY' | 'EXTRAORDINARY'>('ORDINARY', { nonNullable: true }),
    startsAt: new FormControl('', { nonNullable: true, validators: Validators.required }),
    place: new FormControl('', { nonNullable: true, validators: Validators.required }),
    online: new FormControl(false, { nonNullable: true }),
  });
  protected readonly items = new FormArray<ItemForm>([]);
  protected readonly closeForm = new FormGroup({
    chairName: new FormControl('', { nonNullable: true, validators: Validators.required }),
    minutesWriter: new FormControl('', { nonNullable: true }),
  });

  constructor() {
    effect(() => {
      if (this.meeting.hasValue()) {
        this.fill(this.meeting.value());
      }
    });
  }

  protected canEdit(): boolean {
    return (
      this.currentUser.canEditCondominium() &&
      this.meeting.hasValue() &&
      !this.meeting.value().propertyArchived
    );
  }

  protected newItem(): ItemForm {
    return itemForm();
  }

  protected ownerNames(unit: MeetingUnit): string {
    return unit.owners.map((o) => o.name).join('; ');
  }

  protected setMode(unitId: number, mode: Mode): void {
    this.modes.update((m) => ({ ...m, [unitId]: mode }));
  }

  protected setProxy(unitId: number, holder: string): void {
    this.proxies.update((p) => ({ ...p, [unitId]: holder }));
  }

  protected choice(itemId: number, unitId: number, contactId: number): Choice {
    return this.votes()[`${itemId}:${unitId}:${contactId}`] ?? '';
  }

  protected setChoice(itemId: number, unitId: number, contactId: number, choice: Choice): void {
    this.votes.update((v) => ({ ...v, [`${itemId}:${unitId}:${contactId}`]: choice }));
  }

  protected async saveDetails(): Promise<void> {
    if (!this.meeting.hasValue() || this.detailsForm.invalid) {
      this.detailsForm.markAllAsTouched();
      return;
    }
    const v = this.detailsForm.getRawValue();
    const version = this.meeting.value().meeting.version;
    await this.run(async () => {
      this.meeting.set(
        await this.api.invoke(updateMeeting, {
          id: Number(this.id()),
          body: {
            kind: v.kind,
            startsAt: new Date(v.startsAt).toISOString(),
            place: v.place.trim(),
            online: v.online,
            version,
          },
        }),
      );
    });
  }

  protected async saveItems(): Promise<void> {
    if (!this.meeting.hasValue() || this.items.invalid) {
      this.items.markAllAsTouched();
      return;
    }
    const version = this.meeting.value().meeting.version;
    const items = this.items.getRawValue().map((i): AgendaItemRequest => {
      const resolution = i.kind === 'RESOLUTION';
      return {
        ...(i.id !== null ? { id: i.id } : {}),
        title: i.title.trim(),
        ...(i.proposal.trim() ? { proposal: i.proposal.trim() } : {}),
        kind: i.kind,
        majority: i.majority,
        ...(resolution && i.effect === 'BUDGET' && i.budgetId ? { budgetId: i.budgetId } : {}),
        ...(resolution && i.effect === 'STATEMENT' && i.statementId
          ? { statementId: i.statementId }
          : {}),
        ...(resolution && i.effect === 'LEVY'
          ? {
              specialLevy: {
                purpose: i.levyPurpose.trim(),
                amount: i.levyAmount ?? 0,
                allocationKey: i.levyKey as 'CO_OWNERSHIP_SHARE' | 'UNITS' | 'AREA',
                dueDate: i.levyDue,
              },
            }
          : {}),
        ...(resolution && i.effect === 'KEY' && i.keyCostTypeId
          ? {
              keyChange: {
                costTypeId: i.keyCostTypeId,
                allocationKey: i.keyKey,
                validFrom: i.keyFrom,
              },
            }
          : {}),
      };
    });
    await this.run(async () => {
      this.meeting.set(
        await this.api.invoke(saveAgenda, { id: Number(this.id()), body: { version, items } }),
      );
    });
  }

  protected async invite(): Promise<void> {
    await this.run(async () => {
      const invited = await this.api.invoke(inviteMeeting, { id: Number(this.id()) });
      this.byPost.set(invited.byPost);
      this.meeting.set(invited.meeting);
    });
  }

  protected async cancel(): Promise<void> {
    if (!this.meeting.hasValue()) {
      return;
    }
    const version = this.meeting.value().meeting.version;
    await this.run(async () => {
      this.meeting.set(
        await this.api.invoke(cancelMeeting, { id: Number(this.id()), body: { version } }),
      );
    });
  }

  protected async saveModes(): Promise<void> {
    if (!this.meeting.hasValue()) {
      return;
    }
    const attendance = this.meeting.value().units.map((u) => {
      const mode = this.modes()[u.unitId] ?? 'ABSENT';
      return {
        unitId: u.unitId,
        mode,
        ...(mode === 'PROXY' ? { proxyHolder: (this.proxies()[u.unitId] ?? '').trim() } : {}),
      };
    });
    await this.run(async () => {
      this.meeting.set(
        await this.api.invoke(saveAttendance, { id: Number(this.id()), body: { attendance } }),
      );
    });
  }

  protected async saveItemVotes(item: AgendaItemResponse): Promise<void> {
    const votes: VoteDto[] = [];
    for (const u of this.representedUnits()) {
      for (const o of u.owners) {
        const c = this.choice(item.id, u.unitId, o.contactId);
        if (c) {
          votes.push({ unitId: u.unitId, contactId: o.contactId, choice: c });
        }
      }
    }
    await this.run(async () => {
      this.meeting.set(await this.api.invoke(saveVotes, { id: item.id, body: { votes } }));
    });
  }

  protected async close(): Promise<void> {
    if (!this.meeting.hasValue() || this.closeForm.invalid) {
      this.closeForm.markAllAsTouched();
      return;
    }
    const v = this.closeForm.getRawValue();
    const version = this.meeting.value().meeting.version;
    await this.run(async () => {
      this.meeting.set(
        await this.api.invoke(closeMeeting, {
          id: Number(this.id()),
          body: {
            chairName: v.chairName.trim(),
            ...(v.minutesWriter.trim() ? { minutesWriter: v.minutesWriter.trim() } : {}),
            version,
          },
        }),
      );
    });
  }

  protected async upload(files: FileList | null): Promise<void> {
    const file = files?.item(0);
    if (!file) {
      return;
    }
    await this.run(async () => {
      this.meeting.set(
        await this.api.invoke(uploadSignedMinutes, { id: Number(this.id()), body: { file } }),
      );
    });
  }

  protected async downloadInvitation(): Promise<void> {
    const content = await this.api.invoke(downloadMeetingInvitation, { id: Number(this.id()) });
    saveFile(new Blob([content], { type: 'application/pdf' }), 'Einladung.pdf');
  }

  protected async downloadMinutes(): Promise<void> {
    const content = await this.api.invoke(downloadMeetingMinutes, { id: Number(this.id()) });
    saveFile(new Blob([content], { type: 'application/pdf' }), 'Protokoll.pdf');
  }

  private fill(d: MeetingResponse): void {
    const m = d.meeting;
    this.detailsForm.setValue(
      { kind: m.kind, startsAt: localDateTime(m.startsAt), place: m.place, online: m.online },
      { emitEvent: false },
    );
    this.items.clear({ emitEvent: false });
    d.items.forEach((i) => this.items.push(itemForm(i), { emitEvent: false }));
    const modes: Record<number, Mode> = {};
    const proxies: Record<number, string> = {};
    d.units.forEach((u) => {
      if (u.mode) {
        modes[u.unitId] = u.mode;
      }
      if (u.proxyHolder) {
        proxies[u.unitId] = u.proxyHolder;
      }
    });
    this.modes.set(modes);
    this.proxies.set(proxies);
    const votes: Record<string, Choice> = {};
    d.items.forEach((i) =>
      i.votes.forEach((v) => (votes[`${i.id}:${v.unitId}:${v.contactId}`] = v.choice)),
    );
    this.votes.set(votes);
    if (!this.closeForm.controls.chairName.value && m.chairName) {
      this.closeForm.controls.chairName.setValue(m.chairName);
    }
  }

  private async run(action: () => Promise<void>): Promise<void> {
    this.busy.set(true);
    try {
      await action();
      this.feedback.saved();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.meeting.reload());
    } finally {
      this.busy.set(false);
    }
  }
}
