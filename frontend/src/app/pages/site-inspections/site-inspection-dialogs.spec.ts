import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { provideRouter } from '@angular/router';
import { IDBFactory } from 'fake-indexeddb';

import {
  Api,
  ChecklistTemplateResponse,
  getProperty,
  listChecklistTemplates,
  listTickets,
  listUnits,
  startSiteInspection,
  updateChecklistTemplate,
} from '../../api';
import { translocoTesting } from '../../../testing/transloco-testing';
import { ChecklistDialog } from '../settings/checklist-dialog';
import { SiteInspectionCompleteDialog } from './site-inspection-complete-dialog';
import { OfflineStore } from './offline-store';
import { SiteInspectionStartDialog } from './site-inspection-start-dialog';
import { SITE_INSPECTION_STORE } from './site-inspections';

const TEMPLATE: ChecklistTemplateResponse = {
  id: 4,
  name: 'General site inspection',
  language: 'en',
  shipped: true,
  points: 2,
  version: 0,
  sections: [
    { title: 'Stairwell', points: [{ text: 'Stairs' }, { text: 'Light', hint: 'timer' }] },
  ],
};

function setup(component: unknown, data: unknown, invoke: (fn: unknown) => unknown) {
  const close = vi.fn();
  const api = { invoke: vi.fn(async (fn: unknown) => invoke(fn)) };
  TestBed.configureTestingModule({
    imports: [component as never, translocoTesting()],
    providers: [
      { provide: Api, useValue: api },
      { provide: MatDialogRef, useValue: { close } },
      { provide: MAT_DIALOG_DATA, useValue: data },
      { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      provideRouter([]),
      { provide: SITE_INSPECTION_STORE, useValue: new OfflineStore(new IDBFactory()) },
    ],
  });
  return { api, close };
}

describe('site inspection dialogs (requirement 179)', () => {
  it('starts with the shipped checklist of the UI language for the chosen buildings', async () => {
    const { api, close } = setup(
      SiteInspectionStartDialog,
      { propertyId: 3, inspectionId: 8 },
      (fn) => {
        if (fn === listChecklistTemplates) return [TEMPLATE];
        if (fn === getProperty) {
          return {
            id: 3,
            buildings: [
              { id: 1, name: 'Haus A' },
              { id: 2, name: 'Haus B' },
            ],
          };
        }
        if (fn === listUnits) return [];
        if (fn === startSiteInspection) {
          return {
            id: 9,
            propertyId: 3,
            propertyName: 'Lindenhof',
            templateName: 'x',
            buildingIds: [1],
            items: [],
          };
        }
        return undefined;
      },
    );
    const fixture = TestBed.createComponent(SiteInspectionStartDialog);
    await fixture.whenStable();
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    element
      .querySelector<HTMLInputElement>('[data-testid="site-inspection-building-2"] input')!
      .click();
    fixture.detectChanges();
    element.querySelector<HTMLButtonElement>('[data-testid="site-inspection-start"]')!.click();
    await vi.waitFor(() => expect(close).toHaveBeenCalledWith(9));
    expect(api.invoke).toHaveBeenCalledWith(startSiteInspection, {
      propertyId: 3,
      body: expect.objectContaining({ templateId: 4, buildingIds: [1], inspectionId: 8 }),
    });
  });

  it('returns a decision per defect and needs a ticket for "Add to ticket"', async () => {
    const { close } = setup(
      SiteInspectionCompleteDialog,
      {
        propertyId: 3,
        defects: [
          { clientId: 'a', text: 'Stairs', note: 'loose', place: 'Haus A', photos: 1 },
          { clientId: 'b', text: 'Light', place: '', photos: 0 },
        ],
      },
      (fn) =>
        fn === listTickets
          ? { items: [{ id: 5, reference: 'T-000005', title: 'Facade' }] }
          : undefined,
    );
    const fixture = TestBed.createComponent(SiteInspectionCompleteDialog);
    await fixture.whenStable();
    fixture.detectChanges();
    const dialog = fixture.componentInstance as unknown as {
      setAction(i: number, a: string): void;
      setTicket(i: number, t: number): void;
      valid(): boolean;
      done(): void;
    };
    dialog.setAction(1, 'ADD');
    expect(dialog.valid()).toBe(false);
    dialog.setTicket(1, 5);
    expect(dialog.valid()).toBe(true);
    dialog.done();
    expect(close).toHaveBeenCalledWith({
      participants: undefined,
      weather: undefined,
      defects: [
        { clientId: 'a', action: 'TICKET', ticketId: undefined },
        { clientId: 'b', action: 'ADD', ticketId: 5 },
      ],
    });
  });

  it('saves the changed points of a checklist', async () => {
    const { api, close } = setup(
      ChecklistDialog,
      { template: TEMPLATE, readOnly: false },
      () => TEMPLATE,
    );
    const fixture = TestBed.createComponent(ChecklistDialog);
    await fixture.whenStable();
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    element.querySelector<HTMLButtonElement>('[data-testid="checklist-add-point-0"]')!.click();
    fixture.detectChanges();
    await fixture.whenStable();
    const input = element.querySelector<HTMLInputElement>('[data-testid="checklist-point-0-2"]')!;
    input.value = 'Windows';
    input.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    element.querySelector<HTMLButtonElement>('[data-testid="checklist-save"]')!.click();
    await vi.waitFor(() => expect(close).toHaveBeenCalledWith(true));
    expect(api.invoke).toHaveBeenCalledWith(updateChecklistTemplate, {
      id: 4,
      body: {
        name: 'General site inspection',
        version: 0,
        sections: [
          {
            title: 'Stairwell',
            points: [
              { text: 'Stairs', hint: undefined },
              { text: 'Light', hint: 'timer' },
              { text: 'Windows', hint: undefined },
            ],
          },
        ],
      },
    });
  });
});
