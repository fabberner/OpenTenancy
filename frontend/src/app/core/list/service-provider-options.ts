import { Injectable, computed, inject, resource } from '@angular/core';

import { Api } from '../../api/api';
import { listContacts } from '../../api/fn/contacts/list-contacts';
import { FilterOption } from './list-toolbar';

/**
 * The service providers of the organization as options of a "Service provider" filter chip (requirement 221), sorted
 * by name; the first 100, as {@link PropertyOptions}.
 */
@Injectable({ providedIn: 'root' })
export class ServiceProviderOptions {
  private readonly api = inject(Api);
  private readonly source = resource({
    loader: () =>
      this.api.invoke(listContacts, { types: ['SERVICE_PROVIDER'], size: 100, sort: 'name' }),
  });

  readonly options = computed<readonly FilterOption[]>(() =>
    this.source.hasValue()
      ? (this.source.value()?.items ?? []).map((c) => ({
          value: String(c.id),
          label: c.displayName,
        }))
      : [],
  );
}
