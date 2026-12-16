import { signal } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { MatDialog } from '@angular/material/dialog';
import { MatSnackBar } from '@angular/material/snack-bar';
import { of } from 'rxjs';
import { MAT_DIALOG_DATA } from '@angular/material/dialog';
import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { Router, provideRouter } from '@angular/router';

import {
  Api,
  AuditEntryResponse,
  getRecordHistory,
  listAuditLog,
  listAuditLogTables,
  listUsers,
  undoAuditEntry,
} from '../../api';
import { translocoTesting } from '../../../testing/transloco-testing';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { AuditEntry } from './audit-entry';
import { AuditLogPage } from './audit-log-page';
import { fieldLabel, formatAuditValue, humanize, visibleChanges } from './audit-format';
import { HistoryPanel } from './history-panel';

const entry: AuditEntryResponse = {
  id: 1,
  occurredAt: '2026-11-19T09:05:00Z',
  userId: 3,
  userName: 'Mia Manager',
  action: 'UPDATE',
  table: 'contact',
  recordId: 42,
  changes: [
    { field: 'last_name', oldValue: 'Schulz', newValue: 'Schulze' },
    { field: 'id_card_number', oldValue: { masked: 'MASK' }, newValue: { masked: 'MASK' } },
  ],
  undoableFields: ['last_name'],
};

