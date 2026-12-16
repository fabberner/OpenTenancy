import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { of } from 'rxjs';
import { provideRouter } from '@angular/router';

import {
  Api,
  RequestResponse,
  checkMeterReading,
  decideRequest,
  getLease,
  getRequest,
  reviewRequest,
  writeRequestMessage,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { TaskBadgeService } from '../tasks/task-badge.service';
import { RequestDetailPage } from './request-detail-page';

describe('RequestDetailPage', () => {
  const canDecide = signal(true);
  const canDecideLegal = signal(true);
  const canEditTasks = signal(true);
  const canEditMasterData = signal(true);
  let request: RequestResponse;
  let api: { invoke: ReturnType<typeof vi.fn> };
  const dialog = { open: vi.fn() };

  beforeEach(async () => {
    canDecide.set(true);
    canDecideLegal.set(true);
    canEditTasks.set(true);
    canEditMasterData.set(true);
    dialog.open.mockReset();
    request = {
      id: 5,
      type: 'OTHER',
      status: 'SUBMITTED',
      contactId: 3,
      contactName: 'Schulz, Jonas',
      propertyId: 7,
      propertyName: 'Lindenhof',
      leaseId: 9,
      leaseReference: 'M-000001',
      payload: { text: 'Licht im Treppenhaus defekt' },
      submittedAt: '2027-01-10T09:00:00Z',
      legalDeclaration: false,
      messages: [
        {
          id: 1,
          text: 'Nur intern',
          internal: true,
          question: false,
          fromRequester: false,
          authorName: 'Clara Clerk',
          createdAt: '2027-01-10T10:00:00Z',
        },
      ],
      attachments: [],
      followUps: [],
      version: 0,
    };
    api = {
      invoke: vi.fn((fn: unknown) => {
        if (fn === getRequest) return Promise.resolve(request);
        if (fn === reviewRequest)
          return Promise.resolve({ ...request, status: 'IN_REVIEW', version: 1 });
        if (fn === writeRequestMessage)
          return Promise.resolve({ ...request, status: 'WAITING_FOR_REQUESTER' });
        if (fn === decideRequest) return Promise.resolve({ ...request, status: 'REJECTED' });
        return Promise.resolve(undefined);
      }),
    };
    await TestBed.configureTestingModule({
      imports: [RequestDetailPage, translocoTesting()],
      providers: [
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
        provideRouter([]),
        { provide: Api, useValue: api },
        {
          provide: CurrentUserService,
          useValue: {
            canDecideRequests: canDecide,
            canDecideLegalRequests: canDecideLegal,
            canEditTasks,
            canEditMasterData,
          },
        },
        { provide: SaveFeedback, useValue: { saved: vi.fn(), failed: vi.fn() } },
        { provide: TaskBadgeService, useValue: { refresh: vi.fn() } },
        { provide: MatDialog, useValue: dialog },
      ],
    }).compileComponents();
  });

  async function render() {
    const fixture = TestBed.createComponent(RequestDetailPage);
    fixture.componentRef.setInput('id', '5');
    await fixture.whenStable();
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    return { fixture, element, byTestId };
  }

  it('puts a submitted request in review when a decider opens it', async () => {
    const { byTestId } = await render();

    expect(api.invoke).toHaveBeenCalledWith(reviewRequest, { id: 5 });
    expect(byTestId('request-status')?.textContent).toContain('In review');
    expect(byTestId('request-text')?.textContent).toContain('Licht im Treppenhaus');
    expect(byTestId('request-message-1')?.textContent).toContain('internal note');
  });

  it('offers appointments to the tenants of the lease while the request is open (requirement 216)', async () => {
    const { byTestId } = await render();
    byTestId('request-offer-appointments')!.click();

    await vi.waitFor(() => expect(dialog.open).toHaveBeenCalled());
    const [component, config] = dialog.open.mock.calls[0];
    expect((component as { name: string }).name).toContain('OfferDialog');
    expect(config.data).toEqual({
      leaseId: 9,
      portalRequestId: 5,
      propertyId: 7,
      title: 'Other request',
      place: '',
    });
  });

  it('offers no appointments for requests of owners, which have no lease', async () => {
    request = { ...request, leaseId: undefined };
    const { byTestId } = await render();
    expect(byTestId('request-offer-appointments')).toBeNull();
  });

  it('offers no appointments for decided requests or without the permission', async () => {
    request = { ...request, status: 'APPROVED' };
    canEditTasks.set(false);
    const { byTestId } = await render();
    expect(byTestId('request-offer-appointments')).toBeNull();
  });

  it('does not change the status for readers and hides the actions', async () => {
    canDecide.set(false);
    const { byTestId } = await render();

    expect(api.invoke).not.toHaveBeenCalledWith(reviewRequest, expect.anything());
    expect(byTestId('request-decision')).toBeNull();
    expect(byTestId('request-message-send')).toBeNull();
  });

  it('asks for an answer before rejecting', async () => {
    const { fixture, byTestId } = await render();

    byTestId('request-reject')?.click();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(byTestId('request-answer-missing')).not.toBeNull();
    expect(api.invoke).not.toHaveBeenCalledWith(decideRequest, expect.anything());
  });

  it('shows a hint instead of the decision for legal declarations without permission', async () => {
    request = { ...request, legalDeclaration: true };
    canDecideLegal.set(false);
    const { byTestId } = await render();

    expect(byTestId('request-legal-hint')).not.toBeNull();
    expect(byTestId('request-approve')).toBeNull();
  });

  it('approves with the follow-up tasks chosen in the dialog (requirement 151)', async () => {
    const followUps = [{ title: 'Elektriker beauftragen', dueDate: '2027-01-17' }];
    dialog.open.mockReturnValue({ afterClosed: () => of(followUps) });
    const { fixture, byTestId } = await render();

    byTestId('request-approve')?.click();
    await fixture.whenStable();
    expect(dialog.open).toHaveBeenCalled();
    expect(api.invoke).toHaveBeenCalledWith(decideRequest, {
      id: 5,
      body: expect.objectContaining({ approve: true, followUps }),
    });
  });

  it('does not approve when the dialog is cancelled', async () => {
    dialog.open.mockReturnValue({ afterClosed: () => of(undefined) });
    const { fixture, byTestId } = await render();

    byTestId('request-approve')?.click();
    await fixture.whenStable();
    expect(api.invoke).not.toHaveBeenCalledWith(decideRequest, expect.anything());
  });

  it('shows the follow-up tasks and "in progress" while one is open; the message stands out', async () => {
    request = {
      ...request,
      status: 'APPROVED',
      followUps: [
        { id: 1, title: 'Elektriker beauftragen', done: false, dueDate: '2027-01-17' },
        { id: 2, title: 'Mieter informieren', done: true },
      ],
    };
    const { byTestId } = await render();

    expect(byTestId('request-status')?.textContent).toContain('In progress');
    expect(byTestId('request-follow-ups')?.textContent).toContain('Elektriker beauftragen');
    expect(byTestId('request-text')?.tagName).toBe('BLOCKQUOTE');
  });

  describe('requirement 220', () => {
    const meterReading = (): RequestResponse => ({
      ...request,
      type: 'METER_READING',
      payload: {
        readings: [
          {
            meterId: 7,
            officialId: '12345678',
            type: 'COLD_WATER',
            measurementUnit: 'M3',
            unitName: 'WE 01',
            readingDate: '2027-06-30',
            value: '1035.000',
            level: 'OK',
            factor: '1.412',
          },
        ],
      },
    });
    const sublease = (status: RequestResponse['status']): RequestResponse => ({
      ...request,
      type: 'SUBLEASE',
      status,
      legalDeclaration: true,
      ...(status === 'APPROVED' ? { resultType: 'PERMISSION', resultId: 4 } : {}),
      payload: { scope: 'PART', persons: 'Ana Lima', from: '2027-09-01', reason: 'Semester' },
    });

    function withUnusualCheck() {
      const base = api.invoke.getMockImplementation() as (fn: unknown, params: unknown) => unknown;
      api.invoke.mockImplementation((fn: unknown, params: unknown) =>
        fn === checkMeterReading
          ? Promise.resolve({ level: 'HIGH', factor: 3.045, errors: [] })
          : base(fn, params),
      );
    }

    async function correct(fixture: Awaited<ReturnType<typeof render>>) {
      const input = fixture.byTestId('review-value-7') as HTMLInputElement;
      input.value = '1075.500';
      input.dispatchEvent(new Event('input'));
      const note = fixture.byTestId('review-note-7') as HTMLInputElement;
      note.value = 'Read from the photo';
      note.dispatchEvent(new Event('input'));
    }

    it('asks before approving an unusual corrected reading; "Cancel" sends nothing', async () => {
      request = meterReading();
      withUnusualCheck();
      dialog.open.mockReturnValue({ afterClosed: () => of(false) });
      const page = await render();
      await correct(page);

      page.byTestId('request-approve')!.click();
      await vi.waitFor(() => expect(dialog.open).toHaveBeenCalled());
      await page.fixture.whenStable();

      const [component, config] = dialog.open.mock.calls[0];
      expect((component as { name: string }).name).toContain('ConfirmDialog');
      expect(config.data.messageParams).toEqual({
        meters: 'meter 12345678 is about 3 times the usual consumption',
      });
      expect(api.invoke).not.toHaveBeenCalledWith(decideRequest, expect.anything());
    });

    it('"Approve" in the question sends the corrected reading as confirmed', async () => {
      request = meterReading();
      withUnusualCheck();
      dialog.open.mockReturnValue({ afterClosed: () => of(true) });
      const page = await render();
      await correct(page);

      page.byTestId('request-approve')!.click();

      await vi.waitFor(() =>
        expect(api.invoke).toHaveBeenCalledWith(decideRequest, {
          id: 5,
          body: expect.objectContaining({
            approve: true,
            decision: {
              readings: [
                {
                  meterId: 7,
                  approve: true,
                  value: '1075.500',
                  note: 'Read from the photo',
                  confirmed: true,
                },
              ],
            },
          }),
        }),
      );
    });

    it('shows the review facts only while the request is open', async () => {
      request = sublease('IN_REVIEW');
      const open = await render();
      expect(open.element.querySelector('ot-request-review-facts')).not.toBeNull();
      expect(open.byTestId('request-surcharge-note')).not.toBeNull();
      expect(open.byTestId('request-sublease-surcharge')).toBeNull();
    });

    it('"Add subletting surcharge" opens the rent change of an approved sublease', async () => {
      const current = {
        id: 2,
        validFrom: '2026-01-01',
        reason: 'AGREEMENT',
        components: [{ type: 'BASE_RENT', amount: 800 }],
        total: 930,
        current: true,
        version: 0,
      };
      const base = api.invoke.getMockImplementation() as (fn: unknown, params: unknown) => unknown;
      api.invoke.mockImplementation((fn: unknown, params: unknown) =>
        fn === getLease
          ? Promise.resolve({ id: 9, propertyArchived: false, rentTerms: [current] })
          : base(fn, params),
      );
      request = sublease('APPROVED');
      const page = await render();
      await page.fixture.whenStable();
      page.fixture.detectChanges();

      expect(page.element.querySelector('ot-request-review-facts')).toBeNull();
      page.byTestId('request-sublease-surcharge')!.click();

      await vi.waitFor(() => expect(dialog.open).toHaveBeenCalled());
      const [component, config] = dialog.open.mock.calls[0];
      expect((component as { name: string }).name).toContain('RentTermDialog');
      expect(config.data).toEqual({
        leaseId: 9,
        template: current,
        validFrom: '2027-09-01',
        addComponent: { type: 'SUBLETTING_SURCHARGE' },
      });
    });

    it('offers no surcharge without the permission to change master data', async () => {
      canEditMasterData.set(false);
      request = sublease('APPROVED');
      const page = await render();

      expect(page.byTestId('request-sublease-surcharge')).toBeNull();
      expect(api.invoke).not.toHaveBeenCalledWith(getLease, expect.anything());
    });
  });
});
