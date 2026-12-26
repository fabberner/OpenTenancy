import { NgTemplateOutlet } from '@angular/common';
import { UnsavedChanges } from './core/forms/unsaved-changes';
import { BreakpointObserver, MediaMatcher } from '@angular/cdk/layout';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  DestroyRef,
  effect,
  inject,
  Injector,
  OnInit,
  signal,
  viewChild,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { NavigationEnd, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { filter, map } from 'rxjs';
import { MatButtonModule } from '@angular/material/button';
import { MatDividerModule } from '@angular/material/divider';
import { MatIconModule } from '@angular/material/icon';
import { MatListModule } from '@angular/material/list';
import { MatMenuModule } from '@angular/material/menu';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSidenav, MatSidenavModule } from '@angular/material/sidenav';
import { MatToolbarModule } from '@angular/material/toolbar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import { AuthService } from './core/auth/auth.service';
import { SessionService } from './core/auth/session.service';
import { AVAILABLE_LANGUAGES, isLanguage, Language } from './core/i18n/languages';
import { LanguageService } from './core/i18n/language.service';
import { applyScheme, ThemeChoice, ThemeService } from './core/theme/theme';
import { FileDrop } from './core/drop/file-drop.service';
import {
  IDLE_NOTICE_KEY,
  IdleService,
  SETUP_SHOWN_KEY,
  readSession,
  takeSession,
  writeSession,
} from './core/auth/idle.service';
import { CurrentUserService } from './core/auth/current-user.service';
import { Avatar } from './core/avatar/avatar';
import type { ProfilePictureData } from './core/avatar/profile-picture-dialog';
import {
  NAVIGATION_GROUPS,
  NavigationItem,
  PORTAL_NAVIGATION,
  SECONDARY_NAVIGATION,
  belongsTo,
} from './core/navigation';
import { TaskBadgeService } from './pages/tasks/task-badge.service';
import { NavigationDrawer } from './core/layout/navigation-drawer';
import { TourService } from './core/tour/tour.service';
import { MatDialog } from '@angular/material/dialog';
import { MatTooltipModule } from '@angular/material/tooltip';
import type { PasswordDialogData } from './core/auth/password-dialog';
import { DESKTOP, OIDC_AUTHORITY, accountSecurityUrl } from './core/runtime-config';
import type { AboutDialogData } from './core/about-dialog';
import { helpBasePath } from './help/help-chapters';
import { Flag } from './core/i18n/flag';
import { AppUpdates } from './core/pwa/app-updates';
import { InstallHint } from './core/pwa/install-hint';
import { InstallHintData, InstallHintDialog } from './core/pwa/install-hint-dialog';
import { manifestFile, useManifest } from './core/pwa/web-manifest';
import { SearchField } from './pages/search/search-field';
import { NotificationBell } from './core/notifications/notification-bell';
import { PHONE_QUERY } from './core/layout/breakpoints';
import { Notify } from './core/notify';
import { dialogSize } from './core/dialog/dialog-size';

/** Narrow screens such as phones in portrait. */
const NARROW = PHONE_QUERY;

