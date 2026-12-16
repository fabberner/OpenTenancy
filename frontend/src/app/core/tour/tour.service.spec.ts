import { TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';

import { Api, setPortalTour, setTour } from '../../api';
import { translocoTesting } from '../../../testing/transloco-testing';
import { TourOfferDialog } from './tour-offer-dialog';
import { TOUR_SWITCH_KEY, TourService } from './tour.service';

describe('TourService', () => {
  const dialog = { open: vi.fn() };
  let api: { invoke: ReturnType<typeof vi.fn> };
  let tour: TourService;

  beforeEach(async () => {
    localStorage.clear();
    sessionStorage.clear();
    dialog.open.mockReset();
    api = { invoke: vi.fn(() => Promise.resolve()) };
    await TestBed.configureTestingModule({
      imports: [translocoTesting()],
      providers: [
        provideRouter([]),
        { provide: Api, useValue: api },
        { provide: MatDialog, useValue: dialog },
      ],
    }).compileComponents();
    tour = TestBed.inject(TourService);
  });

  afterEach(() => {
    localStorage.clear();
    sessionStorage.clear();
  });

  const choose = (choice: string | undefined) =>
    dialog.open.mockReturnValue({ afterClosed: () => of(choice) });

  it('offers a new tour once per session and remembers "not now" on the server', async () => {
    choose('later');
    await tour.offer('staff', 'NEW');

    expect(dialog.open).toHaveBeenCalledWith(TourOfferDialog, expect.anything());
    expect(api.invoke).toHaveBeenCalledWith(setTour, { body: { state: 'POSTPONED' } });

    // A reload in the same session does not ask again.
    dialog.open.mockClear();
    await tour.offer('staff', 'POSTPONED');
    expect(dialog.open).not.toHaveBeenCalled();
  });

  it('marks "don\'t show again" as seen, for portal users with their own endpoint', async () => {
    choose('never');
    await tour.offer('portal', 'POSTPONED');
    expect(api.invoke).toHaveBeenCalledWith(setPortalTour, { body: { state: 'SEEN' } });
  });

  it('closing the dialog without a choice counts as "not now"', async () => {
    choose(undefined);
    await tour.offer('staff', 'NEW');
    expect(api.invoke).toHaveBeenCalledWith(setTour, { body: { state: 'POSTPONED' } });
  });

  it('does not offer a seen tour, an unknown state or in test runs', async () => {
    await tour.offer('staff', 'SEEN');
    await tour.offer('staff', null);
    localStorage.setItem(TOUR_SWITCH_KEY, 'off');
    await tour.offer('staff', 'NEW');
    expect(dialog.open).not.toHaveBeenCalled();
    expect(api.invoke).not.toHaveBeenCalled();
  });
});
