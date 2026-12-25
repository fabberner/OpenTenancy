import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  OnInit,
  computed,
  inject,
  input,
  numberAttribute,
  signal,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatMenuModule } from '@angular/material/menu';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { MatTooltipModule } from '@angular/material/tooltip';
import { Router, RouterLink } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';

import {
  Api,
  SiteInspectionResponse,
  cancelSiteInspection,
  completeSiteInspection,
  getSiteInspection,
  takeOverSiteInspection,
} from '../../api';
import { confirm } from '../../core/dialog/confirm-dialog';
import { saveFile } from '../../core/files/save-file';
import { formatDateTime } from '../../core/format';
import { HelpLink } from '../../help/help-link';
import { deviceId, deviceName, resizePhoto } from './device';
import { LocalInspection, LocalItem, OfflineStore, hasUnsent } from './offline-store';
import {
  SiteInspectionCompleteData,
  SiteInspectionCompleteDialog,
  SiteInspectionCompletion,
} from './site-inspection-complete-dialog';
import { SyncApi, SyncOutcome, isOffline, synchronise } from './site-inspection-sync';
import { EXTRA_SECTION, SITE_INSPECTION_STORE, loadOntoDevice, syncApi } from './site-inspections';
import { Notify } from '../../core/notify';
import { dialogSize } from '../../core/dialog/dialog-size';
import { EmptyState } from '../../core/layout/empty-state';

type Mode = 'loading' | 'walk' | 'otherDevice' | 'closed' | 'missing';
type SyncState = SyncOutcome | 'pending' | 'syncing';

interface Section {
  readonly title: string;
  readonly items: LocalItem[];
  readonly answered: number;
}

const RESULTS = ['OK', 'DEFECT', 'NOT_CHECKED'] as const;
const PRIORITIES = ['LOW', 'NORMAL', 'HIGH', 'URGENT'] as const;
const SYNC_DELAY = 800;

/**
 * The walk-through on the phone or tablet (requirement 179, decisions 494–496, ADR-053): one section at a time with
 * large buttons; every entry is stored on the device first and sent when there is a connection.
 */
