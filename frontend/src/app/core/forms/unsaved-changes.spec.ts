import { readFileSync, readdirSync } from 'node:fs';
import { join } from 'node:path';

import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { FormControl, FormGroup, ReactiveFormsModule } from '@angular/forms';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MatDialog, MatDialogModule } from '@angular/material/dialog';
import { Routes } from '@angular/router';

import { translocoTesting } from '../../../testing/transloco-testing';
import { UnsavedChanges, unsavedChangesGuard, withUnsavedChangesGuard } from './unsaved-changes';

@Component({
  imports: [ReactiveFormsModule, MatDialogModule],
  template: `<form [formGroup]="form">
      <input formControlName="name" />
    </form>
    <button type="button" mat-dialog-close class="cancel">Cancel</button>`,
})
class FormDialog {
  readonly form = new FormGroup({ name: new FormControl('') });
}

describe('UnsavedChanges (requirement 138)', () => {
  function setup() {
    TestBed.configureTestingModule({
      imports: [translocoTesting()],
      providers: [{ provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } }],
    });
    const unsaved = TestBed.inject(UnsavedChanges);
    unsaved.start();
    return { unsaved, dialog: TestBed.inject(MatDialog) };
  }

  it('closes an unchanged dialog with Cancel at once', async () => {
    const { dialog } = setup();
    const ref = dialog.open(FormDialog);
    await new Promise((resolve) => setTimeout(resolve));
    (document.querySelector('.cancel') as HTMLElement).click();
    await new Promise((resolve) => setTimeout(resolve));
    expect(dialog.openDialogs).not.toContain(ref);
  });

  it('asks before a changed dialog is closed with Cancel, and keeps it open', async () => {
    const { dialog } = setup();
    const ref = dialog.open(FormDialog);
    await new Promise((resolve) => setTimeout(resolve));
    ref.componentInstance.form.controls.name.setValue('Lindenhof');
    ref.componentInstance.form.markAsDirty();
    TestBed.tick();
    (document.querySelector('.cancel') as HTMLElement).click();
    await new Promise((resolve) => setTimeout(resolve));
    expect(dialog.openDialogs).toContain(ref);
    expect(document.body.textContent).toContain('Discard changes?');
  });

  it('asks once when the guards of a page and its parent route ask together', async () => {
    // Leaving a settings tab runs the guard of the tab and of the settings shell in parallel (requirement 225).
    const { unsaved, dialog } = setup();
    const first = unsaved.discard();
    const second = unsaved.discard();
    await new Promise((resolve) => setTimeout(resolve));
    expect(second).toBe(first);
    expect(dialog.openDialogs.length).toBe(1);
    dialog.closeAll();
    await new Promise((resolve) => setTimeout(resolve));
    await first;
    // A later question opens its own dialog again.
    void unsaved.discard();
    await new Promise((resolve) => setTimeout(resolve));
    expect(dialog.openDialogs.length).toBe(1);
    dialog.closeAll();
  });

  it('guards every page route, also child routes', () => {
    const routes: Routes = [
      { path: 'a', loadComponent: () => Promise.resolve(FormDialog) },
      { path: 'b', children: [{ path: 'c', component: FormDialog }] },
      { path: '', redirectTo: 'a', pathMatch: 'full' },
    ];
    const guarded = withUnsavedChangesGuard(routes);
    expect(guarded[0].canDeactivate).toEqual([unsavedChangesGuard]);
    expect(guarded[1].canDeactivate).toBeUndefined();
    expect(guarded[1].children?.[0].canDeactivate).toEqual([unsavedChangesGuard]);
    expect(guarded[2].canDeactivate).toBeUndefined();
  });

  it('counts only editing forms of a page', () => {
    const { unsaved } = setup();
    document.body.insertAdjacentHTML(
      'beforeend',
      '<form class="ng-dirty" data-unsaved-ignore id="search"></form>',
    );
    expect(unsaved.pageIsDirty()).toBe(false);
    document.body.insertAdjacentHTML(
      'beforeend',
      '<form class="ng-dirty" data-unsaved id="edit"></form>',
    );
    expect(unsaved.pageIsDirty()).toBe(true);
    document.getElementById('search')?.remove();
    document.getElementById('edit')?.remove();
  });
});

describe('dialogs with a form (requirement 138)', () => {
  const ROOT = 'src/app';
  /** Components that are dialogs (they inject MatDialogRef) with a form, template files included. */
  const dialogs = readdirSync(ROOT, { recursive: true, encoding: 'utf8' })
    .filter((file) => file.endsWith('.ts') && !file.endsWith('.spec.ts'))
    .map((file) => {
      const html = join(ROOT, file.replace(/\.ts$/, '.html'));
      let text = readFileSync(join(ROOT, file), 'utf8');
      try {
        text += readFileSync(html, 'utf8');
      } catch {
        // Inline template only.
      }
      return { file, text };
    })
    .filter(({ text }) => /MatDialogRef/.test(text) && /<form\b/.test(text));

  it('close with "Cancel" through mat-dialog-close, so the guard asks before input is lost', () => {
    // The guard catches clicks on mat-dialog-close and matDialogClose only; a cancel button that calls
    // dialogRef.close() itself would close a changed form without asking.
    const exceptions: Readonly<Record<string, string>> = {};
    const offenders = dialogs
      .filter(({ file }) => !(file in exceptions))
      .flatMap(({ file, text }) =>
        Array.from(text.matchAll(/<button\b([^>]*)>([\s\S]*?)<\/button>/g))
          .filter((button) => /t\(\s*'(?:[\w.]*\.)?cancel'\s*\)/.test(button[2]))
          .filter(
            (button) =>
              !/mat-dialog-close|matDialogClose/.test(button[1]) || /\(click\)/.test(button[1]),
          )
          .map(() => file),
      );
    expect(dialogs.length).toBeGreaterThan(50);
    expect(offenders).toEqual([]);
  });
});
