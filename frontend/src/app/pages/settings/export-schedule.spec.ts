import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MAT_DIALOG_DATA, MatDialog, MatDialogRef } from '@angular/material/dialog';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';

import { translocoTesting } from '../../../testing/transloco-testing';
import {
  Api,
  ExportScheduleResponse,
  getExportSchedule,
  runExportSchedule,
  updateExportSchedule,
} from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { DESKTOP } from '../../core/runtime-config';
import { ExportScheduleCard } from './export-schedule-card';
import { ExportScheduleDialog } from './export-schedule-dialog';

const OFF: ExportScheduleResponse = {
  enabled: false,
  frequency: 'WEEKLY',
  includeDocuments: true,
  keep: 4,
  passwordSet: false,
  passwordPossible: true,
  folder: 'READY',
  folderPath: '/mnt/cloud/export',
  // The API sends null for missing values; the generated type only knows undefined.
  nextRun: null as unknown as undefined,
  version: null as unknown as undefined,
};
const ON: ExportScheduleResponse = {
  ...OFF,
  enabled: true,
  passwordSet: true,
  nextRun: '2026-12-20T04:00:00Z',
  version: 3,
};

const providers = [
  provideRouter([]),
  { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
];

describe('ExportScheduleCard', () => {
  async function render(schedule: ExportScheduleResponse, desktop = false) {
    const api = {
      invoke: vi.fn((fn: unknown) => Promise.resolve(fn === getExportSchedule ? schedule : {})),
    };
    const dialog = { open: vi.fn(() => ({ afterClosed: () => of(true) })) };
    await TestBed.configureTestingModule({
      imports: [ExportScheduleCard, translocoTesting()],
      providers: [
        ...providers,
        { provide: Api, useValue: api },
        { provide: DESKTOP, useValue: desktop },
        { provide: MatDialog, useValue: dialog },
        { provide: SaveFeedback, useValue: { failed: vi.fn() } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(ExportScheduleCard);
    const started = vi.fn();
    fixture.componentInstance.started.subscribe(started);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    return { fixture, byTestId, api, dialog, started };
  }

  it('tells who sets the folder while there is none', async () => {
    const server = await render({ ...OFF, folder: 'NOT_SET', folderPath: undefined });
    expect(server.byTestId('export-schedule-no-folder')?.textContent).toContain(
      './setup.sh export-folder',
    );
    expect(server.byTestId('export-schedule-edit')).toBeNull();

    TestBed.resetTestingModule();
    const desktop = await render({ ...OFF, folder: 'NOT_SET', folderPath: undefined }, true);
    expect(desktop.byTestId('export-schedule-no-folder')?.textContent).toContain('menu of the app');
  });

  it('sets the export up in a dialog and shows the first run', async () => {
    const { fixture, byTestId, dialog, started } = await render(OFF);

    expect(byTestId('export-schedule')?.textContent).toContain('/mnt/cloud/export');
    expect(byTestId('export-schedule-run')).toBeNull();
    byTestId('export-schedule-edit')?.click();
    await fixture.whenStable();
    expect(dialog.open).toHaveBeenCalledWith(
      ExportScheduleDialog,
      expect.objectContaining({ data: OFF }),
    );
    expect(started).toHaveBeenCalled();
  });

  it('shows the settings and exports on request', async () => {
    const { fixture, byTestId, api, started } = await render(ON);

    const facts = byTestId('export-schedule-facts')?.textContent;
    expect(facts).toContain('on Sunday at 5:00');
    expect(facts).toContain('/mnt/cloud/export');
    expect(facts).toContain('Encrypted with a password');
    byTestId('export-schedule-run')?.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(runExportSchedule);
    expect(started).toHaveBeenCalled();
  });

  it('warns about a folder that cannot be reached', async () => {
    const { byTestId } = await render({ ...ON, folder: 'MISSING' });

    expect(byTestId('export-schedule-folder-problem')?.textContent).toContain(
      'The folder /mnt/cloud/export cannot be reached',
    );
    expect(byTestId('export-schedule-run')?.hasAttribute('disabled')).toBe(true);
  });
});

describe('ExportScheduleDialog', () => {
  async function render(data: ExportScheduleResponse) {
    const api = { invoke: vi.fn(() => Promise.resolve({})) };
    const close = vi.fn();
    await TestBed.configureTestingModule({
      imports: [ExportScheduleDialog, translocoTesting()],
      providers: [
        ...providers,
        { provide: Api, useValue: api },
        { provide: MAT_DIALOG_DATA, useValue: data },
        { provide: MatDialogRef, useValue: { close } },
        { provide: SaveFeedback, useValue: { saved: vi.fn(), failed: vi.fn() } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(ExportScheduleDialog);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    const type = (id: string, value: string) => {
      const input = byTestId(id) as HTMLInputElement;
      input.value = value;
      input.dispatchEvent(new Event('input'));
    };
    return { fixture, byTestId, type, api, close };
  }

  it('is switched on when it is set up for the first time and warns without a password', async () => {
    const { fixture, byTestId, type, api, close } = await render(OFF);

    expect(byTestId('export-schedule-unprotected')).not.toBeNull();
    type('export-schedule-password', 'Geheim-2026!');
    await fixture.whenStable();
    expect(byTestId('export-schedule-unprotected')).toBeNull();
    byTestId('export-schedule-save')?.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(updateExportSchedule, {
      body: {
        enabled: true,
        frequency: 'WEEKLY',
        includeDocuments: true,
        keep: 4,
        password: 'Geheim-2026!',
        removePassword: false,
        version: null,
      },
    });
    expect(close).toHaveBeenCalledWith(true);
  });

  it('refuses passwords ZIP programs read differently and a number of files out of range', async () => {
    const { fixture, byTestId, type, api } = await render(OFF);

    type('export-schedule-password', 'Schlüssel-2026');
    type('export-schedule-keep', '0');
    byTestId('export-schedule-save')?.click();
    await fixture.whenStable();
    expect(byTestId('export-schedule-password-error')?.textContent).toContain('without spaces');
    expect(api.invoke).not.toHaveBeenCalled();
  });

  it('keeps a stored password unless it is removed', async () => {
    const { fixture, byTestId, api } = await render(ON);

    expect(byTestId('export-schedule-unprotected')).toBeNull();
    byTestId('export-schedule-remove-password')?.querySelector('input')?.click();
    await fixture.whenStable();
    expect(byTestId('export-schedule-unprotected')).not.toBeNull();
    byTestId('export-schedule-save')?.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(updateExportSchedule, {
      body: expect.objectContaining({ password: undefined, removePassword: true, version: 3 }),
    });
  });
});