@Component({
  selector: 'ot-site-inspection-page',
  imports: [
    EmptyState,
    FormsModule,
    HelpLink,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatMenuModule,
    MatProgressBarModule,
    MatSelectModule,
    MatTooltipModule,
    RouterLink,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: {
    '(window:online)': 'onOnline()',
    '(window:offline)': 'online.set(false)',
  },
  templateUrl: './site-inspection-page.html',
  styleUrls: ['./site-inspection-page.scss', './site-inspection-items.scss'],
})
export class SiteInspectionPage implements OnInit {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly router = inject(Router);
  private readonly notify = inject(Notify);
  private readonly transloco = inject(TranslocoService);
  private readonly language = toSignal(this.transloco.langChanges$, {
    initialValue: this.transloco.getActiveLang(),
  });

  /** The store and the server calls; replaced in tests. */
  store: OfflineStore = inject(SITE_INSPECTION_STORE);
  sync: SyncApi = syncApi(this.api);

  readonly id = input.required({ transform: numberAttribute });
  /** Started without the full application (no connection at start, see main.ts). */
  readonly offlineStart = input(false);

  protected readonly results = RESULTS;
  protected readonly priorities = PRIORITIES;
  protected readonly mode = signal<Mode>('loading');
  protected readonly state = signal<LocalInspection | null>(null);
  protected readonly remote = signal<SiteInspectionResponse | null>(null);
  protected readonly syncState = signal<SyncState>('synced');
  protected readonly online = signal(globalThis.navigator?.onLine ?? true);
  protected readonly sectionIndex = signal(0);
  protected readonly photoUrls = signal<Record<string, string>>({});
  protected readonly open = signal<string | null>(null);
  protected readonly busy = signal(false);

  protected readonly sections = computed<Section[]>(() => {
    const state = this.state();
    if (!state) {
      return [];
    }
    const titles: string[] = [];
    for (const item of state.items) {
      if (!item.extra && !titles.includes(item.section)) {
        titles.push(item.section);
      }
    }
    const extra = state.items.filter((i) => i.extra);
    const sections = titles.map((title) =>
      section(
        title,
        state.items.filter((i) => !i.extra && i.section === title),
      ),
    );
    sections.push(section(EXTRA_SECTION, extra));
    return sections;
  });
  protected readonly current = computed(
    () => this.sections()[Math.min(this.sectionIndex(), this.sections().length - 1)],
  );
  protected readonly answered = computed(
    () =>
      this.state()?.items.filter((i) => i.result !== undefined && i.result !== null).length ?? 0,
  );
  protected readonly total = computed(() => this.state()?.items.length ?? 0);
  protected readonly waitingPhotos = computed(
    () =>
      this.state()?.items.reduce((n, i) => n + i.photos.filter((p) => !p.uploaded).length, 0) ?? 0,
  );
  protected readonly unsent = computed(() => {
    const state = this.state();
    return state ? hasUnsent(state) : false;
  });

  private timer?: ReturnType<typeof setTimeout>;
  private inFlight?: Promise<SyncState>;
  private again = false;

  constructor() {
    inject(DestroyRef).onDestroy(() => {
      clearTimeout(this.timer);
      Object.values(this.photoUrls()).forEach((url) => URL.revokeObjectURL(url));
    });
  }

  ngOnInit(): void {
    void this.openWalk();
  }

  /** The walk-through of this device, else the state on the server. */
  private async openWalk(): Promise<void> {
    const local = this.store.available
      ? await this.store.get(this.id()).catch(() => undefined)
      : undefined;
    if (local && local.deviceId === deviceId()) {
      await this.show(local);
      return;
    }
    try {
      const response = await this.api.invoke(getSiteInspection, { id: this.id() });
      this.remote.set(response);
      if (response.status !== 'IN_PROGRESS') {
        this.mode.set('closed');
      } else if (response.deviceId === deviceId()) {
        await this.show(await loadOntoDevice(this.api, this.store, response));
      } else {
        this.mode.set('otherDevice');
      }
    } catch {
      this.mode.set('missing');
    }
  }

  private async show(local: LocalInspection): Promise<void> {
    this.state.set(local);
    this.mode.set('walk');
    const photos = await this.store.photos(local.id).catch(() => []);
    const urls: Record<string, string> = {};
    for (const photo of photos) {
      const url = objectUrl(photo.blob);
      if (url) {
        urls[photo.clientId] = url;
      }
    }
    this.photoUrls.set(urls);
    this.syncState.set(local.takenOver ? 'takenOver' : local.failed ? 'failed' : 'synced');
    if (!local.takenOver && !local.failed) {
      void this.runSync();
    }
  }

  // ---- entries ---------------------------------------------------------------------------------------------

  protected setResult(item: LocalItem, result: (typeof RESULTS)[number]): void {
    const next = item.result === result ? undefined : result;
    void this.change(item.clientId, { result: next });
    if (next === 'DEFECT') {
      this.open.set(item.clientId);
    }
  }

  protected change(clientId: string, patch: Partial<LocalItem>): Promise<void> {
    return this.mutate((s) => {
      const item = s.items.find((i) => i.clientId === clientId);
      if (!item) {
        return;
      }
      Object.assign(item, patch);
      s.revision += 1;
      s.pending[clientId] = s.revision;
    });
  }

  protected toggle(item: LocalItem): void {
    this.open.update((open) => (open === item.clientId ? null : item.clientId));
  }

  protected unitsOf(buildingId: number | undefined) {
    const units = this.state()?.units ?? [];
    return buildingId ? units.filter((u) => u.buildingId === buildingId) : units;
  }

  /** A defect without a point of the checklist (requirement 179, step 3). */
  protected async addDefect(): Promise<void> {
    const clientId = globalThis.crypto.randomUUID();
    await this.mutate((s) => {
      s.revision += 1;
      s.items.push({
        clientId,
        position: 10_000 + s.items.length,
        section: EXTRA_SECTION,
        text: '',
        extra: true,
        result: 'DEFECT',
        priority: 'NORMAL',
        photos: [],
      });
    });
    this.sectionIndex.set(this.sections().length - 1);
    this.open.set(clientId);
  }

  /** The text of an extra defect; it is sent once it has one. */
  protected setExtraText(item: LocalItem, text: string): void {
    void this.mutate((s) => {
      const target = s.items.find((i) => i.clientId === item.clientId)!;
      target.text = text;
      s.revision += 1;
      if (text.trim()) {
        s.pending[item.clientId] = s.revision;
      }
    });
  }

  protected async removeExtra(item: LocalItem): Promise<void> {
    if (
      !(await confirm(this.dialog, {
        titleKey: 'siteInspections.walk.removeDefect',
        messageKey: 'siteInspections.walk.removeDefectText',
        confirmKey: 'common.delete',
      }))
    ) {
      return;
    }
    for (const photo of item.photos) {
      await this.store.deletePhoto(photo.clientId).catch(() => undefined);
    }
    await this.mutate((s) => {
      s.items = s.items.filter((i) => i.clientId !== item.clientId);
      delete s.pending[item.clientId];
      s.deletedItems.push(item.clientId);
    });
  }

  protected async addPhoto(item: LocalItem, input: HTMLInputElement): Promise<void> {
    const file = input.files?.[0];
    input.value = '';
    if (!file) {
      return;
    }
    const clientId = globalThis.crypto.randomUUID();
    try {
      const blob = await resizePhoto(file);
      await this.store.putPhoto({
        clientId,
        inspectionId: this.id(),
        itemClientId: item.clientId,
        blob,
      });
      const url = objectUrl(blob);
      if (url) {
        this.photoUrls.update((urls) => ({ ...urls, [clientId]: url }));
      }
    } catch {
      // Storage full (requirement 179): the photo is refused, the results stay.
      this.notify.error(this.transloco.translate('siteInspections.walk.storageFull'));
      return;
    }
    await this.mutate((s) => {
      const target = s.items.find((i) => i.clientId === item.clientId);
      target?.photos.push({ clientId, uploaded: false });
      // An extra defect has to reach the server before its photo.
      if (target?.extra && target.text.trim()) {
        s.revision += 1;
        s.pending[target.clientId] ??= s.revision;
      }
    });
  }

  protected async removePhoto(item: LocalItem, clientId: string): Promise<void> {
    const photo = item.photos.find((p) => p.clientId === clientId);
    await this.store.deletePhoto(clientId).catch(() => undefined);
    const url = this.photoUrls()[clientId];
    if (url) {
      URL.revokeObjectURL(url);
    }
    await this.mutate((s) => {
      const target = s.items.find((i) => i.clientId === item.clientId);
      if (target) {
        target.photos = target.photos.filter((p) => p.clientId !== clientId);
      }
      if (photo?.uploaded) {
        s.deletedPhotos.push({ item: item.clientId, photo: clientId });
      }
    });
  }

  protected previous(): void {
    this.sectionIndex.update((i) => Math.max(0, i - 1));
    this.open.set(null);
    globalThis.scrollTo?.({ top: 0 });
  }

  protected next(): void {
    this.sectionIndex.update((i) => Math.min(this.sections().length - 1, i + 1));
    this.open.set(null);
    globalThis.scrollTo?.({ top: 0 });
  }

  protected goTo(index: number): void {
    this.sectionIndex.set(index);
    this.open.set(null);
  }

  protected sectionTitle(title: string): string {
    return title === EXTRA_SECTION ? this.transloco.translate('siteInspections.walk.extra') : title;
  }

  protected placeOf(item: LocalItem): string {
    const state = this.state();
    const parts = [
      state?.buildings.find((b) => b.id === item.buildingId)?.name,
      state?.units.find((u) => u.id === item.unitId)?.name,
      item.place,
    ].filter((p): p is string => !!p);
    return parts.join(', ');
  }

  // ---- synchronisation -------------------------------------------------------------------------------------

  protected onOnline(): void {
    this.online.set(true);
    void this.runSync();
  }

  private async mutate(change: (s: LocalInspection) => void): Promise<void> {
    const updated = await this.store.update(this.id(), change);
    if (updated) {
      this.state.set(updated);
      if (!updated.takenOver && !updated.failed) {
        this.syncState.set('pending');
        clearTimeout(this.timer);
        this.timer = setTimeout(() => void this.runSync(), SYNC_DELAY);
      }
    }
  }

  /** Sends what is waiting; a change during a run starts another one. A second call waits for the running one. */
  protected runSync(): Promise<SyncState> {
    if (this.inFlight) {
      this.again = true;
      return this.inFlight;
    }
    this.inFlight = this.send().finally(() => (this.inFlight = undefined));
    return this.inFlight;
  }

  private async send(): Promise<SyncState> {
    this.syncState.set('syncing');
    let outcome: SyncOutcome;
    do {
      this.again = false;
      outcome = await synchronise(this.store, this.sync, this.id());
    } while (this.again && outcome === 'synced');
    const latest = await this.store.get(this.id());
    if (latest) {
      this.state.set(latest);
    }
    if (outcome === 'offline') {
      this.online.set(false);
    } else if (outcome === 'synced') {
      this.online.set(true);
    }
    this.syncState.set(outcome);
    return outcome;
  }

  // ---- device, completion ----------------------------------------------------------------------------------

  protected format(value: string | undefined): string {
    return value ? formatDateTime(value, this.language()) : '';
  }

  /** "Take over" (decision 495): this device continues; the other one stops on its next sync. */
  protected async takeOver(): Promise<void> {
    const remote = this.remote()!;
    if (
      !(await confirm(this.dialog, {
        titleKey: 'siteInspections.device.takeOver',
        messageKey: 'siteInspections.device.takeOverText',
        messageParams: { device: remote.deviceName },
        confirmKey: 'siteInspections.device.takeOver',
      }))
    ) {
      return;
    }
    this.busy.set(true);
    try {
      const response = await this.api.invoke(takeOverSiteInspection, {
        id: this.id(),
        body: { deviceId: deviceId(), deviceName: deviceName() },
      });
      await this.store.delete(this.id()).catch(() => undefined);
      await this.show(await loadOntoDevice(this.api, this.store, response));
    } catch {
      this.notify.error(this.transloco.translate('common.errors.saveFailed'));
    } finally {
      this.busy.set(false);
    }
  }

  protected async complete(): Promise<void> {
    const state = this.state()!;
    this.busy.set(true);
    try {
      if ((await this.runSync()) !== 'synced') {
        this.notify.error(this.transloco.translate('siteInspections.walk.completeOffline'));
        return;
      }
      const defects = this.state()!.items.filter((i) => i.result === 'DEFECT');
      const result = await firstValueFrom(
        this.dialog
          .open<SiteInspectionCompleteDialog, SiteInspectionCompleteData, SiteInspectionCompletion>(
            SiteInspectionCompleteDialog,
            {
              data: {
                propertyId: state.propertyId,
                defects: defects.map((d) => ({
                  clientId: d.clientId,
                  text: d.text,
                  note: d.note,
                  place: this.placeOf(d),
                  photos: d.photos.length,
                })),
              },
              ...dialogSize('m'),
            },
          )
          .afterClosed(),
      );
      if (!result) {
        return;
      }
      const completed = await this.api.invoke(completeSiteInspection, {
        id: this.id(),
        body: { deviceId: state.deviceId, ...result },
      });
      await this.store.delete(this.id()).catch(() => undefined);
      this.notify.confirm(
        this.transloco.translate('siteInspections.walk.completed', {
          count: completed.ticketIds?.length ?? 0,
        }),
      );
      await this.router.navigate(['/properties', state.propertyId], {
        queryParams: { tab: 'inspections' },
      });
    } catch (error) {
      this.notify.error(
        this.transloco.translate(
          isOffline(error) ? 'siteInspections.walk.completeOffline' : 'common.errors.saveFailed',
        ),
      );
    } finally {
      this.busy.set(false);
    }
  }

  protected async cancel(): Promise<void> {
    if (
      !(await confirm(this.dialog, {
        titleKey: 'siteInspections.walk.cancel',
        messageKey: 'siteInspections.walk.cancelText',
        confirmKey: 'siteInspections.walk.cancel',
      }))
    ) {
      return;
    }
    const propertyId = this.state()?.propertyId ?? this.remote()?.propertyId;
    try {
      await this.api.invoke(cancelSiteInspection, { id: this.id() });
      await this.store.delete(this.id()).catch(() => undefined);
      await this.router.navigate(['/properties', propertyId], {
        queryParams: { tab: 'inspections' },
      });
    } catch (error) {
      this.notify.error(
        this.transloco.translate(
          isOffline(error) ? 'siteInspections.walk.completeOffline' : 'common.errors.saveFailed',
        ),
      );
    }
  }

  /** The entries of this device as one file (JSON with the photos), e.g. after another device took over. */
  protected async download(): Promise<void> {
    const state = this.state()!;
    const photos = await this.store.photos(state.id);
    const files = await Promise.all(
      photos.map(async (p) => ({
        clientId: p.clientId,
        item: p.itemClientId,
        dataUri: await dataUri(p.blob),
      })),
    );
    const content = JSON.stringify(
      {
        propertyName: state.propertyName,
        checklist: state.templateName,
        items: state.items.map(({ photos: itemPhotos, ...item }) => ({
          ...item,
          section: this.sectionTitle(item.section),
          place: this.placeOf({ ...item, photos: itemPhotos }) || undefined,
          photos: itemPhotos.map((p) => p.clientId),
        })),
        photos: files,
      },
      null,
      2,
    );
    saveFile(
      new Blob([content], { type: 'application/json' }),
      `${this.transloco.translate('siteInspections.protocolFile', { name: state.propertyName })}.json`,
    );
  }

  /** Removes the walk-through from this device after the download (taken over or refused). */
  protected async discard(): Promise<void> {
    if (
      !(await confirm(this.dialog, {
        titleKey: 'siteInspections.walk.discard',
        messageKey: 'siteInspections.walk.discardText',
        confirmKey: 'siteInspections.walk.discard',
      }))
    ) {
      return;
    }
    const propertyId = this.state()!.propertyId;
    await this.store.delete(this.id());
    await this.router.navigate(['/properties', propertyId], {
      queryParams: { tab: 'inspections' },
    });
  }

  protected reload(): void {
    globalThis.location.reload();
  }
}

function section(title: string, items: LocalItem[]): Section {
  return {
    title,
    items,
    answered: items.filter((i) => i.result !== undefined && i.result !== null).length,
  };
}

/** A URL for the thumbnail; none if the browser returns no real blob from storage. */
function objectUrl(blob: Blob): string | null {
  try {
    return URL.createObjectURL(blob);
  } catch {
    return null;
  }
}

function dataUri(blob: Blob): Promise<string> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve(reader.result as string);
    reader.onerror = () => reject(reader.error ?? new Error('read'));
    reader.readAsDataURL(blob);
  });
}
