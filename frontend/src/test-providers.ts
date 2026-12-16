import { provideServiceWorker } from '@angular/service-worker';

import { provideIsoDateAdapter } from './app/core/forms/iso-date-adapter';
import { provideDisabledInteractiveGuard } from './app/core/layout/disabled-interactive';

/**
 * Providers of every unit test, like in app.config.ts: date pickers on ISO strings, the guard against clicks on
 * buttons disabled with a reason (requirement 221), and the service worker switched off as in development
 * (requirement 117).
 */
export default [
  ...provideIsoDateAdapter(),
  provideDisabledInteractiveGuard(),
  provideServiceWorker('ngsw-worker.js', { enabled: false }),
];