describe('audit log', () => {
  const t = (key: string, params?: Record<string, unknown>) =>
    key === 'audit.length' ? `(${String(params?.['length'])} characters)` : key;

  it('formats plain and masked values', () => {
    expect(formatAuditValue('Schulz', t)).toBe('Schulz');
    expect(formatAuditValue(null, t)).toBe('–');
    expect(formatAuditValue({ masked: 'MASK' }, t)).toBe('audit.masked');
    expect(formatAuditValue({ masked: 'LAST4', last4: '2051' }, t)).toBe('…2051');
    expect(formatAuditValue({ masked: 'LENGTH', length: 120 }, t)).toBe('(120 characters)');
    expect(formatAuditValue(true, t)).toBe('audit.yes');
    expect(formatAuditValue(['ADMIN', 'CLERK'], t)).toBe('ADMIN, CLERK');
    expect(humanize('id_card_number')).toBe('Id card number');
  });

  it('shows labels, names of references, enums, money and dates as in the forms (requirement 124)', () => {
    const translate = (key: string, params?: Record<string, unknown>) =>
      ({
        'audit.fields.valid_from': 'Valid from',
        'audit.reference': `Contact ${String(params?.['id'])}`,
        'condominium.principles.HEAD': 'Head principle',
      })[key] ?? key;
    expect(fieldLabel('valid_from', translate)).toBe('Valid from');
    expect(fieldLabel('heating_meter_type', translate)).toBe('Heating meter type');
    expect(formatAuditValue(5, translate, { field: 'property_id', label: 'Ahornweg 5' })).toBe(
      'Ahornweg 5',
    );
    expect(formatAuditValue(27, translate, { field: 'owner_contact_id' })).toBe('Contact 27');
    expect(
      formatAuditValue('HEAD', translate, { table: 'community', field: 'voting_principle' }),
    ).toBe('Head principle');
    expect(formatAuditValue('HEAT_COST_ALLOCATOR', translate)).toBe('Heat cost allocator');
    expect(formatAuditValue(850, translate, { field: 'amount', language: 'de' })).toMatch(
      /^850,00\s€$/,
    );
    expect(formatAuditValue('2026-01-01', translate, { language: 'de' })).toBe('01.01.2026');
    expect(
      visibleChanges([
        { field: 'id', newValue: 1 },
        { field: 'name', newValue: 'x' },
      ]),
    ).toEqual([{ field: 'name', newValue: 'x' }]);
  });

  it('lists entries with old and new values and filters by object', async () => {
    const api = {
      invoke: vi.fn((fn: unknown) =>
        Promise.resolve(
          fn === listAuditLogTables
            ? ['contact', 'lease']
            : { items: [entry], page: 0, size: 20, totalItems: 1 },
        ),
      ),
    };
    await TestBed.configureTestingModule({
      imports: [AuditLogPage, translocoTesting()],
      providers: [
        provideRouter([]),
        { provide: Api, useValue: api },
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(AuditLogPage);
    await fixture.whenStable();
    const text = (fixture.nativeElement as HTMLElement).querySelector(
      '[data-testid="audit-entries"]',
    )!.textContent!;

    expect(text).toContain('Mia Manager');
    expect(text).toContain('changed');
    expect(text).toContain('Contact #42');
    expect(text).toContain('Last name');
    expect(text).toContain('Schulze');
    expect(text).toContain('(changed, hidden)');

    const page = fixture.componentInstance as unknown as {
      list: { setFilter(name: string, values: string[]): void };
    };
    page.list.setFilter('table', ['lease']);
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenLastCalledWith(
      listAuditLog,
      expect.objectContaining({ table: 'lease', page: 0 }),
    );
  });

  it('filters by user and finds an object by its ID, kept in the URL (requirement 221)', async () => {
    const api = {
      invoke: vi.fn((fn: unknown) =>
        Promise.resolve(
          fn === listAuditLogTables
            ? ['contact']
            : fn === listUsers
              ? [
                  { id: 3, displayName: 'Mia Manager', active: true },
                  { id: 4, displayName: 'Old Clerk', active: false },
                ]
              : { items: [entry], page: 0, size: 20, totalItems: 1 },
        ),
      ),
    };
    await TestBed.configureTestingModule({
      imports: [AuditLogPage, translocoTesting()],
      providers: [
        provideRouter([]),
        { provide: Api, useValue: api },
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(AuditLogPage);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    expect(element.querySelector('[data-testid="audit-user"]')).not.toBeNull();
    expect(element.querySelector('[data-testid="audit-avatar"]')).not.toBeNull();

    const page = fixture.componentInstance as unknown as {
      list: { setFilter(name: string, values: string[]): void; search(text: string): void };
      users: { options(): { value: string; label: string }[] };
    };
    expect(page.users.options()).toEqual([
      { value: '3', label: 'Mia Manager' },
      { value: '4', label: 'Old Clerk (deactivated)' },
    ]);
    page.list.setFilter('userId', ['3']);
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenLastCalledWith(
      listAuditLog,
      expect.objectContaining({ userId: 3, recordId: undefined }),
    );
    expect(TestBed.inject(Router).url).toContain('userId=3');

    page.list.search('42');
    await vi.waitFor(() =>
      expect(api.invoke).toHaveBeenLastCalledWith(
        listAuditLog,
        expect.objectContaining({ userId: 3, recordId: 42 }),
      ),
    );
    expect(api.invoke).not.toHaveBeenCalledWith(listAuditLog, expect.objectContaining({ q: '42' }));
  });

  it('shows the history of a record in a panel (requirement 123)', async () => {
    const api = { invoke: vi.fn().mockResolvedValue([entry]) };
    await TestBed.configureTestingModule({
      imports: [HistoryPanel, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: MAT_DIALOG_DATA, useValue: { table: 'contact', recordId: 42 } },
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(HistoryPanel);
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(getRecordHistory, { table: 'contact', id: 42 });
    const element = fixture.nativeElement as HTMLElement;
    expect(element.querySelector('mat-expansion-panel')).toBeNull();
    expect(element.querySelectorAll('ot-audit-entry')).toHaveLength(1);
  });

  it('undoes a change after a confirmation, for administrators only (requirement 124)', async () => {
    const api = { invoke: vi.fn().mockResolvedValue(undefined) };
    const dialog = { open: vi.fn(() => ({ afterClosed: () => of(true) })) };
    const canUndoAudit = signal(false);
    await TestBed.configureTestingModule({
      imports: [AuditEntry, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: MatDialog, useValue: dialog },
        { provide: SaveFeedback, useValue: { saved: vi.fn(), failed: vi.fn() } },
        { provide: CurrentUserService, useValue: { canUndoAudit } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(AuditEntry);
    fixture.componentRef.setInput('entry', entry);
    const undone = vi.fn();
    fixture.componentInstance.undone.subscribe(undone);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    expect(element.querySelector('[data-testid="audit-undo-1"]')).toBeNull();

    canUndoAudit.set(true);
    await fixture.whenStable();
    (element.querySelector('[data-testid="audit-undo-1"]') as HTMLButtonElement).click();
    await vi.waitFor(() => expect(undone).toHaveBeenCalled());

    const data = (dialog.open.mock.calls[0] as unknown[])[1] as {
      data: { messageParams: { fields: string; kept: string } };
    };
    expect(data.data.messageParams.fields).toContain('Schulz');
    expect(data.data.messageParams.kept).not.toBe('');
    expect(api.invoke).toHaveBeenCalledWith(undoAuditEntry, { id: 1 });
  });

  it('shows that an entry was undone, without an undo button (requirement 132)', async () => {
    await TestBed.configureTestingModule({
      imports: [AuditEntry, translocoTesting()],
      providers: [
        { provide: Api, useValue: { invoke: vi.fn() } },
        { provide: CurrentUserService, useValue: { canUndoAudit: signal(true) } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(AuditEntry);
    fixture.componentRef.setInput('entry', {
      ...entry,
      undoableFields: [],
      undoneAt: '2026-11-20T10:00:00Z',
      undoneByName: 'Alice Admin',
      undoneByEntryId: 7,
    });
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;

    expect(element.querySelector('[data-testid="audit-undone-1"]')?.textContent).toContain(
      'Undone by Alice Admin on 20/11/2026',
    );
    expect(element.querySelector('[data-testid="audit-undo-1"]')).toBeNull();
  });

  it('names the field changed again and points to the later change (requirement 132)', async () => {
    const problem = {
      status: 409,
      code: 'AUDIT_CHANGED_AGAIN',
      field: 'last_name',
      laterEntryId: 9,
    };
    const api = {
      invoke: vi.fn().mockRejectedValue(new HttpErrorResponse({ status: 409, error: problem })),
    };
    const snackBar = { open: vi.fn() };
    await TestBed.configureTestingModule({
      imports: [AuditEntry, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: MatDialog, useValue: { open: vi.fn(() => ({ afterClosed: () => of(true) })) } },
        { provide: MatSnackBar, useValue: snackBar },
        { provide: SaveFeedback, useValue: { saved: vi.fn(), failed: vi.fn() } },
        { provide: CurrentUserService, useValue: { canUndoAudit: signal(true) } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(AuditEntry);
    fixture.componentRef.setInput('entry', entry);
    const later = vi.fn();
    fixture.componentInstance.later.subscribe(later);
    await fixture.whenStable();

    (
      (fixture.nativeElement as HTMLElement).querySelector(
        '[data-testid="audit-undo-1"]',
      ) as HTMLButtonElement
    ).click();

    await vi.waitFor(() => expect(later).toHaveBeenCalledWith(9));
    expect(snackBar.open.mock.calls[0][0]).toContain('"Last name" was changed again later');
  });
});
