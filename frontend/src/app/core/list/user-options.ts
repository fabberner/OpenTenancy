import { Injectable, Signal, computed, inject, resource } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { TranslocoService } from '@jsverse/transloco';
import { filter } from 'rxjs';

import { Api } from '../../api/api';
import { listUsers } from '../../api/fn/users/list-users';
import { FilterOption } from './list-toolbar';
import { optionalId } from './filter-options';

/** The value of an assignee chip for the signed-in user; the page sends their user ID. */
export const ME = 'me';
/** The value of an assignee chip for "nobody". */
export const UNASSIGNED = 'none';

/**
 * The staff users of the organization as options of a filter chip (requirement 221), sorted by name. Deactivated
 * users come last with "(deactivated)", because old records can still name them. The URL keeps the user ID, `me` or
 * `none`.
 */
@Injectable({ providedIn: 'root' })
export class UserOptions {
  private readonly api = inject(Api);
  private readonly transloco = inject(TranslocoService);
  private readonly source = resource({ loader: () => this.api.invoke(listUsers) });
  private readonly language = toSignal(this.transloco.langChanges$, {
    initialValue: this.transloco.getActiveLang(),
  });
  private readonly loaded = toSignal(
    this.transloco.events$.pipe(filter((event) => event.type === 'translationLoadSuccess')),
    { initialValue: null },
  );

  /** The users only, e.g. for "User" in the audit log. */
  readonly options = computed<readonly FilterOption[]>(() => {
    this.language();
    this.loaded();
    const value = this.source.hasValue() ? this.source.value() : [];
    const users = Array.isArray(value) ? value : [];
    const t = (key: string, params?: Record<string, unknown>) =>
      this.transloco.translate(key, params);
    const named = users.map((u) => ({
      active: u.active,
      value: String(u.id),
      name: u.displayName || t('tasks.userWithoutName', { id: u.id }),
    }));
    const byName = (a: { name: string }, b: { name: string }) => a.name.localeCompare(b.name);
    return [
      ...named.filter((u) => u.active).sort(byName),
      ...named.filter((u) => !u.active).sort(byName),
    ].map((u) => ({
      value: u.value,
      label: u.active ? u.name : `${u.name} ${t('list.deactivatedUser')}`,
    }));
  });

  private readonly withMe = computed<readonly FilterOption[]>(() => [
    { value: ME, label: this.transloco.translate('list.me') },
    ...this.options(),
  ]);
  private readonly withMeAndNobody = computed<readonly FilterOption[]>(() => [
    ...this.withMe().slice(0, 1),
    { value: UNASSIGNED, label: this.transloco.translate('tasks.unassigned') },
    ...this.withMe().slice(1),
  ]);

  /** "Me" first, then (if asked) "Unassigned", then the users. */
  assigneeOptions(withUnassigned: boolean): Signal<readonly FilterOption[]> {
    return withUnassigned ? this.withMeAndNobody : this.withMe;
  }
}

/**
 * The API parameters of an assignee chip value: `me` becomes the signed-in user (asked only then), `none` "without
 * assignee".
 */
export function assigneeFilter(
  value: string | undefined,
  me: () => number | null,
): { assigneeId?: number; unassigned?: boolean } {
  if (value === UNASSIGNED) {
    return { unassigned: true };
  }
  const assigneeId = value === ME ? (me() ?? undefined) : optionalId(value);
  return assigneeId === undefined ? {} : { assigneeId };
}
