import { BreakpointObserver, MediaMatcher } from '@angular/cdk/layout';
import { Injectable, Injector, inject, signal } from '@angular/core';
import { MatDialog } from '@angular/material/dialog';
import { Router } from '@angular/router';
import { TranslocoService } from '@jsverse/transloco';
import type { Config, Driver, DriveStep } from 'driver.js';
import { Subscription, firstValueFrom, skip } from 'rxjs';

import { Api } from '../../api/api';
import { setPortalTour } from '../../api/fn/portal/set-portal-tour';
import { setTour } from '../../api/fn/me/set-tour';
import { CurrentUserService } from '../auth/current-user.service';
import { SessionService, TourState } from '../auth/session.service';
import { NavigationDrawer } from '../layout/navigation-drawer';
import { TourOfferChoice, TourOfferDialog } from './tour-offer-dialog';
import {
  DESKTOP_QUERY,
  PHONE_QUERY,
  PageTourName,
  TourAudience,
  TourContext,
  TourLayout,
  TourStep,
  isPageOfTour,
  pageTourEntry,
  pageTourSteps,
  tourSteps,
} from './tour-steps';

/** Set to "off" in local storage, the tour is never offered – E2E tests and help screenshots (requirement 052). */
export const TOUR_SWITCH_KEY = 'ot.tour';
/** "Not now" is asked again at the next login, not on every page load of this session. */
const ASKED_KEY = 'ot.tour.asked';
/** Markers for the progress text, replaced by the placeholders of driver.js. */
const CURRENT = '\u2063current\u2063';
const TOTAL = '\u2063total\u2063';
/** How long the tour waits for the element of a step after navigating. */
const ELEMENT_TIMEOUT_MS = 3000;
/** How long a page tour waits for the elements of its later steps once the first one is there. */
const OTHER_ELEMENTS_TIMEOUT_MS = 2000;
/** How long a page tour started elsewhere waits for the list and the record it opens. */
const ENTRY_TIMEOUT_MS = 10000;

/**
 * The interactive tour (requirement 052, decision 149): offered once after the first login, restartable from the
 * help and the user menu. Every start determines the layout (phone, tablet, desktop) and uses its steps and
 * placement; resizing or switching the language continues at the same step. driver.js is loaded on start only.
 */
@Injectable({ providedIn: 'root' })
export class TourService {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly router = inject(Router);
  private readonly transloco = inject(TranslocoService);
  private readonly media = inject(MediaMatcher);
  private readonly breakpoints = inject(BreakpointObserver);
  private readonly drawer = inject(NavigationDrawer);
  private readonly session = inject(SessionService);
  // Staff permissions are read only for staff tours: in the portal GET /me would answer 403.
  private readonly injector = inject(Injector);

  private driver: Driver | null = null;
  private steps: readonly TourStep[] = [];
  private audience: TourAudience = 'staff';
  private layout: TourLayout = 'desktop';
  private index = 0;
  /** The page tour that is running; null for the general tour. */
  private page: PageTourName | null = null;
  private restarting = false;
  private watchers: Subscription[] = [];

  /** Whether the tour is showing. */
  readonly running = signal(false);

  /** The layout of the current display. */
  currentLayout(): TourLayout {
    if (this.media.matchMedia(PHONE_QUERY).matches) {
      return 'phone';
    }
    return this.media.matchMedia(DESKTOP_QUERY).matches ? 'desktop' : 'tablet';
  }

  /** After the login: offers the tour if it is new or was postponed (not in this session, not in tests). */
  async offer(audience: TourAudience, state: TourState | null): Promise<void> {
    if (state === null || state === 'SEEN' || this.suppressed()) {
      return;
    }
    this.remember(ASKED_KEY, sessionStorage);
    const choice = await firstValueFrom(
      this.dialog
        .open<TourOfferDialog, void, TourOfferChoice>(TourOfferDialog, {
          width: '28rem',
          maxWidth: '94vw',
        })
        .afterClosed(),
    );
    if (choice === 'start') {
      await this.start(audience);
    } else if (choice === 'never') {
      await this.save(audience, 'SEEN');
    } else {
      await this.save(audience, 'POSTPONED');
    }
  }