/** Application shell: toolbar, side navigation and the routed page. */
@Component({
  selector: 'ot-root',
  imports: [
    MatTooltipModule,
    SearchField,
    NotificationBell,
    Avatar,
    Flag,
    NgTemplateOutlet,
    RouterOutlet,
    RouterLink,
    RouterLinkActive,
    MatButtonModule,
    MatDividerModule,
    MatIconModule,
    MatListModule,
    MatMenuModule,
    MatProgressBarModule,
    MatSidenavModule,
    MatToolbarModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './app.html',
  styleUrl: './app.scss',
})
export class App implements OnInit {
  private readonly transloco = inject(TranslocoService);
  protected readonly auth = inject(AuthService);
  /** Staff see the full navigation, tenants and owners the portal (ADR-019). */
  protected readonly session = inject(SessionService);
  protected readonly currentUser = inject(CurrentUserService);
  /**
   * The shell to draw: only the loading bar until there is a login and its kind is known. Without a login the guard
   * redirects to Keycloak, and the staff shell must not flash up before (requirement 086).
   */
  /** The path of the current page (the page after a logout has no shell). */
  private readonly path = signal(globalThis.location?.pathname ?? '/');
  protected readonly shellKind = computed(() => {
    // Requirement 113, ADR-054 and ADR-058: pages without login and without the shell.
    if (
      ['/signed-out', '/listing/', '/application/', '/order/', '/confirm/'].some((p) =>
        this.path().startsWith(p),
      )
    ) {
      return 'signed-out';
    }
    return this.auth.authenticated() ? this.session.kind() : null;
  });
  /**
   * The entries of the portal menu (requirement 195, decision 569): "My properties" only for owners, meter readings
   * and consumption only for tenants; profile and help below the line, as the secondary entries of the staff app.
   */
  protected readonly portalNavigation = computed(() => {
    const items = PORTAL_NAVIGATION.filter(
      (item) =>
        (item.key !== 'ownership' || this.session.portalRole() !== 'TENANT') &&
        (item.key !== 'meterReadings' || this.session.portalRole() !== 'OWNER') &&
        (item.key !== 'consumption' || this.session.portalRole() !== 'OWNER'),
    );
    const secondary = new Set(['profile', 'help']);
    return {
      main: items.filter((item) => !secondary.has(item.key)),
      secondary: items.filter((item) => secondary.has(item.key)),
    };
  });

  /** The main navigation; the Paperless inbox is a tab of "Documents" (requirement 166). */
  protected readonly navigationGroups = NAVIGATION_GROUPS;
  protected readonly secondaryNavigation = SECONDARY_NAVIGATION;

  /** An entry is active on all its pages and their detail pages (decision 541). */
  protected isActive(item: NavigationItem): boolean {
    return belongsTo(item, this.path());
  }
  /** Due tasks in the navigation, refreshed after every navigation. */
  protected readonly badge = inject(TaskBadgeService);
  protected readonly languages = AVAILABLE_LANGUAGES;
  protected readonly theme = inject(ThemeService);
  protected readonly themeIcons: Record<ThemeChoice, string> = {
    system: 'brightness_auto',
    light: 'light_mode',
    dark: 'dark_mode',
  };

  /** Phones (requirement 049): the navigation lies over the page and opens with the menu button. */
  protected readonly narrow = toSignal(
    inject(BreakpointObserver)
      .observe(NARROW)
      .pipe(map((state) => state.matches)),
    { initialValue: inject(MediaMatcher).matchMedia(NARROW).matches },
  );
  private readonly staffSidenav = viewChild<MatSidenav>('sidenav');
  private readonly portalSidenav = viewChild<MatSidenav>('portalSidenav');
  /** The drawer of the shell on screen: staff and portal have the same side menu (requirement 195). */
  private readonly sidenav = computed(() => this.staffSidenav() ?? this.portalSidenav());

  private readonly tour = inject(TourService);
  private readonly language = inject(LanguageService);
  private readonly idle = inject(IdleService);
  /** Requirement 117: the bar for a new version and the install note on iPhone and iPad. */
  protected readonly updates = inject(AppUpdates);
  protected readonly installHint = inject(InstallHint);
  private readonly activeLanguage = toSignal(this.transloco.langChanges$, {
    initialValue: this.transloco.getActiveLang(),
  });
  /** The flag on the language button shows the current language (decision 338, requirement 121). */
  protected readonly currentLanguage = computed(() => this.activeLanguage());

  constructor() {
    // Requirement 138: no form loses input without asking.
    inject(UnsavedChanges).start();
    document.documentElement.lang = this.transloco.getActiveLang();
    // The colour scheme of the organization (requirement 126), also after an administrator changed it.
    effect(() => applyScheme(this.session.colourScheme()));
    this.updates.start();
    // Staff and portal users install the app with their own shortcuts, in their language (requirement 117).
    effect(() => {
      const language = this.activeLanguage();
      const kind = this.session.kind() === 'portal' ? 'portal' : 'staff';
      useManifest(manifestFile(kind, isLanguage(language) ? language : 'en'));
    });
    const drawer = inject(NavigationDrawer);
    effect(() => drawer.register(this.sidenav() ?? null));
    this.router.events
      .pipe(filter((event) => event instanceof NavigationEnd))
      .subscribe((event) => {
        this.path.set(event.urlAfterRedirects.split('?')[0]);
        this.badge.refresh();
        if (this.narrow()) {
          void this.sidenav()?.close();
        }
      });
  }

  ngOnInit(): void {
    // The tour is offered after the first login (requirement 052).
    void this.session.load().then((kind) => {
      // The language stored for the login wins over the one of this browser (requirement 087).
      this.language.apply(
        this.language.sessionLanguage(this.session.language(), this.session.organizationLanguage()),
      );
      if (kind === 'staff' || kind === 'portal') {
        // Requirement 154: an administrator of a new organization starts with the setup assistant (once per tab);
        // the tour waits until the setup is finished.
        if (kind === 'staff') {
          this.fileDrop.start(this.destroyRef);
        }
        if (kind === 'staff' && this.session.setupPending()) {
          if (this.path() === '/' && !readSession(SETUP_SHOWN_KEY)) {
            writeSession(SETUP_SHOWN_KEY, 'true');
            void this.router.navigateByUrl('/setup');
          }
        } else {
          void this.tour.offer(kind, this.session.tour());
        }
        // Automatic logout after the organization's time without activity (requirement 113).
        this.idle.start(this.session.sessionTimeoutMinutes() ?? 30);
        // Why the user had to log in again, after an automatic logout (requirement 149).
        const minutes = takeSession(IDLE_NOTICE_KEY);
        if (minutes) {
          this.notify.error(this.transloco.translate('signedOut.idle', { minutes }));
        }
      }
    });
  }

  /** The desktop app has local passwords (requirement 100). */
  protected readonly desktop = inject(DESKTOP);
  /** Requirement 188, decision 551: two-factor sign-in is set up on the account page of Keycloak. */
  protected readonly twoFactorUrl = accountSecurityUrl(inject(OIDC_AUTHORITY), this.desktop);
  private readonly dialog = inject(MatDialog);
  private readonly notify = inject(Notify);
  private readonly router = inject(Router);
  /** Requirement 157: files dropped onto the staff area. */
  protected readonly fileDrop = inject(FileDrop);
  private readonly destroyRef = inject(DestroyRef);

  /** Version, license and source (requirement 101). */
  private readonly injector = inject(Injector);

  /** Requirement 143: the user's notification emails; the dialog is loaded on first use. */
  /** Logs out; site inspections do not stay on the device, unsent entries only go after a confirmation. */
  protected async logout(): Promise<void> {
    const { leaveDevice } = await import('./pages/site-inspections/leave-device');
    if (await leaveDevice(this.dialog, this.injector)) {
      this.auth.logout();
    }
  }

  protected async notificationPreferences(): Promise<void> {
    const { NotificationPreferences } =
      await import('./pages/notifications/notification-preferences');
    void this.injector.get(NotificationPreferences).edit('own');
  }

  // The dialogs of the user menu are loaded on first use, so they are not part of the initial bundle.
  protected async profilePicture(): Promise<void> {
    const { ProfilePictureDialog } = await import('./core/avatar/profile-picture-dialog');
    this.dialog.open<InstanceType<typeof ProfilePictureDialog>, ProfilePictureData, boolean>(
      ProfilePictureDialog,
      {
        data: {
          portal: this.shellKind() === 'portal',
          userId: this.currentUser.userId(),
          name: this.auth.displayName(),
        },
      },
    );
  }

  protected async calendarFeed(): Promise<void> {
    const { CalendarFeedDialog } = await import('./pages/calendar/calendar-feed-dialog');
    this.dialog.open(CalendarFeedDialog, { ...dialogSize('m') });
  }

  protected async about(): Promise<void> {
    const { AboutDialog } = await import('./core/about-dialog');
    this.dialog.open<InstanceType<typeof AboutDialog>, AboutDialogData>(AboutDialog, {
      data: {
        licensesPath: `${helpBasePath(this.shellKind() === 'portal' ? 'portal' : 'staff')}/licenses`,
        portal: this.shellKind() === 'portal',
      },
    });
  }

  protected showInstallHint(): void {
    this.dialog.open<InstallHintDialog, InstallHintData>(InstallHintDialog, {
      data: {
        helpLink: `${helpBasePath(this.shellKind() === 'portal' ? 'portal' : 'staff')}/${
          this.shellKind() === 'portal' ? 'portal-phone-and-tablet' : 'phone-and-tablet'
        }`,
      },
    });
  }

  protected async changePassword(): Promise<void> {
    const { PasswordDialog } = await import('./core/auth/password-dialog');
    this.dialog.open<InstanceType<typeof PasswordDialog>, PasswordDialogData, boolean>(
      PasswordDialog,
      { data: {} },
    );
  }

  protected switchLanguage(language: Language): void {
    void this.language.choose(language, this.session.kind());
  }
}
