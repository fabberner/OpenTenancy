import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  inject,
  signal,
} from '@angular/core';
import { NgTemplateOutlet } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatListModule } from '@angular/material/list';
import { MatSelectModule } from '@angular/material/select';
import { MatTooltipModule } from '@angular/material/tooltip';

import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import { Api, updateSelectionList } from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { SelectionListName, SelectionLists } from '../../core/contacts/selection-lists.service';
import { pictureTypeLabel } from '../documents/picture-types';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { HelpLink } from '../../help/help-link';
import { Flag } from '../../core/i18n/flag';
import { PageHeader } from '../../core/layout/page-header';
import { Truncated } from '../../core/layout/truncated';

/** All salutations in their fixed order; the settings choose which are offered. */
export const SALUTATIONS = ['MR', 'MS', 'DIVERSE', 'NONE'] as const;

/** Same rule as the backend: letters, digits, spaces and . - ( ), at most 50 characters. */
export const TITLE_PATTERN = /^[\p{L}\p{M}][\p{L}\p{M}0-9 .()-]{0,49}$/u;
export const TRADE_PATTERN = /^[\p{L}\p{M}][\p{L}\p{M}0-9 .()/&-]{0,49}$/u;

/**
 * Selection lists of the contact form (decision 130): which salutations are offered, the academic titles and the
 * countries shown first in country and nationality fields. ADMIN and MANAGER change them, everybody sees them.
 */