  /**
   * Starts the tour at a step – an index or the id of a step (to continue where it was ended, requirement 140) – with
   * the steps and placement of the current display.
   */
  async start(audience: TourAudience, fromStep: number | string = 0): Promise<void> {
    this.stop(true);
    this.audience = audience;
    this.page = null;
    this.layout = this.currentLayout();
    const steps = this.visibleSteps(tourSteps(audience, this.layout, this.context(audience)));
    const index =
      typeof fromStep === 'number'
        ? fromStep
        : Math.max(
            0,
            steps.findIndex((s) => s.id === fromStep),
          );
    await this.run(steps, index);
  }

  /** The chapter of a step id of the start tour, e.g. to offer "Continue at Leases" (requirement 140). */
  chapterOf(stepId: string): string | null {
    return (
      tourSteps('staff', this.currentLayout(), this.context('staff')).find((s) => s.id === stepId)
        ?.chapter ?? null
    );
  }

  /**
   * Starts the tour of a main page (requirement 127). Started elsewhere (help page), it opens the page first – a
   * detail page with its first record. Steps whose element the page does not show (no data, no permission) are left
   * out; the tour is never marked as seen.
   */
  async startPage(name: PageTourName, fromStep = 0): Promise<void> {
    this.stop(true);
    if (!isPageOfTour(name, this.path())) {
      await this.openPage(name);
    }
    this.audience = 'staff';
    this.page = name;
    this.layout = this.currentLayout();
    const steps = pageTourSteps(name, this.layout);
    const first = steps.find((step) => step.element)?.element;
    if (first) {
      await waitFor(first, ELEMENT_TIMEOUT_MS);
    }
    // Parts of a page load one after another (e.g. the change information with "History"); the other steps get a
    // moment to appear before steps without an element on this page are left out.
    await waitForAll(
      steps.filter((step) => step.element && !step.tab).map((step) => step.element!),
      OTHER_ELEMENTS_TIMEOUT_MS,
    );
    // Steps in another tab are checked when they are reached.
    await this.run(
      steps.filter((step) => !step.element || step.tab || shown(step.element)),
      fromStep,
    );
  }

  private async openPage(name: PageTourName): Promise<void> {
    const entry = pageTourEntry(name);
    await this.router.navigateByUrl(entry.list);
    if (!entry.row) {
      return;
    }
    // A list may render its rows twice while it loads; a click on a replaced row is repeated.
    const started = Date.now();
    while (!isPageOfTour(name, this.path()) && Date.now() - started < ENTRY_TIMEOUT_MS) {
      await waitFor(entry.row, ENTRY_TIMEOUT_MS);
      (document.querySelector(entry.row) as HTMLElement | null)?.click();
      await new Promise((resolve) => setTimeout(resolve, 300));
    }
  }

  private async run(steps: readonly TourStep[], fromStep: number): Promise<void> {
    if (steps.length === 0) {
      return;
    }
    this.steps = steps;
    this.index = Math.min(fromStep, this.steps.length - 1);
    const { driver } = await import('driver.js');
    const config: Config = {
      steps: this.steps.map((step) => this.driveStep(step)),
      showProgress: true,
      // driver.js fills in {{current}} and {{total}}; passing those as parameters would make Transloco loop.
      progressText: this.progressText(),
      nextBtnText: this.transloco.translate('tour.next'),
      prevBtnText: this.transloco.translate('tour.back'),
      doneBtnText: this.transloco.translate('tour.done'),
      allowClose: true,
      // No movement for users who asked their system for reduced motion.
      animate: !this.media.matchMedia('(prefers-reduced-motion: reduce)').matches,
      overlayOpacity: 0.55,
      stagePadding: 6,
      stageRadius: 8,
      smoothScroll: true,
      onNextClick: () => void this.go(this.index + 1),
      onPrevClick: () => void this.go(this.index - 1),
      onCloseClick: () => this.stop(false),
      onDestroyed: () => this.ended(),
    };
    this.driver = driver(config);
    this.running.set(true);
    this.watch();
    await this.prepare(this.steps[this.index]);
    this.driver.drive(this.index);
  }

