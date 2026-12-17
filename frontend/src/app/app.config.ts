import { ApplicationConfig, isDevMode, provideBrowserGlobalErrorListeners } from '@angular/core';
import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { provideRouter, withComponentInputBinding } from '@angular/router';
import { provideServiceWorker } from '@angular/service-worker';
import { MAT_ICON_DEFAULT_OPTIONS } from '@angular/material/icon';
import { MatPaginatorIntl } from '@angular/material/paginator';
import { provideTransloco } from '@jsverse/transloco';
import {
  authInterceptor,
  provideAuth,
  withAppInitializerAuthCheck,
} from 'angular-auth-oidc-client';

import { provideApiConfiguration } from './api/api-configuration';
import { routes } from './app.routes';
import { authConfig } from './core/auth/auth.config';
import { DESKTOP, OIDC_AUTHORITY, RuntimeConfig } from './core/runtime-config';
import { AVAILABLE_LANGUAGES, DEFAULT_LANGUAGE, initialLanguage } from './core/i18n/languages';
import { TranslocoHttpLoader } from './core/i18n/transloco-loader';
import { provideIsoDateAdapter } from './core/forms/iso-date-adapter';
import { TranslatedPaginatorIntl } from './core/list/paginator-intl';
import { serviceWorkerEnabled } from './core/pwa/service-worker';
import { provideDisabledInteractiveGuard } from './core/layout/disabled-interactive';

export function appConfig(runtimeConfig: RuntimeConfig): ApplicationConfig {
  return {
    providers: [
      provideBrowserGlobalErrorListeners(),
      { provide: DESKTOP, useValue: runtimeConfig.mode === 'desktop' },
      { provide: OIDC_AUTHORITY, useValue: runtimeConfig.oidcAuthority },
      provideRouter(routes, withComponentInputBinding()),
      // Installable web app (requirement 117): the worker caches the program files only, never data.
      provideServiceWorker('ngsw-worker.js', {
        enabled: serviceWorkerEnabled(
          runtimeConfig,
          globalThis.navigator?.userAgent ?? '',
          isDevMode(),
        ),
        registrationStrategy: 'registerWhenStable:30000',
      }),
      provideHttpClient(withInterceptors([authInterceptor()])),
      // Generated API client (ADR-012): paths already start with /api, so no root URL.
      provideApiConfiguration(''),
      // Processes the login callback and restores the session before the app starts.
      provideAuth(
        { config: authConfig(runtimeConfig.oidcAuthority, runtimeConfig.mode) },
        withAppInitializerAuthCheck(),
      ),
      provideTransloco({
        config: {
          availableLangs: [...AVAILABLE_LANGUAGES],
          defaultLang: initialLanguage(),
          fallbackLang: DEFAULT_LANGUAGE,
          missingHandler: { useFallbackTranslation: true },
          reRenderOnLangChange: true,
          prodMode: !isDevMode(),
        },
        loader: TranslocoHttpLoader,
      }),
      // Date pickers on ISO strings, shown in the format of the UI language.
      ...provideIsoDateAdapter(),
      // Paginator labels in the UI language instead of Material's English defaults.
      { provide: MatPaginatorIntl, useClass: TranslatedPaginatorIntl },
      // Icons come from the self-hosted "material-symbols" package (no Google Fonts requests).
      { provide: MAT_ICON_DEFAULT_OPTIONS, useValue: { fontSet: 'material-symbols-outlined' } },
      // A button disabled for a known reason shows its tooltip but never runs its action.
      provideDisabledInteractiveGuard(),
    ],
  };
}