@Component({
  selector: 'ot-selection-lists-page',
  imports: [
    Truncated,
    PageHeader,
    MatTooltipModule,
    Flag,
    FormsModule,
    HelpLink,
    MatButtonModule,
    MatCardModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatListModule,
    MatSelectModule,
    NgTemplateOutlet,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <ot-page-header
        ><div class="ot-title">
          <h1>{{ t('selectionLists.title') }}</h1>
          <ot-help-link chapter="organization-settings" anchor="selection-lists" /></div
      ></ot-page-header>
      <p class="hint">{{ t('selectionLists.hint') }}</p>

      <div class="cards">
        <mat-card appearance="outlined" data-testid="list-salutation">
          <mat-card-header>
            <mat-card-title>{{ t('selectionLists.salutations') }}</mat-card-title>
          </mat-card-header>
          <mat-card-content>
            @for (s of salutationCodes; track s) {
              <mat-checkbox
                [checked]="drafts().SALUTATION.includes(s)"
                [disabled]="!canEdit()"
                disabledInteractive
                [matTooltip]="!canEdit() ? t('common.roleMayNotChange') : ''"
                (change)="toggleSalutation(s, $event.checked)"
                [attr.data-testid]="'salutation-' + s"
              >
                {{ t('contacts.salutations.' + s) }}
              </mat-checkbox>
            }
          </mat-card-content>
        </mat-card>

        <mat-card appearance="outlined" data-testid="list-academic-title">
          <mat-card-header>
            <mat-card-title>{{ t('selectionLists.titles') }}</mat-card-title>
          </mat-card-header>
          <mat-card-content>
            <ng-container
              *ngTemplateOutlet="entries; context: { $implicit: 'ACADEMIC_TITLE' }"
            ></ng-container>
            @if (canEdit()) {
              <div class="add">
                <mat-form-field>
                  <mat-label>{{ t('selectionLists.newTitle') }}</mat-label>
                  <input
                    matInput
                    maxlength="50"
                    [(ngModel)]="newTitle"
                    (keydown.enter)="addTitle()"
                    data-testid="title-new"
                  />
                  @if (titleError(); as key) {
                    <mat-hint class="error" data-testid="title-error">{{ t(key) }}</mat-hint>
                  }
                </mat-form-field>
                <button matButton type="button" data-testid="title-add" (click)="addTitle()">
                  <mat-icon>add</mat-icon>
                  {{ t('selectionLists.add') }}
                </button>
              </div>
            }
          </mat-card-content>
        </mat-card>

        <mat-card appearance="outlined" data-testid="list-trade">
          <mat-card-header>
            <mat-card-title>{{ t('selectionLists.trades') }}</mat-card-title>
          </mat-card-header>
          <mat-card-content>
            <ng-container
              *ngTemplateOutlet="entries; context: { $implicit: 'TRADE' }"
            ></ng-container>
            @if (canEdit()) {
              <div class="add">
                <mat-form-field>
                  <mat-label>{{ t('selectionLists.newTrade') }}</mat-label>
                  <input
                    matInput
                    maxlength="50"
                    [(ngModel)]="newTrade"
                    (keydown.enter)="addTrade()"
                    data-testid="trade-new"
                  />
                  @if (tradeError(); as key) {
                    <mat-hint class="error" data-testid="trade-error">{{ t(key) }}</mat-hint>
                  }
                </mat-form-field>
                <button matButton type="button" data-testid="trade-add" (click)="addTrade()">
                  <mat-icon>add</mat-icon>
                  {{ t('selectionLists.add') }}
                </button>
              </div>
            }
          </mat-card-content>
        </mat-card>

        <mat-card appearance="outlined" data-testid="list-picture-type">
          <mat-card-header>
            <mat-card-title>{{ t('selectionLists.pictureTypes') }}</mat-card-title>
            <mat-card-subtitle>{{ t('selectionLists.pictureTypesHint') }}</mat-card-subtitle>
          </mat-card-header>
          <mat-card-content>
            <ng-container
              *ngTemplateOutlet="entries; context: { $implicit: 'PICTURE_TYPE' }"
            ></ng-container>
            @if (canEdit()) {
              <div class="add">
                <mat-form-field>
                  <mat-label>{{ t('selectionLists.newPictureType') }}</mat-label>
                  <input
                    matInput
                    maxlength="50"
                    [(ngModel)]="newPictureType"
                    (keydown.enter)="addPictureType()"
                    data-testid="picture-type-new"
                  />
                  @if (pictureTypeError(); as key) {
                    <mat-hint class="error" data-testid="picture-type-error">{{ t(key) }}</mat-hint>
                  }
                </mat-form-field>
                <button
                  matButton
                  type="button"
                  data-testid="picture-type-add"
                  (click)="addPictureType()"
                >
                  <mat-icon>add</mat-icon>
                  {{ t('selectionLists.add') }}
                </button>
              </div>
            }
          </mat-card-content>
        </mat-card>

        <mat-card appearance="outlined" data-testid="list-dispatch-tag">
          <mat-card-header>
            <mat-card-title>{{ t('selectionLists.dispatchTags') }}</mat-card-title>
            <mat-card-subtitle>{{ t('selectionLists.dispatchTagsHint') }}</mat-card-subtitle>
          </mat-card-header>
          <mat-card-content>
            <ng-container
              *ngTemplateOutlet="entries; context: { $implicit: 'DISPATCH_TAG' }"
            ></ng-container>
            @if (canEdit()) {
              <div class="add">
                <mat-form-field>
                  <mat-label>{{ t('selectionLists.newDispatchTag') }}</mat-label>
                  <input
                    matInput
                    maxlength="50"
                    [(ngModel)]="newDispatchTag"
                    (keydown.enter)="addDispatchTag()"
                    data-testid="dispatch-tag-new"
                  />
                  @if (dispatchTagError(); as key) {
                    <mat-hint class="error" data-testid="dispatch-tag-error">{{ t(key) }}</mat-hint>
                  }
                </mat-form-field>
                <button
                  matButton
                  type="button"
                  data-testid="dispatch-tag-add"
                  (click)="addDispatchTag()"
                >
                  <mat-icon>add</mat-icon>
                  {{ t('selectionLists.add') }}
                </button>
              </div>
            }
          </mat-card-content>
        </mat-card>

        <mat-card appearance="outlined" data-testid="list-country">
          <mat-card-header>
            <mat-card-title>{{ t('selectionLists.countries') }}</mat-card-title>
            <mat-card-subtitle>{{ t('selectionLists.countriesHint') }}</mat-card-subtitle>
          </mat-card-header>
          <mat-card-content>
            <ng-container
              *ngTemplateOutlet="entries; context: { $implicit: 'COUNTRY' }"
            ></ng-container>
            @if (canEdit()) {
              <div class="add">
                <mat-form-field>
                  <mat-label>{{ t('selectionLists.addCountry') }}</mat-label>
                  <mat-select
                    [value]="null"
                    (selectionChange)="addCountry($event.value); $event.source.value = null"
                    data-testid="country-add"
                  >
                    @for (c of otherCountries(); track c.code) {
                      <mat-option [value]="c.code"
                        ><ot-flag [country]="c.code" /><span class="ot-flag-name" otTruncated>{{
                          c.name
                        }}</span></mat-option
                      >
                    }
                  </mat-select>
                </mat-form-field>
              </div>
            }
          </mat-card-content>
        </mat-card>
      </div>

      <ng-template #entries let-list>
        <mat-list [attr.data-testid]="'entries-' + list">
          @for (entry of entriesOf(list); track entry; let i = $index, last = $last) {
            <mat-list-item>
              <span matListItemTitle>{{ label(list, entry) }}</span>
              @if (canEdit()) {
                <div matListItemMeta class="moves">
                  <button
                    matIconButton
                    type="button"
                    [disabled]="saving() || i === 0"
                    [attr.aria-label]="t('selectionLists.up')"
                    [matTooltip]="t('selectionLists.up')"
                    (click)="move(list, i, -1)"
                  >
                    <mat-icon>arrow_upward</mat-icon>
                  </button>
                  <button
                    matIconButton
                    type="button"
                    [disabled]="saving() || last"
                    [attr.aria-label]="t('selectionLists.down')"
                    [matTooltip]="t('selectionLists.down')"
                    (click)="move(list, i, 1)"
                  >
                    <mat-icon>arrow_downward</mat-icon>
                  </button>
                  <button
                    matIconButton
                    type="button"
                    [disabled]="saving() || entriesOf(list).length === 1"
                    disabledInteractive
                    [attr.aria-label]="t('selectionLists.remove')"
                    [matTooltip]="
                      entriesOf(list).length === 1
                        ? t('selectionLists.oneEntryNeeded')
                        : t('selectionLists.remove')
                    "
                    [attr.data-testid]="'remove-' + list + '-' + i"
                    (click)="remove(list, i)"
                  >
                    <mat-icon>delete</mat-icon>
                  </button>
                </div>
              }
            </mat-list-item>
          }
        </mat-list>
      </ng-template>
    </ng-container>
  `,
  styles: `
    .cards {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(min(100%, 22rem), 1fr));
      gap: var(--ot-space-4);
      align-items: start;
    }
    mat-checkbox {
      display: block;
    }
    .add {
      display: flex;
      gap: var(--ot-space-2);
      align-items: baseline;
      flex-wrap: wrap;
    }
    .moves {
      display: flex;
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
    .error {
      color: var(--mat-sys-error);
    }
  `,
})
export class SelectionListsPage {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly lists = inject(SelectionLists);
  private readonly transloco = inject(TranslocoService);
  protected readonly currentUser = inject(CurrentUserService);

  protected readonly salutationCodes = SALUTATIONS;
  protected readonly canEdit = this.currentUser.canEditSelectionLists;
  protected readonly saving = signal(false);
  protected readonly titleError = signal<string | null>(null);
  protected newTitle = '';
  protected readonly tradeError = signal<string | null>(null);
  protected newTrade = '';
  protected readonly pictureTypeError = signal<string | null>(null);
  protected newPictureType = '';
  protected readonly dispatchTagError = signal<string | null>(null);
  protected newDispatchTag = '';

  /** Edited copies of the lists, reset whenever the lists are (re)loaded. */
  protected readonly drafts = signal<Record<SelectionListName, readonly string[]>>({
    SALUTATION: [],
    ACADEMIC_TITLE: [],
    COUNTRY: [],
    TRADE: [],
    PICTURE_TYPE: [],
    DISPATCH_TAG: [],
  });

  /** Countries that can be added: all known ones not yet in the list, by name. */
  protected readonly otherCountries = computed(() => {
    const chosen = this.drafts().COUNTRY;
    const collator = new Intl.Collator(this.transloco.getActiveLang());
    return this.lists
      .countryCodes()
      .filter((code) => !chosen.includes(code))
      .map((code) => ({ code, name: this.lists.countryName(code) }))
      .sort((a, b) => collator.compare(a.name, b.name));
  });

  constructor() {
    effect(() => {
      this.drafts.set({
        SALUTATION: this.lists.entries('SALUTATION'),
        ACADEMIC_TITLE: this.lists.entries('ACADEMIC_TITLE'),
        COUNTRY: this.lists.entries('COUNTRY'),
        TRADE: this.lists.entries('TRADE'),
        PICTURE_TYPE: this.lists.entries('PICTURE_TYPE'),
        DISPATCH_TAG: this.lists.entries('DISPATCH_TAG'),
      });
    });
  }

  protected entriesOf(list: SelectionListName): readonly string[] {
    return this.drafts()[list];
  }

  protected label(list: SelectionListName, entry: string): string {
    if (list === 'PICTURE_TYPE') {
      return pictureTypeLabel(entry, (key) => this.transloco.translate(key));
    }
    return list === 'COUNTRY' ? `${this.lists.countryName(entry)} (${entry})` : entry;
  }

  protected toggleSalutation(code: string, checked: boolean): void {
    const chosen = new Set(this.drafts().SALUTATION);
    if (checked) {
      chosen.add(code);
    } else {
      chosen.delete(code);
    }
    this.update(
      'SALUTATION',
      SALUTATIONS.filter((s) => chosen.has(s)),
    );
  }

  protected addTitle(): void {
    const title = this.newTitle.trim();
    if (!TITLE_PATTERN.test(title)) {
      this.titleError.set('selectionLists.invalidTitle');
      return;
    }
    if (this.drafts().ACADEMIC_TITLE.includes(title)) {
      this.titleError.set('selectionLists.duplicate');
      return;
    }
    this.titleError.set(null);
    this.newTitle = '';
    this.update('ACADEMIC_TITLE', [...this.drafts().ACADEMIC_TITLE, title]);
  }

  /** Trades of service providers (requirement 045): free text like the titles, also "/" and "&". */
  protected addTrade(): void {
    const trade = this.newTrade.trim();
    if (!TRADE_PATTERN.test(trade)) {
      this.tradeError.set('selectionLists.invalidTrade');
      return;
    }
    if (this.drafts().TRADE.includes(trade)) {
      this.tradeError.set('selectionLists.duplicate');
      return;
    }
    this.tradeError.set(null);
    this.newTrade = '';
    this.update('TRADE', [...this.drafts().TRADE, trade]);
  }

  /** Own picture types (requirement 049): free text like the trades. */
  protected addPictureType(): void {
    const type = this.newPictureType.trim();
    if (!TRADE_PATTERN.test(type)) {
      this.pictureTypeError.set('selectionLists.invalidTrade');
      return;
    }
    if (this.drafts().PICTURE_TYPE.includes(type)) {
      this.pictureTypeError.set('selectionLists.duplicate');
      return;
    }
    this.pictureTypeError.set(null);
    this.newPictureType = '';
    this.update('PICTURE_TYPE', [...this.drafts().PICTURE_TYPE, type]);
  }

  /** Tags of dispatches to the portals (requirement 092): free text like the trades. */
  protected addDispatchTag(): void {
    const tag = this.newDispatchTag.trim();
    if (!TRADE_PATTERN.test(tag)) {
      this.dispatchTagError.set('selectionLists.invalidTrade');
      return;
    }
    if (this.drafts().DISPATCH_TAG.includes(tag)) {
      this.dispatchTagError.set('selectionLists.duplicate');
      return;
    }
    this.dispatchTagError.set(null);
    this.newDispatchTag = '';
    this.update('DISPATCH_TAG', [...this.drafts().DISPATCH_TAG, tag]);
  }

  protected addCountry(code: string | null): void {
    if (code && !this.drafts().COUNTRY.includes(code)) {
      this.update('COUNTRY', [...this.drafts().COUNTRY, code]);
    }
  }

  protected move(list: SelectionListName, index: number, by: -1 | 1): void {
    const entries = [...this.drafts()[list]];
    [entries[index], entries[index + by]] = [entries[index + by], entries[index]];
    this.update(list, entries);
  }

  protected remove(list: SelectionListName, index: number): void {
    this.update(
      list,
      this.drafts()[list].filter((_, i) => i !== index),
    );
  }

  /**
   * Saves a list right after each change (requirement 131: a new entry used to be lost without a separate "Save").
   * Saves run one after another, each with the version the previous one returned.
   */
  private save(list: SelectionListName): Promise<void> {
    this.queue = this.queue.then(() => this.store(list));
    return this.queue;
  }

  private queue: Promise<void> = Promise.resolve();

  private async store(list: SelectionListName): Promise<void> {
    this.saving.set(true);
    try {
      const version = this.lists.lists().find((l) => l.list === list)?.version;
      const saved = await this.api.invoke(updateSelectionList, {
        list,
        body: { entries: [...this.drafts()[list]], ...(version == null ? {} : { version }) },
      });
      this.lists.applied(saved);
      this.feedback.saved();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.lists.reload());
    } finally {
      this.saving.set(false);
    }
  }

  private update(list: SelectionListName, entries: readonly string[]): void {
    if (entries.length === 0) {
      return;
    }
    this.drafts.update((drafts) => ({ ...drafts, [list]: entries }));
    void this.save(list);
  }
}