  /** Stops the tour; `silently` for a restart (the tour is not marked as seen). */
  stop(silently: boolean): void {
    if (!this.driver) {
      return;
    }
    this.restarting = silently;
    this.driver.destroy();
  }

  private async go(target: number): Promise<void> {
    if (!this.driver) {
      return;
    }
    if (target >= this.steps.length) {
      this.stop(false);
      return;
    }
    if (target < 0) {
      return;
    }
    const forward = target >= this.index;
    this.index = target;
    await this.prepare(this.steps[target]);
    const step = this.steps[target];
    // A page step whose element its page or tab does not show (no data, no permission) is passed over.
    if ((this.page || step.entry) && step.element && !shown(step.element)) {
      await this.go(target + (forward ? 1 : -1));
      return;
    }
    this.driver?.moveTo(target);
  }

  /** Navigates to the step's page and opens or closes the drawer, then waits for the element. */
  private async prepare(step: TourStep | undefined): Promise<void> {
    if (!step) {
      return;
    }
    if (step.route && !this.onRoute(step.route)) {
      await this.router.navigateByUrl(step.route);
    }
    // The start tour opens the page of a page tour chapter, a detail page with its first record (requirement 140).
    if (step.entry && !isPageOfTour(step.entry, this.path())) {
      await this.openPage(step.entry);
      if (step.element) {
        await waitFor(step.element, ELEMENT_TIMEOUT_MS);
      }
    }
    if (step.tab) {
      await this.router.navigate([], {
        queryParams: { tab: step.tab },
        queryParamsHandling: 'merge',
      });
    }
    if (step.inDrawer) {
      await this.drawer.open();
    } else {
      await this.drawer.close();
    }
    if (step.element) {
      await waitFor(step.element, ELEMENT_TIMEOUT_MS);
    }
  }

  private driveStep(step: TourStep): DriveStep {
    return {
      // A missing element shows the popover centred without highlight.
      ...(step.element ? { element: step.element } : {}),
      popover: {
        title: this.transloco.translate(`tour.${step.textKey}.title`),
        description: this.transloco.translate(`tour.${step.textKey}.text`),
        popoverClass: step.popoverClass,
        ...(step.side && step.side !== 'over' ? { side: step.side, align: 'start' as const } : {}),
        // Requirement 140: the chapter in the progress ("Leases · 12 of 31") and a button to the next page.
        ...(step.chapter
          ? {
              progressText: `${this.transloco.translate('tour.chapters.' + step.chapter)} · ${this.progressText()}`,
              onPopoverRender: (popover: { footerButtons: HTMLElement }) =>
                this.addNextPageButton(popover.footerButtons, step),
            }
          : {}),
      },
    };
  }

  private progressText(): string {
    return this.transloco
      .translate('tour.progress', { current: CURRENT, total: TOTAL })
      .replace(CURRENT, '{{current}}')
      .replace(TOTAL, '{{total}}');
  }

  /** "Next page": to the first step of the next chapter, when there is one after this chapter's last step. */
  private addNextPageButton(footer: HTMLElement, step: TourStep): void {
    const index = this.steps.indexOf(step);
    const next = this.steps.findIndex(
      (s, i) => i > index && s.chapter !== step.chapter && s.id !== 'done',
    );
    if (next < 0 || next === index + 1) {
      return;
    }
    const button = document.createElement('button');
    button.type = 'button';
    button.className = 'ot-tour-next-page';
    button.dataset['testid'] = 'tour-next-page';
    button.textContent = this.transloco.translate('tour.nextPage');
    button.addEventListener('click', () => void this.go(next));
    footer.prepend(button);
  }

  /** Steps of the current page whose element exists but is hidden are left out (permissions, collapsed areas). */
  private visibleSteps(steps: readonly TourStep[]): readonly TourStep[] {
    return steps.filter((step) => {
      if (!step.element || step.route || step.inDrawer) {
        return true;
      }
      const element = document.querySelector(step.element);
      return (
        element === null || (element as HTMLElement).offsetParent !== null || this.drawer.overlays
      );
    });
  }

