import { DOCUMENT } from '@angular/common';
import { ApplicationRef, Injectable, inject } from '@angular/core';
import { MatDialog, MatDialogRef } from '@angular/material/dialog';
import { CanDeactivateFn, Route, Routes } from '@angular/router';
import { filter } from 'rxjs';

import { ConfirmDialog, confirm } from '../dialog/confirm-dialog';

/**
 * Changed input of a form: Angular marks a form `ng-dirty` once the user changed something. Search and filter forms
 * (`data-unsaved-ignore`) do not count.
 */
const DIRTY = 'form.ng-dirty:not([data-unsaved-ignore])';
/**
 * On pages only editing forms count (`data-unsaved`): small forms of sections (add a charge, a reading) are reset
 * after saving and would ask without need.
 */
const PAGE_DIRTY = 'form[data-unsaved].ng-dirty';

/** Elements that close a dialog without saving. */
const CLOSERS = '[mat-dialog-close], [matDialogClose]';

/**
 * No form loses input without asking (requirement 138): a dialog with a changed form asks before Esc, a click beside
 * it or "Cancel" closes it – every dialog, without registering; an editing form of a page (`data-unsaved`) asks
 * before the user leaves the page; the browser asks before the tab is closed. Saving closes dialogs programmatically
 * and is never asked about.
 */
@Injectable({ providedIn: 'root' })
export class UnsavedChanges {
  private readonly dialog = inject(MatDialog);
  private readonly document = inject(DOCUMENT);
  private readonly app = inject(ApplicationRef);
  private started = false;

  /** Watches every dialog that opens from now on, and the closing of the tab. */
  start(): void {
    if (this.started) {
      return;
    }
    this.started = true;
    this.dialog.afterOpened
      .pipe(filter((ref) => !(ref.componentInstance instanceof ConfirmDialog)))
      .subscribe((ref) => this.guard(ref));
    // "Cancel" and the close icon of any dialog: caught before mat-dialog-close closes it.
    this.document.addEventListener(
      'click',
      (event) => {
        const closer = (event.target as HTMLElement | null)?.closest(CLOSERS);
        const container = closer?.closest('mat-dialog-container');
        const ref = this.dialog.openDialogs.find((open) => open.id === container?.id);
        if (ref && this.guarded.has(ref) && this.isDirty(ref)) {
          event.preventDefault();
          event.stopImmediatePropagation();
          void this.ask(ref);
        }
      },
      true,
    );
    this.document.defaultView?.addEventListener('beforeunload', (event) => {
      if (this.pageIsDirty() || this.document.querySelector(`mat-dialog-container ${DIRTY}`)) {
        event.preventDefault();
      }
    });
  }

  /**
   * Whether the page (outside dialogs) has a changed form. The DOM shows the state of the last rendering: a form
   * marked pristine just before a navigation (saved, sent) is rendered first.
   */
  pageIsDirty(): boolean {
    this.app.tick();
    return Array.from(this.document.querySelectorAll(PAGE_DIRTY)).some(
      (form) => !form.closest('mat-dialog-container, .cdk-overlay-container'),
    );
  }

  /** The open question, shared by the guards of a page and its parent route (e.g. the settings tabs). */
  private question: Promise<boolean> | null = null;

  /** Asks whether to discard the changes; true when the user discards them. */
  discard(): Promise<boolean> {
    this.question ??= confirm(this.dialog, {
      titleKey: 'unsavedChanges.title',
      messageKey: 'unsavedChanges.message',
      confirmKey: 'unsavedChanges.discard',
      cancelKey: 'unsavedChanges.keepEditing',
    }).finally(() => (this.question = null));
    return this.question;
  }

  private readonly guarded = new WeakSet<MatDialogRef<unknown>>();

  private guard(ref: MatDialogRef<unknown>): void {
    this.guarded.add(ref);
    if (ref.disableClose) {
      // The dialog decides itself when Esc or a click beside it may close it.
      return;
    }
    ref.disableClose = true;
    ref.backdropClick().subscribe(() => void this.ask(ref));
    ref
      .keydownEvents()
      .pipe(filter((event) => event.key === 'Escape'))
      .subscribe((event) => {
        event.preventDefault();
        void this.ask(ref);
      });
  }

  private isDirty(ref: MatDialogRef<unknown>): boolean {
    return this.document.getElementById(ref.id)?.querySelector(DIRTY) != null;
  }

  private async ask(ref: MatDialogRef<unknown>): Promise<void> {
    if (!this.isDirty(ref) || (await this.discard())) {
      ref.close();
    }
  }
}

/** Route guard: a page with a changed form asks before it is left (requirement 138). */
export const unsavedChangesGuard: CanDeactivateFn<unknown> = () => {
  const unsaved = inject(UnsavedChanges);
  return unsaved.pageIsDirty() ? unsaved.discard() : true;
};

/** Adds the guard to every route with a page, also the child routes. */
export function withUnsavedChangesGuard(routes: Routes): Routes {
  return routes.map((route): Route => ({
    ...route,
    ...(route.loadComponent || route.component
      ? { canDeactivate: [...(route.canDeactivate ?? []), unsavedChangesGuard] }
      : {}),
    ...(route.children ? { children: withUnsavedChangesGuard(route.children) } : {}),
  }));
}
