import { HttpErrorResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MatDialog } from '@angular/material/dialog';
import { provideRouter } from '@angular/router';
import { IDBFactory } from 'fake-indexeddb';
import { of } from 'rxjs';

import {
  Api,
  SiteInspectionResponse,
  completeSiteInspection,
  getProperty,
  getSiteInspection,
  listUnits,
  takeOverSiteInspection,
} from '../../api';
import { translocoTesting } from '../../../testing/transloco-testing';
import { deviceId } from './device';
import { OfflineStore, fromServer } from './offline-store';
import { SiteInspectionPage } from './site-inspection-page';
import { SyncApi } from './site-inspection-sync';
import { SITE_INSPECTION_STORE } from './site-inspections';

function response(device: string): SiteInspectionResponse {
  return {
    id: 7,
    propertyId: 3,
    propertyName: 'Lindenhof',
    templateName: 'Allgemeine Objektbegehung',
    language: 'de',
    buildingIds: [],
    status: 'IN_PROGRESS',
    deviceId: device,
    deviceName: 'iPad',
    deviceUserName: 'Max Muster',
    deviceSince: '2026-12-07T08:00:00Z',
    createdAt: '2026-12-07T08:00:00Z',
    defects: 0,
    answered: 0,
    itemCount: 3,
    version: 0,
    items: [
      {
        clientId: 'a',
        position: 0,
        section: 'Treppenhaus',
        text: 'Treppen',
        extra: false,
        photos: [],
      },
      {
        clientId: 'b',
        position: 1,
        section: 'Treppenhaus',
        text: 'Licht',
        extra: false,
        photos: [],
      },
      {
        clientId: 'c',
        position: 2,
        section: 'Keller',
        text: 'Feuchtigkeit',
        extra: false,
        photos: [],
      },
    ],
  } as SiteInspectionResponse;
}

