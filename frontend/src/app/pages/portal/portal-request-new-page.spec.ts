import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { signal } from '@angular/core';

import {
  Api,
  listPortalDispatches,
  listPortalLeases,
  listPortalOccupants,
  listPortalProperties,
  listPortalRequestTypes,
} from '../../api';
import { SessionService } from '../../core/auth/session.service';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { PortalRequestNewPage } from './portal-request-new-page';

describe('PortalRequestNewPage', () => {
  const api = {
    invoke: vi.fn((fn: unknown) => {
      if (fn === listPortalRequestTypes) {
        return Promise.resolve(['CO_RESIDENT', 'OTHER']);
      }
      if (fn === listPortalLeases) {
        return Promise.resolve([
          {
            id: 9,
            propertyName: 'Lindenhof',
            status: 'ACTIVE',
            units: [{ unitId: 1, name: 'WE 01' }],
          },
        ]);
      }
      if (fn === listPortalProperties || fn === listPortalOccupants) {
        return Promise.resolve([]);
      }
      if (fn === listPortalDispatches) {
        return Promise.resolve({
          items: [{ id: 14, subject: 'Wartung der Heizung', sentAt: '2026-12-01T09:00:00Z' }],
          page: 0,
          size: 100,
          totalItems: 1,
        });
      }
      return Promise.resolve(undefined);
    }),
  };

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [PortalRequestNewPage, translocoTesting()],
      providers: [
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
        provideRouter([]),
        { provide: Api, useValue: api },
        {
          provide: SessionService,
          useValue: { portalRole: signal('TENANT'), kind: signal('portal') },
        },
        { provide: SaveFeedback, useValue: { saved: vi.fn(), failed: vi.fn() } },
      ],
    }).compileComponents();
  });

  it('shows the form of the chosen kind', async () => {
    const fixture = TestBed.createComponent(PortalRequestNewPage);
    await fixture.whenStable();
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    element
      .querySelector<HTMLInputElement>('[data-testid="portal-request-type-CO_RESIDENT"] input')!
      .click();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(element.querySelector('[data-testid="request-co-first-name"]')).not.toBeNull();
  });

  async function open(url: string) {
    await TestBed.inject(Router).navigateByUrl(url);
    const fixture = TestBed.createComponent(PortalRequestNewPage);
    await fixture.whenStable();
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    const checked = () =>
      element.querySelector('mat-radio-button.mat-mdc-radio-checked')?.getAttribute('data-testid');
    const text = () =>
      element.querySelector<HTMLTextAreaElement>('[data-testid="portal-request-text"]')?.value;
    return { checked, text };
  }

  it('chooses "Other request" and names the dispatch of "Send a request" (decision 629)', async () => {
    const { checked, text } = await open('/?type=OTHER&about=14');

    expect(api.invoke).toHaveBeenCalledWith(listPortalDispatches, { page: 0, size: 100 });
    expect(checked()).toBe('portal-request-type-OTHER');
    expect(text()).toBe('Regarding “Wartung der Heizung” of 01/12/2026: ');
  });

  it('ignores an unknown dispatch', async () => {
    const { checked, text } = await open('/?type=OTHER&about=99');

    expect(checked()).toBe('portal-request-type-OTHER');
    expect(text()).toBe('');
  });

  it('chooses no type the user may not send', async () => {
    const { checked } = await open('/?type=SUBLEASE');

    expect(checked()).toBeUndefined();
  });
});
