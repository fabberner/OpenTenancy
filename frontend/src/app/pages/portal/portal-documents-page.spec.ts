import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { provideRouter } from '@angular/router';

import { Api, listPortalDispatches, listPortalDocuments } from '../../api';
import { SessionService } from '../../core/auth/session.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { TaskBadgeService } from '../tasks/task-badge.service';
import { PortalDocumentsPage } from './portal-documents-page';

describe('PortalDocumentsPage', () => {
  it('leads from an opened dispatch to a request about it (requirement 092, decision 629)', async () => {
    const api = {
      invoke: vi.fn((fn: unknown) => {
        if (fn === listPortalDispatches) {
          return Promise.resolve({
            items: [
              {
                id: 14,
                subject: 'Wartung der Heizung',
                sentAt: '2026-12-01T09:00:00Z',
                tags: [],
                documents: [{ documentId: 3, fileName: 'Termine.pdf' }],
              },
            ],
            page: 0,
            size: 10,
            totalItems: 1,
          });
        }
        if (fn === listPortalDocuments) {
          return Promise.resolve({ items: [], page: 0, size: 20, totalItems: 0 });
        }
        return Promise.resolve(undefined);
      }),
    };
    await TestBed.configureTestingModule({
      imports: [PortalDocumentsPage, translocoTesting()],
      providers: [
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
        provideRouter([]),
        { provide: Api, useValue: api },
        {
          provide: SessionService,
          useValue: { portalRole: signal('TENANT'), kind: signal('portal') },
        },
        { provide: TaskBadgeService, useValue: { refresh: vi.fn() } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(PortalDocumentsPage);
    await fixture.whenStable();
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;

    const link = element.querySelector('[data-testid="portal-dispatch-request-14"]');
    expect(link?.textContent?.trim()).toBe('Send a request');
    expect(link?.getAttribute('href')).toBe('/portal/requests/new?type=OTHER&about=14');
    expect(link?.parentElement?.textContent).toContain('Questions about it?');
  });
});
