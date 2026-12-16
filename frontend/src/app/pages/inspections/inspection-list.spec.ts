import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MatDialog } from '@angular/material/dialog';
import { provideRouter } from '@angular/router';

import { Api, getInspectionCatalogue, listInspections, listUsers } from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { InspectionList } from './inspection-list';

describe('InspectionList filters (requirement 221)', () => {
  async function render() {
    const api = {
      invoke: vi.fn((fn: unknown) => {
        switch (fn) {
          case getInspectionCatalogue:
            return Promise.resolve([{ key: 'ELEVATOR' }]);
          case listUsers:
            return Promise.resolve([{ id: 5, displayName: 'Mia Manager', active: true }]);
          case listInspections:
            return Promise.resolve({ items: [], page: 0, size: 20, totalItems: 0 });
          default:
            return Promise.resolve({ items: [] });
        }
      }),
    };
    await TestBed.configureTestingModule({
      imports: [InspectionList, translocoTesting()],
      providers: [
        provideRouter([]),
        { provide: Api, useValue: api },
        { provide: MatDialog, useValue: { open: vi.fn() } },
        { provide: SaveFeedback, useValue: { saved: vi.fn(), failed: vi.fn() } },
        {
          provide: CurrentUserService,
          useValue: {
            userId: () => 9,
            canEditMasterData: () => false,
            canEditTasks: () => false,
            canDoSiteInspections: () => false,
            canWriteLetters: () => false,
          },
        },
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(InspectionList);
    await fixture.whenStable();
    return { api, fixture, element: fixture.nativeElement as HTMLElement };
  }

  it('offers the catalogue kinds, maintenance and own inspections', async () => {
    const { fixture, element } = await render();
    expect(element.querySelector('[data-testid="inspection-kind-filter"]')).not.toBeNull();
    const page = fixture.componentInstance as unknown as {
      kindOptions(): { value: string; label: string }[];
      responsibleOptions(): { value: string; label: string }[];
    };
    expect(page.kindOptions().map((o) => o.value)).toEqual(['ELEVATOR', 'MAINTENANCE', 'OWN']);
    expect(page.kindOptions()[2].label).toBe('Own inspection');
    // Users only: an inspection is never "unassigned" by a filter (decision 635).
    expect(page.responsibleOptions()).toEqual([
      { value: 'me', label: 'Me' },
      { value: '5', label: 'Mia Manager' },
    ]);
  });

  it('sends kind and responsible user, "me" as the signed-in user', async () => {
    const { api, fixture } = await render();
    const inspections = (
      fixture.componentInstance as unknown as {
        inspections: { setFilter(name: string, values: string[]): void };
      }
    ).inspections;

    inspections.setFilter('kind', ['OWN']);
    inspections.setFilter('responsibleUserId', ['me']);
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenLastCalledWith(
      listInspections,
      expect.objectContaining({ kind: 'OWN', responsibleUserId: 9 }),
    );
  });
});
