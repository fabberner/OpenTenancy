import { Injectable, Injector, inject, signal } from '@angular/core';

import { CurrentUserService } from '../auth/current-user.service';
import { SearchKind, recordOfUrl, searchLink } from './search-links';

/** A record the user opened lately; shown in the empty search panel. */
export interface RecentRecord {
  readonly kind: SearchKind;
  readonly id: number;
  readonly label: string;
  readonly link: string;
}

const MAX = 8;
const PREFIX = 'ot.search.recent.';

/**
 * The last eight records the user opened (requirement 141, decision 378): kept only in this browser, per user, never
 * on the server. Detail pages report themselves through the page header.
 */
@Injectable({ providedIn: 'root' })
export class RecentRecords {
  private readonly injector = inject(Injector);
  /** The records of one user (storage key); another key means they were not loaded yet. */
  private readonly state = signal<{ key: string | null; records: readonly RecentRecord[] }>({
    key: null,
    records: [],
  });

  /** The records, newest first. Only reads, so it can be used in a `computed` (the search panel). */
  list(): readonly RecentRecord[] {
    const key = this.key();
    const state = this.state();
    return state.key === key ? state.records : readStored(key);
  }

  /** Remembers the record of a detail page by its URL and title; other pages are ignored. */
  visitedPage(url: string, title: string): void {
    const record = recordOfUrl(url);
    const label = title.trim();
    if (record && label) {
      this.visited({ ...record, label, link: searchLink(record) });
    }
  }

  visited(record: RecentRecord): void {
    const current = this.list();
    if (
      current[0]?.kind === record.kind &&
      current[0].id === record.id &&
      current[0].label === record.label
    ) {
      return;
    }
    const next = [
      record,
      ...current.filter((r) => r.kind !== record.kind || r.id !== record.id),
    ].slice(0, MAX);
    this.state.set({ key: this.key(), records: next });
    this.store(next);
  }

  clear(): void {
    this.state.set({ key: this.key(), records: [] });
    this.store([]);
  }

  private key(): string | null {
    // Looked up late: the page header reports visits on every page, also where no user is known (tests, portal).
    let userId: number | null;
    try {
      userId = this.injector.get(CurrentUserService).userId();
    } catch {
      return null;
    }
    return userId === null ? null : PREFIX + userId;
  }

  private store(records: readonly RecentRecord[]): void {
    const key = this.key();
    if (!key) {
      return;
    }
    try {
      localStorage.setItem(key, JSON.stringify(records));
    } catch {
      // Storage full or blocked: the list stays for this visit only.
    }
  }
}

function readStored(key: string | null): readonly RecentRecord[] {
  try {
    const raw = key ? localStorage.getItem(key) : null;
    const parsed: unknown = raw ? JSON.parse(raw) : [];
    return Array.isArray(parsed) ? (parsed as RecentRecord[]).slice(0, MAX) : [];
  } catch {
    return [];
  }
}