  /** Resizing across a layout or switching the language restarts at the same step. */
  private watch(): void {
    this.unwatch();
    this.watchers.push(
      this.breakpoints
        .observe([PHONE_QUERY, DESKTOP_QUERY])
        .pipe(skip(1))
        .subscribe(() => {
          if (this.running() && this.currentLayout() !== this.layout) {
            void this.restartAtCurrentStep();
          }
        }),
      this.transloco.langChanges$.pipe(skip(1)).subscribe(() => {
        if (this.running()) {
          void this.restartAtCurrentStep();
        }
      }),
    );
  }

  private async restartAtCurrentStep(): Promise<void> {
    const id = this.steps[this.index]?.id;
    const audience = this.audience;
    if (this.page) {
      const page = this.page;
      const index = this.index;
      this.stop(true);
      await this.startPage(page, index);
      return;
    }
    this.stop(true);
    const layout = this.currentLayout();
    const steps = tourSteps(audience, layout, this.context(audience));
    const index = Math.max(
      0,
      steps.findIndex((s) => s.id === id),
    );
    await this.start(audience, index);
  }

  private context(audience: TourAudience): TourContext {
    return {
      isAdmin: audience === 'staff' && this.injector.get(CurrentUserService).isAdmin(),
      tenant: this.session.portalRole() !== 'OWNER',
      owner: this.session.portalRole() !== 'TENANT',
    };
  }

  private ended(): void {
    this.driver = null;
    this.running.set(false);
    this.unwatch();
    void this.drawer.close();
    if (this.restarting) {
      this.restarting = false;
      return;
    }
    // Page tours are taken on request only; the offer of the general tour is not affected.
    if (this.page) {
      this.page = null;
      return;
    }
    // Finished or ended: not offered again, on no device. Ended before the last step, the step is kept so the help
    // can offer to continue there (requirement 140).
    const last = this.index >= this.steps.length - 1;
    void this.save(this.audience, 'SEEN', last ? undefined : this.steps[this.index]?.id);
  }

  private unwatch(): void {
    this.watchers.forEach((w) => w.unsubscribe());
    this.watchers = [];
  }

  private async save(audience: TourAudience, state: TourState, progress?: string): Promise<void> {
    try {
      if (audience === 'staff') {
        await this.api.invoke(setTour, { body: { state, ...(progress ? { progress } : {}) } });
        this.session.setTourProgress(progress ?? null);
      } else {
        await this.api.invoke(setPortalTour, { body: { state } });
      }
    } catch {
      // Not remembered on the server: the tour is offered again at the next login.
    }
  }

  private path(): string {
    return this.router.url.split(/[?#]/)[0];
  }

  private onRoute(route: string): boolean {
    const path = this.path();
    return route === '/' ? path === '/' || path === '' : path === route;
  }

  private suppressed(): boolean {
    try {
      return (
        localStorage.getItem(TOUR_SWITCH_KEY) === 'off' || sessionStorage.getItem(ASKED_KEY) === '1'
      );
    } catch {
      return false;
    }
  }

  private remember(key: string, storage: Storage): void {
    try {
      storage.setItem(key, '1');
    } catch {
      // Without storage the offer may come again on reload.
    }
  }
}

/** Resolves when an element matching the selector exists, or after the timeout. */
function waitFor(selector: string, timeoutMs: number): Promise<void> {
  return new Promise((resolve) => {
    const started = Date.now();
    const check = () => {
      if (document.querySelector(selector) || Date.now() - started > timeoutMs) {
        resolve();
      } else {
        setTimeout(check, 50);
      }
    };
    check();
  });
}

/** Resolves when every selector matches a shown element, or after the timeout. */
function waitForAll(selectors: readonly string[], timeoutMs: number): Promise<void> {
  return new Promise((resolve) => {
    const started = Date.now();
    const check = () => {
      if (selectors.every((selector) => shown(selector)) || Date.now() - started > timeoutMs) {
        resolve();
      } else {
        setTimeout(check, 50);
      }
    };
    check();
  });
}

/** Whether an element matching the selector is shown (exists and is not hidden, e.g. in a closed tab). */
function shown(selector: string): boolean {
  const element = document.querySelector<HTMLElement>(selector);
  return element !== null && (element.offsetParent !== null || element.getClientRects().length > 0);
}
