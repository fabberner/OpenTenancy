import type { CapacitorConfig } from '@capacitor/cli';

/**
 * The apps of OpenTenancy (requirement 120, ADR-043, decision 352): a bundled start page (www/) that opens the
 * installations. Which addresses stay in the app is decided natively from the saved list (Android:
 * NavigationRules), not by a fixed `allowNavigation`, because the installations are the user's.
 */
const config: CapacitorConfig = {
  appId: 'org.opentenancy.app',
  appName: 'OpenTenancy',
  webDir: 'www',
  // Marks the web view, so installations know they run in the app: the stores allow links to donations for the
  // developer only within narrow limits, so the app hides them (decision 582).
  appendUserAgent: 'OpenTenancyApp',
  android: {
    // No mixed content: an https installation never loads http resources.
    allowMixedContent: false,
  },
  ios: {
    // The installation's pages keep clear of the status bar and the home indicator, as in Safari.
    contentInset: 'always',
  },
  plugins: {
    // The address check of the start page needs no CORS from the installation (native requests).
    CapacitorHttp: { enabled: false },
  },
};

export default config;
