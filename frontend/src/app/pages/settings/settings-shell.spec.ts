import { pageOf, settingsTabs } from './settings-shell';

describe('SettingsShell (requirement 109)', () => {
  const admin = { administerUsers: true, seeInstallationStatus: true, readAuditLog: true };
  const clerk = { administerUsers: false, seeInstallationStatus: false, readAuditLog: false };

  it('shows an administrator all five tabs', () => {
    expect(settingsTabs(admin).map((t) => t.key)).toEqual([
      'organization',
      'users',
      'templates',
      'lists',
      'operation',
    ]);
  });

  it('hides the tabs whose pages a role may not see', () => {
    expect(settingsTabs(clerk).map((t) => t.key)).toEqual(['organization', 'templates', 'lists']);
    const auditOnly = settingsTabs({ ...clerk, readAuditLog: true });
    expect(auditOnly.find((t) => t.key === 'operation')?.pages.map((p) => p.path)).toEqual([
      '/settings/audit-log',
    ]);
  });

  it('finds the page of an address, also of detail pages, and keeps the old addresses', () => {
    const tabs = settingsTabs(admin);
    expect(pageOf(tabs, '/settings')?.testId).toBe('organization');
    expect(pageOf(tabs, '/settings/templates/LETTER/de')?.testId).toBe('document-templates');
    expect(pageOf(tabs, '/settings/process-templates/RELETTING?x=1')?.testId).toBe(
      'process-templates',
    );
    expect(pageOf(tabs, '/settings/cost-types')?.testId).toBe('cost-types');
    expect(pageOf(tabs, '/settings/unknown')).toBeUndefined();
  });
});
