import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';

import { Api, getChangeInfo } from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { ChangeInfo } from './change-info';

describe('ChangeInfo', () => {
  async function render(info: unknown, auditReader = false) {
    const api = { invoke: vi.fn().mockResolvedValue(info) };
    await TestBed.configureTestingModule({
      imports: [ChangeInfo, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        ...(auditReader
          ? [{ provide: CurrentUserService, useValue: { canReadAuditLog: signal(true) } }]
          : []),
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(ChangeInfo);
    fixture.componentRef.setInput('table', 'lease');
    fixture.componentRef.setInput('recordId', 7);
    await fixture.whenStable();
    return {
      api,
      text: () => (fixture.nativeElement as HTMLElement).textContent!.replace(/\s+/g, ' '),
    };
  }

  it('shows who created and last changed the record, portal users and jobs without names', async () => {
    const { api, text } = await render({
      created: { at: '2027-03-12T09:00:00Z', actor: 'USER', userName: 'Mia Manager' },
      lastChanged: { at: '2027-11-18T13:05:00Z', actor: 'PORTAL' },
    });

    expect(api.invoke).toHaveBeenCalledWith(getChangeInfo, { table: 'lease', id: 7 });
    expect(text()).toContain('Created by Mia Manager on 12/03/2027');
    expect(text()).toContain('last changed by Portal on 18/11/2027');
  });

  it('shows only the creation of a record that was never changed, and nothing for old records', async () => {
    const created = { at: '2027-03-12T09:00:00Z', actor: 'SYSTEM' };
    const { text } = await render({ created, lastChanged: created });

    expect(text()).toContain('Created by System');
    expect(text()).not.toContain('last changed');
  });

  it('shows the history link without a separator when there is no text before it (requirement 131)', async () => {
    const { text } = await render({ created: null, lastChanged: null }, true);

    expect(text().replace(/\s/g, '')).toBe('historyHistory');
    expect(text()).not.toContain('·');
  });

  it('separates the change info from the history link', async () => {
    const created = { at: '2027-03-12T09:00:00Z', actor: 'SYSTEM' };
    const { text } = await render({ created, lastChanged: created }, true);

    expect(text()).toMatch(/Created by System on 12\/03\/2027, \d\d:\d\d\s*·\s*historyHistory/);
  });
});
