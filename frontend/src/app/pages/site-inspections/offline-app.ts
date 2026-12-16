import { provideHttpClient } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  InjectionToken,
  type EnvironmentProviders,
  type Provider,
  type Type,
  inject,
  isDevMode,
} from '@angular/core';
import { MAT_ICON_DEFAULT_OPTIONS, MatIcon } from '@angular/material/icon';
import { bootstrapApplication } from '@angular/platform-browser';
import {
  Router,
  RouterLink,
  RouterOutlet,
  type UrlSegment,
  provideRouter,
  withComponentInputBinding,
} from '@angular/router';
import { type TranslocoLoader, TranslocoDirective, provideTransloco } from '@jsverse/transloco';

import { provideApiConfiguration } from '../../api/api-configuration';
import { AVAILABLE_LANGUAGES, DEFAULT_LANGUAGE, initialLanguage } from '../../core/i18n/languages';
import { TranslocoHttpLoader } from '../../core/i18n/transloco-loader';
import { deviceId } from './device';
import { type LocalInspection, OfflineStore, waitingPhotos } from './offline-store';
import { SiteInspectionPage } from './site-inspection-page';

const PATH = /^\/site-inspections\/(\d+)\/?$/;

/** The walk-through of an address such as /site-inspections/12, or null. */
export function siteInspectionOf(pathname: string): number | null {
  const match = PATH.exec(pathname);
  return match ? Number(match[1]) : null;
}

/** The walk-throughs kept on this device, read once at the start of the offline app. */
export const KEPT = new InjectionToken<readonly LocalInspection[]>('ot.offline.kept');

/**
 * "No connection" with the walk-throughs kept on this device (requirement 223, gap L35): any address other than a
 * kept walk-through starts here, so a walk-through can be continued after the app was closed. Reached by a link
 * inside the offline app, the address is loaded normally instead – with a connection the application starts, without
 * one this list comes back.
 */
@Component({
  selector: 'ot-offline-site-inspections',
  imports: [MatIcon, RouterLink, TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <main class="ot-offline" data-testid="offline-site-inspections" *transloco="let t">
      <span class="material-symbols-outlined ot-offline-icon" aria-hidden="true">cloud_off</span>
      <h1>{{ t('offline.title') }}</h1>
      <p>{{ t('siteInspections.offline.listText') }}</p>
      <p class="list-title">
        <strong>{{ t('siteInspections.offline.listTitle') }}</strong>
      </p>
      <ul class="ot-card-list">
        @for (inspection of kept; track inspection.id) {
          <li>
            <a
              class="ot-list-card"
              [routerLink]="['/site-inspections', inspection.id]"
              data-testid="offline-site-inspection"
            >
              <mat-icon aria-hidden="true">fact_check</mat-icon>
              <span class="ot-list-card-body">
                <span class="ot-list-card-title">{{ inspection.propertyName }}</span>
                <span class="ot-list-card-meta">
                  {{ inspection.templateName }}
                  @if (inspection.createdAt) {
                    ·
                    {{ t('siteInspections.offline.started', { date: date(inspection.createdAt) }) }}
                  }
                </span>
                @if (waiting(inspection); as count) {
                  <span class="ot-list-card-meta" data-testid="offline-site-inspection-photos">
                    {{ t('siteInspections.offline.waitingPhotos', { count }) }}
                  </span>
                }
              </span>
            </a>
          </li>
        }
      </ul>
      <button type="button" class="ot-offline-retry" data-testid="offline-retry" (click)="retry()">
        {{ t('offline.retry') }}
      </button>
    </main>
  `,
  styles: `
    .list-title,
    .ot-card-list {
      text-align: start;
    }
  `,
})
export class OfflineSiteInspectionList {
  protected readonly kept = inject(KEPT);

  constructor() {
    // The component is created while the router activates it, before the navigation ends (ngOnInit runs only after
    // it): a router that already navigated means a link inside the offline app.
    if (inject(Router).navigated) {
      globalThis.location.reload();
    }
  }

  protected waiting(inspection: LocalInspection): number {
    return waitingPhotos(inspection);
  }

  protected date(iso: string): string {
    return new Date(iso).toLocaleDateString(initialLanguage(), { timeZone: 'Europe/Berlin' });
  }

  protected retry(): void {
    globalThis.location.reload();
  }
}

@Component({
  selector: 'ot-root',
  imports: [RouterOutlet],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: '<router-outlet />',
})
class OfflineSiteInspectionApp {}

/** The walk-throughs kept on this device (not those another device took over from it). */
export async function keptOnThisDevice(store: OfflineStore): Promise<LocalInspection[]> {
  const all = await store.all().catch(() => [] as LocalInspection[]);
  const device = deviceId();
  return all
    .filter((inspection) => inspection.deviceId === device)
    .sort((a, b) => a.propertyName.localeCompare(b.propertyName) || a.id - b.id);
}

/**
 * Without a connection at start (ADR-053): if the address is a walk-through kept on this device, only its page
 * starts – without login, configuration and server calls; the entries stay on the device until the connection is
 * back. Any other address shows "No connection" with the list of the walk-throughs kept on this device (requirement
 * 223), from which one opens. Returns false if there is nothing to show, so the caller shows "No connection".
 * `loader` gives the translations (the self-contained offline page of the iOS app brings them inlined).
 */
export async function startOffline(
  store = new OfflineStore(),
  loader: Type<TranslocoLoader> = TranslocoHttpLoader,
  bootstrap: (
    root: Type<unknown>,
    providers: (Provider | EnvironmentProviders)[],
  ) => Promise<unknown> = (root, providers) => bootstrapApplication(root, { providers }),
): Promise<boolean> {
  if (!store.available) {
    return false;
  }
  const kept = await keptOnThisDevice(store);
  if (kept.length === 0) {
    return false;
  }
  await bootstrap(OfflineSiteInspectionApp, [
    provideRouter(
      [
        {
          path: 'site-inspections/:id',
          component: SiteInspectionPage,
          data: { offlineStart: true },
          // Only a walk-through kept on this device opens; any other shows the list.
          canMatch: [
            (_route: unknown, segments: UrlSegment[]) =>
              kept.some((inspection) => inspection.id === Number(segments[1]?.path)),
          ],
        },
        { path: '**', component: OfflineSiteInspectionList },
      ],
      withComponentInputBinding(),
    ),
    { provide: KEPT, useValue: kept },
    provideHttpClient(),
    provideApiConfiguration(''),
    provideTransloco({
      config: {
        availableLangs: [...AVAILABLE_LANGUAGES],
        defaultLang: initialLanguage(),
        fallbackLang: DEFAULT_LANGUAGE,
        missingHandler: { useFallbackTranslation: true },
        prodMode: !isDevMode(),
      },
      loader,
    }),
    { provide: MAT_ICON_DEFAULT_OPTIONS, useValue: { fontSet: 'material-symbols-outlined' } },
  ]);
  return true;
}