describe('site inspection page (requirement 179)', () => {
  let store: OfflineStore;
  let sync: SyncApi & { saveItem: ReturnType<typeof vi.fn> };
  let api: { invoke: ReturnType<typeof vi.fn> };

  async function render(dialogResult?: unknown) {
    TestBed.configureTestingModule({
      imports: [SiteInspectionPage, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        provideRouter([]),
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
        { provide: SITE_INSPECTION_STORE, useValue: store },
      ],
    });
    TestBed.overrideProvider(MatDialog, {
      useValue: { open: () => ({ afterClosed: () => of(dialogResult) }) },
    });
    const fixture = TestBed.createComponent(SiteInspectionPage);
    fixture.componentInstance.store = store;
    fixture.componentInstance.sync = sync;
    fixture.componentRef.setInput('id', 7);
    fixture.detectChanges();
    await fixture.componentInstance.ngOnInit();
    await fixture.whenStable();
    fixture.detectChanges();
    return { fixture, element: fixture.nativeElement as HTMLElement };
  }

  async function settle(fixture: { whenStable(): Promise<unknown>; detectChanges(): void }) {
    for (let i = 0; i < 5; i++) {
      await new Promise((resolve) => setTimeout(resolve, 0));
      await fixture.whenStable();
    }
    fixture.detectChanges();
  }

  beforeEach(() => {
    store = new OfflineStore(new IDBFactory());
    sync = {
      saveItem: vi.fn(async () => undefined),
      deleteItem: vi.fn(async () => undefined),
      uploadPhoto: vi.fn(async () => 1),
      deletePhoto: vi.fn(async () => undefined),
    };
    api = {
      invoke: vi.fn(async (fn: unknown) => {
        if (fn === getSiteInspection) return response('tablet');
        if (fn === getProperty) return { id: 3, buildings: [{ id: 1, name: 'Haus A' }] };
        if (fn === listUnits) return [];
        if (fn === takeOverSiteInspection) return response(deviceId());
        if (fn === completeSiteInspection)
          return { ...response(deviceId()), status: 'COMPLETED', ticketIds: [5] };
        return undefined;
      }),
    };
  });

  it('shows one section at a time and stores a result on the device before sending it', async () => {
    await store.put(fromServer(response(deviceId()), deviceId()));
    const { fixture, element } = await render();
    expect(element.querySelector('[data-testid="site-inspection-section"]')!.textContent).toContain(
      'Treppenhaus',
    );
    expect(element.querySelectorAll('[data-testid="site-inspection-item"]')).toHaveLength(2);

    element
      .querySelector<HTMLButtonElement>('[data-testid="site-inspection-result-DEFECT"]')!
      .click();
    await vi.waitFor(async () => expect((await store.get(7))!.items[0].result).toBe('DEFECT'));
    // Sent after the real delay of 0.8 seconds: with fake timers Angular itself would wait for ever.
    await vi.waitFor(
      () =>
        expect(sync.saveItem).toHaveBeenCalledWith(
          7,
          'a',
          deviceId(),
          expect.objectContaining({ result: 'DEFECT' }),
        ),
      { timeout: 3000 },
    );

    element.querySelector<HTMLButtonElement>('[data-testid="site-inspection-next"]')!.click();
    fixture.detectChanges();
    expect(element.querySelector('[data-testid="site-inspection-section"]')!.textContent).toContain(
      'Keller',
    );
  });

  it('shows "Offline – saved on this device" with the waiting photos when sending fails', async () => {
    const local = fromServer(response(deviceId()), deviceId());
    local.items[0].photos.push({ clientId: 'p', uploaded: false });
    local.pending['a'] = 1;
    await store.put(local);
    await store.putPhoto({
      clientId: 'p',
      inspectionId: 7,
      itemClientId: 'a',
      blob: new Blob(['x']),
    });
    sync.saveItem = vi.fn(async () => {
      throw new HttpErrorResponse({ status: 0 });
    });
    const { fixture, element } = await render();
    await settle(fixture);
    const banner = element.querySelector('[data-testid="site-inspection-offline"]')!;
    expect(banner.textContent).toContain('Offline – saved on this device');
    expect(banner.textContent).toContain('photos waiting: 1');
    expect(
      element.querySelector<HTMLButtonElement>('[data-testid="site-inspection-next"]'),
    ).not.toBeNull();
  });

  it('names the other device and takes the walk-through over after confirmation', async () => {
    const { fixture, element } = await render(true);
    const notice = element.querySelector('[data-testid="site-inspection-other-device"]')!;
    expect(notice.textContent).toContain('In progress on another device (iPad of Max Muster)');
    element.querySelector<HTMLButtonElement>('[data-testid="site-inspection-take-over"]')!.click();
    await settle(fixture);
    expect(api.invoke).toHaveBeenCalledWith(takeOverSiteInspection, {
      id: 7,
      body: { deviceId: deviceId(), deviceName: expect.any(String) },
    });
    expect((await store.get(7))!.deviceId).toBe(deviceId());
    // The local copy is written asynchronously; under load the page shows the walk-through a little later.
    await vi.waitFor(async () => {
      await settle(fixture);
      expect(element.querySelector('[data-testid="site-inspection-title"]')?.textContent).toContain(
        'Lindenhof',
      );
    });
  });

  it('completes with the decisions of the dialog and removes the walk-through from the device', async () => {
    const local = fromServer(response(deviceId()), deviceId());
    local.items[0].result = 'DEFECT';
    await store.put(local);
    const decision = { participants: 'Frau Kurz', defects: [{ clientId: 'a', action: 'TICKET' }] };
    const { fixture, element } = await render(decision);
    element.querySelector<HTMLButtonElement>('[data-testid="site-inspection-next"]')!.click();
    element.querySelector<HTMLButtonElement>('[data-testid="site-inspection-next"]')!.click();
    fixture.detectChanges();
    element.querySelector<HTMLButtonElement>('[data-testid="site-inspection-complete"]')!.click();
    await settle(fixture);
    await vi.waitFor(() =>
      expect(api.invoke).toHaveBeenCalledWith(completeSiteInspection, {
        id: 7,
        body: { deviceId: deviceId(), ...decision },
      }),
    );
    await vi.waitFor(async () => expect(await store.get(7)).toBeUndefined());
  });
});
