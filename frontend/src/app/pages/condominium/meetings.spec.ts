import { Type } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import {
  Api,
  MeetingResponse,
  ResolutionResponse,
  applyResolution,
  closeMeeting,
  getMeeting,
  listBudgets,
  listCommunityStatements,
  listCostTypes,
  listResolutions,
  listWrittenResolutions,
  saveAttendance,
  saveVotes,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { MeetingPage, localDateTime } from './meeting-page';
import { ResolutionsTab } from './resolutions-tab';

async function setUp<T>(component: Type<T>, api: unknown, canEdit = true) {
  await TestBed.configureTestingModule({
    imports: [component, translocoTesting()],
    providers: [
      provideRouter([]),
      { provide: Api, useValue: api },
      {
        provide: CurrentUserService,
        useValue: { canEditCondominium: () => canEdit, canApproveAccounting: () => canEdit },
      },
      { provide: SaveFeedback, useValue: { saved: vi.fn(), failed: vi.fn() } },
    ],
  }).compileComponents();
  const fixture = TestBed.createComponent(component);
  const element = fixture.nativeElement as HTMLElement;
  const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
  return { fixture, element, byTestId };
}

function meeting(status: 'INVITED' | 'HELD'): MeetingResponse {
  return {
    meeting: {
      id: 3,
      communityId: 5,
      kind: 'ORDINARY',
      startsAt: '2026-12-05T17:00:00Z',
      place: 'Gemeinschaftsraum',
      online: false,
      status,
      version: 2,
    },
    propertyId: 7,
    communityName: 'WEG Ahornweg 5',
    votingPrinciple: 'HEAD',
    propertyArchived: false,
    units: [
      {
        unitId: 1,
        name: 'W1',
        share: 300,
        owners: [{ contactId: 101, name: 'Ahorn, Olivia' }],
        mode: 'PRESENT',
      },
      { unitId: 4, name: 'W4', share: 200, owners: [{ contactId: 104, name: 'Dorn, Dieter' }] },
    ],
    items: [
      {
        id: 9,
        position: 1,
        title: 'Dach erneuern',
        kind: 'RESOLUTION',
        majority: 'SIMPLE',
        votes: [{ unitId: 1, contactId: 101, choice: 'YES' }],
        result: {
          yes: 1,
          no: 0,
          abstain: 0,
          invalid: 0,
          yesShares: 300,
          totalShares: 500,
          accepted: true,
          errors: [],
        },
      },
    ],
    representedWeight: 1,
    totalWeight: 2,
    representedShares: 300,
    totalShares: 500,
    lateInvitation: false,
  };
}

function api(details: MeetingResponse) {
  return {
    invoke: vi.fn((fn: unknown) => {
      if (fn === getMeeting || fn === saveAttendance || fn === saveVotes)
        return Promise.resolve(details);
      if (fn === closeMeeting) {
        return Promise.resolve({
          ...details,
          meeting: { ...details.meeting, status: 'HELD', version: 3 },
        });
      }
      if (fn === listBudgets || fn === listCommunityStatements || fn === listCostTypes)
        return Promise.resolve([]);
      return Promise.resolve(undefined);
    }),
  };
}

describe('MeetingPage (requirement 031)', () => {
  it('shows the live result, saves attendance and votes and closes the meeting', async () => {
    const mock = api(meeting('INVITED'));
    const { fixture, byTestId } = await setUp(MeetingPage, mock);
    fixture.componentRef.setInput('id', '3');
    await fixture.whenStable();

    expect(byTestId('result-1')?.textContent).toContain('Accepted');
    expect(byTestId('meeting-represented')?.textContent).toContain('1 of 2 votes');

    byTestId('attendance-save')!.click();
    await fixture.whenStable();
    expect(mock.invoke).toHaveBeenCalledWith(saveAttendance, {
      id: 3,
      body: {
        attendance: [
          { unitId: 1, mode: 'PRESENT' },
          { unitId: 4, mode: 'ABSENT' },
        ],
      },
    });

    byTestId('votes-save-1')!.click();
    await fixture.whenStable();
    expect(mock.invoke).toHaveBeenCalledWith(saveVotes, {
      id: 9,
      body: { votes: [{ unitId: 1, contactId: 101, choice: 'YES' }] },
    });

    const chair = byTestId('close-chair') as HTMLInputElement;
    chair.value = 'Mia Manager';
    chair.dispatchEvent(new Event('input'));
    byTestId('meeting-close')!.click();
    await fixture.whenStable();
    expect(mock.invoke).toHaveBeenCalledWith(closeMeeting, {
      id: 3,
      body: { chairName: 'Mia Manager', version: 2 },
    });
    expect(byTestId('meeting-status')?.textContent).toContain('Held');
    expect(byTestId('meeting-close')).toBeNull();
  });

  it('is read-only for readers', async () => {
    const { fixture, byTestId } = await setUp(MeetingPage, api(meeting('INVITED')), false);
    fixture.componentRef.setInput('id', '3');
    await fixture.whenStable();

    expect(byTestId('attendance-save')).toBeNull();
    expect(byTestId('agenda-save')).toBeNull();
    expect(byTestId('result-1')).not.toBeNull();
  });

  it('formats instants as Berlin local time for the datetime input', () => {
    expect(localDateTime('2026-12-05T17:00:00Z')).toBe('2026-12-05T18:00');
  });
});

describe('ResolutionsTab (requirement 031)', () => {
  const accepted: ResolutionResponse = {
    id: 21,
    communityId: 5,
    number: 1,
    resolvedOn: '2026-12-05',
    kind: 'MEETING',
    title: 'Dach erneuern',
    wording: 'Das Dach wird erneuert.',
    result: 'ACCEPTED',
    applicable: true,
    annotations: [],
  };

  it('lists the register and applies an accepted resolution', async () => {
    const mock = {
      invoke: vi.fn((fn: unknown) => {
        if (fn === listResolutions) return Promise.resolve([accepted]);
        if (fn === listWrittenResolutions) return Promise.resolve([]);
        return Promise.resolve(accepted);
      }),
    };
    const { fixture, byTestId } = await setUp(ResolutionsTab, mock);
    fixture.componentRef.setInput('communityId', 5);
    fixture.componentRef.setInput('canEdit', true);
    await fixture.whenStable();

    expect(byTestId('resolution-1')?.textContent).toContain('Dach erneuern');
    byTestId('apply-1')!.click();
    await fixture.whenStable();
    expect(mock.invoke).toHaveBeenCalledWith(applyResolution, { id: 21, body: {} });
  });
});
