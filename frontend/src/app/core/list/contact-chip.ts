import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  resource,
  signal,
} from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { MatMenuModule } from '@angular/material/menu';
import { TranslocoDirective } from '@jsverse/transloco';

import { Api } from '../../api/api';
import { getContact } from '../../api/fn/contacts/get-contact';
import { ContactOption, contactSuggestions } from '../contacts/contact-search';
import { CHIP_STYLES, FilterSource } from './list-toolbar';

/**
 * A filter chip for one contact (requirement 218): its menu holds a search field with the contact suggestions. It stores
 * the contact's ID as filter (default `contactId`) and shows the chosen name; restored from the URL, the name is loaded.
 */
@Component({
  selector: 'ot-contact-chip',
  imports: [MatIconModule, MatMenuModule, TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <span class="chip" [class.active]="!!selected()" *transloco="let t">
      <button
        type="button"
        class="open"
        [matMenuTriggerFor]="menu"
        [attr.data-testid]="testId()"
        [attr.aria-label]="label() + (summary() ? ': ' + summary() : '')"
        (menuOpened)="opened()"
      >
        <span>{{ label() }}{{ summary() ? ': ' + summary() : '' }}</span>
        <mat-icon aria-hidden="true">arrow_drop_down</mat-icon>
      </button>
      @if (selected()) {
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
        <!-- The field keeps its keys and clicks: the menu would otherwise close or jump to an item. -->
        <label
          class="contact-search"
          tabindex="-1"
          (click)="$event.stopPropagation()"
          (keydown)="$event.stopPropagation()"
        >
          <mat-icon aria-hidden="true">search</mat-icon>
          <input
            #field
            type="search"
            [placeholder]="t('list.contact.search')"
            [attr.aria-label]="t('list.contact.search')"
            [attr.data-testid]="testId() + '-search'"
            [value]="text()"
            (input)="text.set(field.value)"
          />
        </label>
        @for (contact of suggestions(); track contact.id) {
          <button
            mat-menu-item
            type="button"
            role="menuitemradio"
            [attr.aria-checked]="selected() === contact.id"
            [attr.data-testid]="testId() + '-' + contact.id"
            (click)="choose(contact)"
          >
            <mat-icon>{{
              selected() === contact.id ? 'radio_button_checked' : 'radio_button_unchecked'
            }}</mat-icon>
            <span>{{ contact.displayName }}</span>
          </button>
        } @empty {
          @if (text().trim()) {
            <!-- A hint inside the menu, not an empty section: a disabled item, read out like the others. -->
            <button mat-menu-item type="button" disabled [attr.data-testid]="testId() + '-none'">
              {{ t('list.contact.none') }}
            </button>
          }
        }
      </mat-menu>
    </span>
  `,
  styles:
    CHIP_STYLES +
    `
    .contact-search {
      display: flex;
      align-items: center;
      gap: var(--ot-space-2);
      margin: var(--ot-space-1) var(--ot-space-2) var(--ot-space-2);
      padding: 0 var(--ot-space-3);
      height: 2.5rem;
      border-radius: 1.25rem;
      background: var(--mat-sys-surface-container-high);
      color: var(--mat-sys-on-surface-variant);
    }
    .contact-search:focus-within {
      outline: 2px solid var(--mat-sys-primary);
    }
    .contact-search input {
      flex: 1;
      min-width: 12rem;
      border: none;
      outline: none;
      background: transparent;
      color: var(--mat-sys-on-surface);
      font: var(--mat-sys-body-large);
    }
  `,
})
export class ContactChip {
  private readonly api = inject(Api);

  readonly list = input.required<FilterSource>();
  /** Name of the filter in the list (and in the URL). */
  readonly name = input('contactId');
  readonly label = input.required<string>();
  readonly testId = input<string>();

  protected readonly text = signal('');
  protected readonly suggestions = contactSuggestions(this.text);
  /** Names of contacts chosen in this chip, so that choosing needs no request. */
  private readonly chosen = signal<Readonly<Record<number, string>>>({});

  protected readonly selected = computed(() => {
    const id = Number(this.list().filter(this.name())[0]);
    return Number.isInteger(id) && id > 0 ? id : null;
  });
  /** The name of a contact restored from the URL. */
  private readonly restored = resource({
    params: () => {
      const id = this.selected();
      return id !== null && !(id in this.chosen()) ? { id } : undefined;
    },
    loader: async ({ params }) => (await this.api.invoke(getContact, params)).displayName,
  });
  protected readonly summary = computed(() => {
    const id = this.selected();
    if (id === null) {
      return '';
    }
    return this.chosen()[id] ?? (this.restored.hasValue() ? (this.restored.value() ?? '') : '…');
  });

  protected opened(): void {
    this.text.set('');
  }

  protected choose(contact: ContactOption): void {
    this.chosen.update((names) => ({ ...names, [contact.id]: contact.displayName }));
    this.list().setFilter(this.name(), [String(contact.id)]);
  }

  protected clear(): void {
    this.list().setFilter(this.name(), []);
  }
}
