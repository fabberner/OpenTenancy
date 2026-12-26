import { Injectable, computed, inject, resource } from '@angular/core';

import { Api } from '../../api/api';
import { listProperties } from '../../api/fn/properties/list-properties';
import { FilterOption } from './list-toolbar';

/** The properties of the organization as options of a "Property" filter chip, sorted by name. */
@Injectable({ providedIn: 'root' })
export class PropertyOptions {
  private readonly api = inject(Api);
  private readonly source = resource({
    loader: () =>
      this.api.invoke(listProperties, { size: 100, sort: 'name', includeArchived: true }),
  });

  /** For dialogs that get the properties when they open. */
  readonly hasValue = computed(() => this.source.hasValue());

  readonly options = computed<readonly FilterOption[]>(() =>
    this.source.hasValue()
      ? (this.source.value()?.items ?? []).map((p) => ({ value: String(p.id), label: p.name }))
      : [],
  );
}
