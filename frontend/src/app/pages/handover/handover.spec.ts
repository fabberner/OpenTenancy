import { Type } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { Router, provideRouter } from '@angular/router';
import { of } from 'rxjs';

import {
  Api,
  HandoverResponse,
  completeHandoverProtocol,
  createHandoverProtocol,
  getHandoverProtocol,
  listHandoverProblems,
  listHandoverProtocols,
  saveHandoverProtocol,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { editable, forwardingAddressErrors, problemText, request } from './handover';
import { HandoverEditorPage } from './handover-editor-page';
import { HandoverSection } from './handover-section';
import { SignaturePad } from './signature-pad';

const draft: HandoverResponse = {
  id: 4,
  leaseId: 1,
  leaseReference: 'M-000001',
  propertyArchived: false,
  kind: 'MOVE_OUT',
  date: '2026-06-30',
  status: 'DRAFT',
  signedOnPaper: false,
  participants: [
    { contactId: 7, name: 'Mia Schulz', role: 'TENANT' },
    { name: 'Mia Manager', role: 'LANDLORD' },
  ],
  rooms: [
    {
      name: 'Küche',
      items: [
        { name: 'Wände', condition: 'NOT_CHECKED', photoIds: [] },
        { name: 'Boden', condition: 'NOT_CHECKED', photoIds: [] },
      ],
    },
  ],
  meters: [
    {
      meterId: 9,
      officialId: 'KW-1',
      place: 'WE 01',
      lastReadingValue: 10,
      lastReadingDate: '2024-12-31',
    },
  ],
  keys: [],
  version: 2,
};
const feedback = { saved: vi.fn(), failed: vi.fn() };

async function setup<T>(component: Type<T>, providers: unknown[]) {
  await TestBed.configureTestingModule({
    imports: [component, translocoTesting()],
    providers: [
      provideRouter([]),
      { provide: SaveFeedback, useValue: feedback },
      { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ...(providers as never[]),
    ],
  }).compileComponents();
  return TestBed.createComponent(component);
}

describe('handover helpers', () => {
  it('build the save request and leave out an incomplete forwarding address', () => {
    const p = editable(draft);
    p.meters[0].value = 20.5;
    p.rooms[0].items[1].condition = 'DEFECT';
    p.rooms[0].items[1].note = ' Kratzer ';
    p.forwardingAddress.street = 'Gartenstraße';
    expect(request(p)).toEqual({
      date: '2026-06-30',
      participants: [
        { contactId: 7, name: 'Mia Schulz', role: 'TENANT' },
        { name: 'Mia Manager', role: 'LANDLORD' },
      ],
      rooms: [
        {
          name: 'Küche',
          items: [
            { name: 'Wände', condition: 'NOT_CHECKED', photoIds: [] },
            { name: 'Boden', condition: 'DEFECT', note: 'Kratzer', photoIds: [] },
          ],
        },
      ],
      meters: [{ meterId: 9, value: 20.5 }],
      keys: [],
      version: 2,
    });

    Object.assign(p.forwardingAddress, { houseNumber: '5', zipCode: '04107', city: 'Leipzig' });
    expect(request(p).forwardingAddress).toMatchObject({ street: 'Gartenstraße', city: 'Leipzig' });
  });

  it('leaves out a forwarding address with format errors and names them', () => {
    const p = editable(draft);
    Object.assign(p.forwardingAddress, {
      street: 'Gartenstraße',
      houseNumber: 'fünf',
      zipCode: '4107',
      city: 'Leipzig',
    });

    expect(forwardingAddressErrors(p.forwardingAddress)).toEqual({
      houseNumber: 'validation.houseNumber',
      zipCode: 'validation.zipCode',
    });
    expect(request(p).forwardingAddress).toBeUndefined();

    Object.assign(p.forwardingAddress, { countryCode: 'AT', houseNumber: '5' });
    expect(forwardingAddressErrors(p.forwardingAddress)).toEqual({});
  });

  it('explain the problems', () => {
    expect(problemText({ code: 'MonotonicReading', meterId: 9 }, draft)).toEqual({
      key: 'handover.problems.meterConflict',
      params: { meter: 'KW-1', participant: '' },
    });
    expect(problemText({ code: 'NotSigned', participant: 'Mia Schulz' }, draft).key).toBe(
      'handover.problems.notSigned',
    );
  });
});

describe('HandoverEditorPage', () => {
  async function render(canEdit = true) {
    const dialog = { open: vi.fn(() => ({ afterClosed: () => of(true) })) };
    const api = {
      invoke: vi.fn((fn: unknown, params?: { body?: unknown }) => {
        switch (fn) {
          case getHandoverProtocol:
            return Promise.resolve(draft);
          case listHandoverProblems:
            return Promise.resolve([{ code: 'MeterMissing', meterId: 9 }]);
          case saveHandoverProtocol:
            return Promise.resolve({ ...draft, ...(params?.body as object), version: 3 });
          case completeHandoverProtocol:
            return Promise.resolve({ ...draft, status: 'COMPLETED', documentId: 30, version: 4 });
          default:
            return Promise.resolve({});
        }
      }),
    };
    const fixture = await setup(HandoverEditorPage, [
      { provide: Api, useValue: api },
      { provide: MatDialog, useValue: dialog },
      {
        provide: CurrentUserService,
        useValue: {
          canEditMasterData: () => canEdit,
          canWriteLetters: () => canEdit,
          canEditTasks: () => canEdit,
        },
      },
    ]);
    fixture.componentRef.setInput('id', '4');
    await fixture.whenStable();
    await fixture.whenStable();
    return { fixture, api, element: fixture.nativeElement as HTMLElement };
  }

  it('records a defect and a reading, saves and completes the protocol', async () => {
    const { fixture, api, element } = await render();

    expect(element.querySelector('[data-testid="handover-title"]')?.textContent).toContain(
      'Move-out protocol',
    );
    expect(element.querySelector('[data-testid="handover-problems"]')?.textContent).toContain(
      'Meter KW-1: reading or reason missing',
    );
    const page = fixture.componentInstance as unknown as {
      draft: () => ReturnType<typeof editable>;
      changed(): void;
    };
    page.draft().rooms[0].items[1].condition = 'DEFECT';
    page.draft().meters[0].value = 20;
    page.changed();
    fixture.detectChanges();

    element.querySelector<HTMLElement>('[data-testid="handover-save"]')!.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(saveHandoverProtocol, {
      id: 4,
      body: expect.objectContaining({ meters: [{ meterId: 9, value: 20 }], version: 2 }),
    });

    element.querySelector<HTMLElement>('[data-testid="handover-complete-paper"]')!.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(completeHandoverProtocol, {
      id: 4,
      body: { version: 3, withoutSignatures: true },
    });
    fixture.detectChanges();
    expect(element.querySelector('[data-testid="handover-status"]')?.textContent).toContain(
      'Completed',
    );
    expect(element.querySelector('[data-testid="handover-pdf"]')).not.toBeNull();
  });

  it('is read-only for readers', async () => {
    const { element } = await render(false);

    expect(element.querySelector('[data-testid="handover-save"]')).toBeNull();
    expect(element.querySelector('[data-testid="handover-problems"]')).toBeNull();
    expect(element.querySelector<HTMLInputElement>('[data-testid="meter-value-9"]')!.disabled).toBe(
      true,
    );
  });
});

describe('HandoverSection', () => {
  it('starts a move-out protocol and opens it', async () => {
    const api = {
      invoke: vi.fn((fn: unknown) =>
        Promise.resolve(
          fn === listHandoverProtocols
            ? [
                {
                  id: 2,
                  kind: 'MOVE_IN',
                  date: '2025-01-01',
                  status: 'COMPLETED',
                  defects: 1,
                  version: 0,
                },
              ]
            : { id: 5 },
        ),
      ),
    };
    const fixture = await setup(HandoverSection, [
      { provide: Api, useValue: api },
      { provide: MatDialog, useValue: { open: vi.fn() } },
    ]);
    const router = TestBed.inject(Router);
    const navigate = vi.spyOn(router, 'navigate').mockResolvedValue(true);
    fixture.componentRef.setInput('lease', { id: 1, endDate: '2026-06-30' });
    fixture.componentRef.setInput('canEdit', true);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;

    expect(element.querySelector('[data-testid="handover-2"]')?.textContent).toContain('1 defects');
    element.querySelector<HTMLElement>('[data-testid="handover-move-out"]')!.click();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(createHandoverProtocol, {
      leaseId: 1,
      body: { kind: 'MOVE_OUT' },
    });
    expect(navigate).toHaveBeenCalledWith(['/handover-protocols', 5]);
  });
});

describe('SignaturePad', () => {
  it('emits the drawing as PNG and clears it', async () => {
    const context = {
      beginPath: vi.fn(),
      moveTo: vi.fn(),
      lineTo: vi.fn(),
      stroke: vi.fn(),
      clearRect: vi.fn(),
      drawImage: vi.fn(),
    };
    vi.spyOn(HTMLCanvasElement.prototype, 'getContext').mockReturnValue(
      context as unknown as CanvasRenderingContext2D,
    );
    vi.spyOn(HTMLCanvasElement.prototype, 'toDataURL').mockReturnValue('data:image/png;base64,AA');
    const fixture = await setup(SignaturePad, []);
    const signed: (string | undefined)[] = [];
    fixture.componentInstance.signed.subscribe((value) => signed.push(value));
    await fixture.whenStable();
    const canvas = (fixture.nativeElement as HTMLElement).querySelector('canvas')!;

    canvas.dispatchEvent(new MouseEvent('pointerdown', { clientX: 10, clientY: 10 }));
    canvas.dispatchEvent(new MouseEvent('pointermove', { clientX: 30, clientY: 20 }));
    canvas.dispatchEvent(new MouseEvent('pointerup'));
    (fixture.nativeElement as HTMLElement)
      .querySelector<HTMLElement>('[data-testid="signature-clear"]')!
      .click();

    expect(context.lineTo).toHaveBeenCalled();
    expect(signed).toEqual(['data:image/png;base64,AA', undefined]);
  });
});
