import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { provideRouter } from '@angular/router';

import { Api, BackupStatusResponse } from '../../api';
import { translocoTesting } from '../../../testing/transloco-testing';
import { BackupStatusPage, ago, formatBytes } from './backup-status-page';

const healthy: BackupStatusResponse = {
  monitored: true,
  level: 'GREEN',
  version: '2026.12.0-alpha.1',
  statusUpdatedAt: '2026-12-03T13:55:00Z',
  target: 's3',
  retentionFull: 4,
  oldestRestorePoint: '2026-11-05T01:03:00Z',
  fullBackup: { at: '2026-11-29T01:04:00Z', sizeBytes: 52428800, durationSeconds: 42, ok: true },
  diffBackup: { at: '2026-12-03T01:02:00Z', sizeBytes: 1048576, durationSeconds: 7, ok: true },
  walArchivedAt: '2026-12-03T13:54:30Z',
  restoreTest: {
    at: '2026-12-01T03:10:00Z',
    ok: true,
    checks: [
      { name: 'restore', ok: true },
      { name: 'documents', ok: true },
    ],
  },
  nextRestoreTest: '2027-01-03',
  documents: { lastCopyAt: '2026-12-03T13:50:00Z', files: 318, ok: true },
  disk: { totalBytes: 107374182400, freeBytes: 64424509440, usedPercent: 40 },
  problems: [],
};

async function render(status: BackupStatusResponse): Promise<HTMLElement> {
  TestBed.configureTestingModule({
    imports: [translocoTesting()],
    providers: [
      provideRouter([]),
      { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      { provide: Api, useValue: { invoke: vi.fn(() => Promise.resolve(status)) } },
    ],
  });
  const fixture = TestBed.createComponent(BackupStatusPage);
  await fixture.whenStable();
  fixture.detectChanges();
  return fixture.nativeElement as HTMLElement;
}

describe('backup status page', () => {
  it('formats sizes and ages', () => {
    expect(formatBytes(52428800, 'en')).toBe('50 MB');
    expect(formatBytes(1536, 'de')).toBe('1,5 KB');
    expect(formatBytes(null, 'en')).toBe('–');
    const now = new Date('2026-12-03T14:00:00Z');
    expect(ago('2026-12-03T13:58:00Z', now)).toEqual({ key: 'backup.ago.minutes', count: 2 });
    expect(ago('2026-12-03T09:00:00Z', now)).toEqual({ key: 'backup.ago.hours', count: 5 });
    expect(ago('2026-11-29T14:00:00Z', now)).toEqual({ key: 'backup.ago.days', count: 4 });
    expect(ago('2026-12-03T13:59:00Z', now)).toEqual({ key: 'backup.ago.minute', count: 1 });
    expect(ago(undefined, now)).toBeNull();
  });

  it('shows green, the backups, the restore test, the storage and the version', async () => {
    const element = await render(healthy);
    expect(element.querySelector('[data-testid="backup-level"]')?.getAttribute('data-level')).toBe(
      'GREEN',
    );
    expect(element.textContent).toContain('Your data is backed up.');
    expect(element.querySelector('[data-testid="backup-card-database"]')?.textContent).toContain(
      '50 MB',
    );
    expect(
      element.querySelector('[data-testid="backup-card-restore-test"]')?.textContent,
    ).toContain('2 of 2 checks passed');
    expect(element.querySelector('[data-testid="backup-card-storage"]')?.textContent).toContain(
      'S3 storage',
    );
    expect(element.querySelector('[data-testid="backup-version"]')?.textContent).toContain(
      '2026.12.0-alpha.1',
    );
    expect(element.querySelector('[data-testid="backup-problems"]')).toBeNull();
  });

  it('links the device setup only in TLS mode lan (requirement 119)', async () => {
    const fetchSpy = vi
      .spyOn(globalThis, 'fetch')
      .mockResolvedValue(
        new Response(null, { headers: { 'Content-Type': 'application/x-x509-ca-cert' } }),
      );
    try {
      const element = await render(healthy);
      const link = element.querySelector('[data-testid="device-setup-link"]');
      expect(link?.getAttribute('href')).toBe('/device-setup');
      expect(element.querySelector('[data-testid="backup-card-devices"]')?.textContent).toContain(
        'Phones and tablets',
      );
    } finally {
      fetchSpy.mockRestore();
    }
  });

  it('shows no device setup in the other modes', async () => {
    const fetchSpy = vi
      .spyOn(globalThis, 'fetch')
      .mockResolvedValue(new Response(null, { status: 404 }));
    try {
      const element = await render(healthy);
      expect(element.querySelector('[data-testid="backup-card-devices"]')).toBeNull();
    } finally {
      fetchSpy.mockRestore();
    }
  });

  it('lists the problems with what to do', async () => {
    const element = await render({
      ...healthy,
      level: 'RED',
      target: 'none',
      problems: [{ code: 'NO_TARGET', level: 'RED', since: '2026-12-01T08:00:00Z' }],
    });
    expect(element.querySelector('[data-testid="backup-level"]')?.getAttribute('data-level')).toBe(
      'RED',
    );
    const problem = element.querySelector('[data-testid="backup-problem-NO_TARGET"]');
    expect(problem?.textContent).toContain('No backup target configured');
    expect(problem?.textContent).toContain('Set a backup target');
  });

  it('says that the development environment has no backup', async () => {
    const element = await render({
      monitored: false,
      level: 'GREEN',
      version: '0.0.0-dev+abc',
      problems: [],
    });
    expect(element.querySelector('[data-testid="backup-development"]')?.textContent).toContain(
      'No backup in the development environment',
    );
    expect(element.querySelector('[data-testid="backup-level"]')).toBeNull();
  });
});
