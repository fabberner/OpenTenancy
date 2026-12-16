import { ChangeDetectionStrategy, Component, computed, inject, input, Signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import {
  MAT_DIALOG_DATA,
  MatDialog,
  MatDialogModule,
  MatDialogRef,
} from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatMenuModule } from '@angular/material/menu';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';

import { formatDate } from '../format';
import { DATE_PICKER } from '../forms/datepicker-intl';
import { Truncated } from '../layout/truncated';
import { PagedList } from './paged-list';

/**
 * What the toolbar needs of a list: {@link PagedList} has it; a page that loads its list itself (e.g. the Paperless
 * inbox, requirement 166) passes a small adapter.
 */
export interface SearchableList {
  readonly searchValue: Signal<string>;
  readonly hasActiveFilters: Signal<boolean>;
  search(text: string): void;
  clearFilters(): void;
}

/** An option of a filter chip: the value sent to the API and its label in the UI language. */
export interface FilterOption {
  readonly value: string;
  readonly label: string;
}

/**
 * The bar above a list (requirement 043, ADR-025): a compact search field, the filter chips of the list (content)
 * and "Reset filters" while a search or filter is active.
 */
@Component({
  selector: 'ot-list-toolbar',
  imports: [MatButtonModule, MatIconModule, TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="toolbar" *transloco="let t">
      @if (searchLabel(); as label) {
        <label class="search">
          <mat-icon aria-hidden="true">search</mat-icon>
          <input
            type="search"
            [placeholder]="label"
            [attr.aria-label]="label"
            [attr.data-testid]="searchTestId()"
            [value]="list().searchValue()"
            (input)="list().search($any($event.target).value)"
          />
          @if (list().searchValue()) {
            <button
              type="button"
              class="clear"
              [attr.aria-label]="t('list.clearSearch')"
              (click)="list().search('')"
            >
              <mat-icon>close</mat-icon>
            </button>
          }
        </label>
      }
      <div class="chips"><ng-content /></div>
      @if (list().hasActiveFilters()) {
        <button
          matButton
          type="button"
          data-testid="list-reset-filters"
          (click)="list().clearFilters()"
        >
          {{ t('list.resetFilters') }}
        </button>
      }
    </div>
  `,
  styles: `
    @use 'breakpoints' as bp;
    .toolbar {
      display: flex;
      align-items: center;
      flex-wrap: wrap;
      gap: var(--ot-space-2) var(--ot-space-3);
      margin-bottom: var(--ot-space-4);
    }

    .search {
      display: flex;
      align-items: center;
      gap: var(--ot-space-2);
      flex: 1 1 16rem;
      max-width: 26rem;
      height: 2.5rem;
      padding: 0 var(--ot-space-2) 0 var(--ot-space-3);
      border-radius: 1.25rem;
      background: var(--mat-sys-surface-container-high);
      color: var(--mat-sys-on-surface-variant);
      box-sizing: border-box;
    }

    .search:focus-within {
      outline: 2px solid var(--mat-sys-primary);
    }

    .search input {
      flex: 1;
      min-width: 0;
      border: none;
      outline: none;
      background: transparent;
      color: var(--mat-sys-on-surface);
      font: var(--mat-sys-body-large);
    }

    .search input::-webkit-search-cancel-button {
      display: none;
    }

    .clear {
      display: flex;
      padding: var(--ot-space-1);
      border: none;
      border-radius: 50%;
      background: transparent;
      color: inherit;
      cursor: pointer;
    }

    .clear mat-icon {
      font-size: 1.25rem;
      width: 1.25rem;
      height: 1.25rem;
    }

    .chips {
      display: contents;
    }

    @include bp.phone {
      .search {
        flex-basis: 100%;
        max-width: none;
      }
    }
  `,
})
export class ListToolbar {
  readonly list = input.required<SearchableList>();
  /** Placeholder of the search field, e.g. "Search contacts"; without it the list has no search. */
  readonly searchLabel = input<string>();
  readonly searchTestId = input<string>();
}

export const CHIP_STYLES = `
  .chip {
    display: inline-flex;
    align-items: center;
    border: 1px solid var(--mat-sys-outline);
    border-radius: 0.5rem;
    height: 2rem;
    overflow: hidden;
  }

  .chip.active {
    border-color: transparent;
    background: var(--mat-sys-secondary-container);
    color: var(--mat-sys-on-secondary-container);
  }

  .chip button {
    display: inline-flex;
    align-items: center;
    gap: 0.25rem;
    height: 100%;
    border: none;
    background: transparent;
    color: inherit;
    font: var(--mat-sys-label-large);
    cursor: pointer;
  }

  .open {
    padding: 0 0.25rem 0 0.75rem;
    max-width: 22rem;
  }

  .open span {
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  .remove {
    padding: 0 0.5rem 0 0.25rem;
  }

  .chip mat-icon {
    font-size: 1.125rem;
    width: 1.125rem;
    height: 1.125rem;
  }

  .chip button:focus-visible {
    outline: 2px solid var(--mat-sys-primary);
    outline-offset: -2px;
  }
`;

/**
 * What a filter chip needs of a list (requirement 193): the values of a filter and a way to set them. Lists provide it;
 * pages without a list (dashboard, calendar, deposits) use {@link signalFilter}.
 */
export interface FilterSource {
  filter(name: string): readonly string[];
  setFilter(name: string, values: readonly string[]): void;
}

/** A filter source over plain signals, one per filter name; an empty value is "no filter". */
export function signalFilter(
  filters: Readonly<Record<string, { (): string | null; set(value: string | null): void }>>,
): FilterSource {
  return {
    filter: (name) => {
      const value = filters[name]?.();
      return value === null || value === undefined || value === '' ? [] : [value];
    },
    setFilter: (name, values) => filters[name]?.set(values[0] ?? null),
  };
}

/**
 * A filter chip with a menu of options. Single choice replaces the value; multiple choice keeps the menu open and
 * toggles values. An active chip shows its values and a remove button.
 */
@Component({
  selector: 'ot-filter-chip',
  imports: [MatIconModule, MatMenuModule, TranslocoDirective, Truncated],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <span class="chip" [class.active]="selected().length > 0" *transloco="let t">
      <button
        type="button"
        class="open"
        [matMenuTriggerFor]="menu"
        [attr.data-testid]="testId()"
        [attr.aria-label]="label() + (summary() ? ': ' + summary() : '')"
      >
        <span otTruncated>{{ label() }}{{ summary() ? ': ' + summary() : '' }}</span>
        <mat-icon aria-hidden="true">arrow_drop_down</mat-icon>
      </button>
      @if (selected().length > 0) {
        <button
          type="button"
          class="remove"
          [attr.data-testid]="testId() + '-remove'"
          [attr.aria-label]="t('list.removeFilter', { filter: label() })"
          (click)="clear()"
        >
          <mat-icon>close</mat-icon>
        </button>
      }
      <mat-menu #menu="matMenu">
        @for (option of options(); track option.value) {
          <button
            mat-menu-item
            type="button"
            [role]="multiple() ? 'menuitemcheckbox' : 'menuitemradio'"
            [attr.aria-checked]="isSelected(option.value)"
            [attr.data-testid]="testId() + '-' + option.value"
            (click)="choose(option.value, $event)"
          >
            <mat-icon>{{
              isSelected(option.value)
                ? multiple()
                  ? 'check_box'
                  : 'radio_button_checked'
                : multiple()
                  ? 'check_box_outline_blank'
                  : 'radio_button_unchecked'
            }}</mat-icon>
            <span>{{ option.label }}</span>
          </button>
        }
      </mat-menu>
    </span>
  `,
  styles: CHIP_STYLES,
})
export class FilterChip {
  readonly list = input.required<FilterSource>();
  /** Name of the filter in the list (and in the URL). */
  readonly name = input.required<string>();
  readonly label = input.required<string>();
  readonly options = input.required<readonly FilterOption[]>();
  readonly multiple = input(false);
  readonly testId = input<string>();

  protected readonly selected = computed(() => this.list().filter(this.name()));
  protected readonly summary = computed(() =>
    this.options()
      .filter((option) => this.selected().includes(option.value))
      .map((option) => option.label)
      .join(', '),
  );

  protected isSelected(value: string): boolean {
    return this.selected().includes(value);
  }

  protected choose(value: string, event: MouseEvent): void {
    if (!this.multiple()) {
      this.list().setFilter(this.name(), this.isSelected(value) ? [] : [value]);
      return;
    }
    // Keep the menu open for further choices.
    event.stopPropagation();
    const values = this.isSelected(value)
      ? this.selected().filter((v) => v !== value)
      : [...this.selected(), value];
    this.list().setFilter(this.name(), values);
  }

  protected clear(): void {
    this.list().setFilter(this.name(), []);
  }
}

/** A filter chip that is on or off (filter value "true"), e.g. "Only mine" or "Show archived". */
@Component({
  selector: 'ot-toggle-chip',
  imports: [MatIconModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <span class="chip" [class.active]="on()">
      <button
        type="button"
        class="open toggle"
        role="switch"
        [attr.aria-checked]="on()"
        [attr.data-testid]="testId()"
        (click)="toggle()"
      >
        @if (on()) {
          <mat-icon aria-hidden="true">check</mat-icon>
        }
        <span>{{ label() }}</span>
      </button>
    </span>
  `,
  styles:
    CHIP_STYLES +
    `
    .toggle {
      padding: 0 0.75rem;
    }
  `,
})
export class ToggleChip {
  readonly list = input.required<FilterSource>();
  readonly name = input.required<string>();
  readonly label = input.required<string>();
  readonly testId = input<string>();

  protected readonly on = computed(() => this.list().filter(this.name())[0] === 'true');

  protected toggle(): void {
    this.list().setFilter(this.name(), this.on() ? [] : ['true']);
  }
}

/** A period as ISO dates; either end may be open. */
export interface Period {
  readonly from: string;
  readonly to: string;
}

function iso(date: Date): string {
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`;
}

/** The quick choices of a period chip relative to a day. */
export function quickPeriods(
  today: Date,
): Record<'thisMonth' | 'lastMonth' | 'thisYear' | 'lastYear', Period> {
  const y = today.getFullYear();
  const m = today.getMonth();
  return {
    thisMonth: { from: iso(new Date(y, m, 1)), to: iso(new Date(y, m + 1, 0)) },
    lastMonth: { from: iso(new Date(y, m - 1, 1)), to: iso(new Date(y, m, 0)) },
    thisYear: { from: `${y}-01-01`, to: `${y}-12-31` },
    lastYear: { from: `${y - 1}-01-01`, to: `${y - 1}-12-31` },
  };
}

/** Chooses a custom period with two date pickers. */
@Component({
  selector: 'ot-period-dialog',
  imports: [
    DATE_PICKER,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    ReactiveFormsModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ data.label }}</h2>
      <mat-dialog-content>
        <form
          data-unsaved-ignore
          [formGroup]="form"
          class="period"
          id="period-form"
          (ngSubmit)="apply()"
        >
          <mat-form-field>
            <mat-label>{{ t('list.period.from') }}</mat-label>
            <input
              matInput
              [matDatepicker]="fromPicker"
              formControlName="from"
              data-testid="period-from"
            />
            <mat-datepicker-toggle matIconSuffix [for]="fromPicker" />
            <mat-datepicker #fromPicker />
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('list.period.to') }}</mat-label>
            <input
              matInput
              [matDatepicker]="toPicker"
              formControlName="to"
              data-testid="period-to"
            />
            <mat-datepicker-toggle matIconSuffix [for]="toPicker" />
            <mat-datepicker #toPicker />
          </mat-form-field>
        </form>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
        <button matButton="filled" type="submit" form="period-form" data-testid="period-apply">
          {{ t('list.period.apply') }}
        </button>
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .period {
      display: flex;
      flex-wrap: wrap;
      gap: 0 var(--ot-space-4);
      padding-top: var(--ot-space-2);
    }
  `,
})
export class PeriodDialog {
  protected readonly data = inject<{ label: string; period: Period }>(MAT_DIALOG_DATA);
  private readonly ref = inject<MatDialogRef<PeriodDialog, Period>>(MatDialogRef);
  protected readonly form = new FormGroup({
    from: new FormControl(this.data.period.from, { nonNullable: true }),
    to: new FormControl(this.data.period.to, { nonNullable: true }),
  });

  protected apply(): void {
    const { from, to } = this.form.getRawValue();
    // A reversed period is swapped rather than rejected.
    this.ref.close(from && to && from > to ? { from: to, to: from } : { from, to });
  }
}

/**
 * A filter chip for a period, stored as two filters (default `from` and `to`, ISO dates): quick choices (this or
 * last month or year) and a custom period with date pickers.
 */
@Component({
  selector: 'ot-period-chip',
  imports: [MatIconModule, MatMenuModule, TranslocoDirective, Truncated],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <span class="chip" [class.active]="active()" *transloco="let t">
      <button
        type="button"
        class="open"
        [matMenuTriggerFor]="menu"
        [attr.data-testid]="testId()"
        [attr.aria-label]="label() + (summary() ? ': ' + summary() : '')"
      >
        <span otTruncated>{{ label() }}{{ summary() ? ': ' + summary() : '' }}</span>
        <mat-icon aria-hidden="true">arrow_drop_down</mat-icon>
      </button>
      @if (active()) {
        <button
          type="button"
          class="remove"
          [attr.data-testid]="testId() + '-remove'"
          [attr.aria-label]="t('list.removeFilter', { filter: label() })"
          (click)="set({ from: '', to: '' })"
        >
          <mat-icon>close</mat-icon>
        </button>
      }
      <mat-menu #menu="matMenu">
        @for (choice of choices; track choice) {
          <button
            mat-menu-item
            type="button"
            [attr.data-testid]="testId() + '-' + choice"
            (click)="quick(choice)"
          >
            {{ t('list.period.' + choice) }}
          </button>
        }
        <button
          mat-menu-item
          type="button"
          [attr.data-testid]="testId() + '-custom'"
          (click)="custom()"
        >
          {{ t('list.period.custom') }}
        </button>
      </mat-menu>
    </span>
  `,
  styles: CHIP_STYLES,
})
export class PeriodChip {
  private readonly dialog = inject(MatDialog);
  private readonly transloco = inject(TranslocoService);

  readonly list = input.required<PagedList<unknown, object>>();
  readonly label = input.required<string>();
  readonly fromName = input('from');
  readonly toName = input('to');
  readonly testId = input<string>();

  protected readonly choices = ['thisMonth', 'lastMonth', 'thisYear', 'lastYear'] as const;
  protected readonly from = computed(() => this.list().filter(this.fromName())[0] ?? '');
  protected readonly to = computed(() => this.list().filter(this.toName())[0] ?? '');
  protected readonly active = computed(() => !!(this.from() || this.to()));
  protected readonly summary = computed(() => {
    const language = this.transloco.getActiveLang();
    const from = this.from() ? formatDate(this.from(), language) : '';
    const to = this.to() ? formatDate(this.to(), language) : '';
    if (!from && !to) {
      return '';
    }
    return `${from || '…'} – ${to || '…'}`;
  });

  protected quick(choice: (typeof this.choices)[number]): void {
    this.set(quickPeriods(new Date())[choice]);
  }

  protected async custom(): Promise<void> {
    const period = await firstValueFrom(
      this.dialog
        .open<PeriodDialog, { label: string; period: Period }, Period>(PeriodDialog, {
          data: { label: this.label(), period: { from: this.from(), to: this.to() } },
        })
        .afterClosed(),
    );
    if (period) {
      this.set(period);
    }
  }

  protected set(period: Period): void {
    this.list().setFilter(this.fromName(), period.from ? [period.from] : []);
    this.list().setFilter(this.toName(), period.to ? [period.to] : []);
  }
}

/** The toolbar and chips, for the imports of list pages. */
export const LIST_TOOLBAR = [ListToolbar, FilterChip, PeriodChip, ToggleChip] as const;
