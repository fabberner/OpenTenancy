import { TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';

import {
  Api,
  LeaseResponse,
  RentIncreaseResponse,
  consentRentIncrease,
  declareRentIncrease,
  listRentIncreases,
} from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { RentIncreaseDialog } from './rent-increase-dialog';
import { RentIncreaseSection } from './rent-increase-section';

describe('RentIncreaseSection', () => {
  const dialog = { open: vi.fn() };
  const feedback = { saved: vi.fn(), failed: vi.fn() };
  const lease = { id: 1, rentType: 'STANDARD', status: 'ACTIVE' } as LeaseResponse;
  const increase = (overrides: Partial<RentIncreaseResponse>): RentIncreaseResponse => ({
    id: 5,
    leaseId: 1,
    kind: 'COMPARATIVE_RENT',
    status: 'DRAFT',
    currentBaseRent: 760,
    newBaseRent: 830,
    maxBaseRent: 840,
    justification: 'Mietspiegel',
    version: 0,
    ...overrides,
  });
  let increases: RentIncreaseResponse[];
  let api: { invoke: ReturnType<typeof vi.fn> };

  beforeEach(async () => {
    dialog.open.mockReset();
    increases = [
      increase({ id: 5 }),
      increase({
        id: 6,
        status: 'DECLARED',
        receivedDate: '2027-03-10',
        consentDeadline: '2027-05-31',
        effectiveDate: '2027-06-01',
        version: 1,
      }),
    ];
    api = {
      invoke: vi.fn((fn: unknown) =>
        fn === listRentIncreases ? Promise.resolve(increases) : Promise.resolve(increases[0]),
      ),
    };
    await TestBed.configureTestingModule({
      imports: [RentIncreaseSection, translocoTesting()],
      providers: [
        provideRouter([]),
        { provide: Api, useValue: api },
        { provide: MatDialog, useValue: dialog },
        { provide: SaveFeedback, useValue: feedback },
      ],
    }).compileComponents();
  });

  async function render(canEdit = true, canApprove = canEdit) {
    const fixture = TestBed.createComponent(RentIncreaseSection);
    fixture.componentRef.setInput('lease', lease);
    fixture.componentRef.setInput('canEdit', canEdit);
    fixture.componentRef.setInput('canApprove', canApprove);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    return { fixture, byTestId };
  }

  it('lists increases with amounts, maximum and legal dates', async () => {
    const { byTestId } = await render();

    expect(byTestId('increase-5')?.textContent).toContain('€760.00 → €830.00');
    expect(byTestId('increase-5')?.textContent).toContain('Maximum €840.00');
    expect(byTestId('increase-6')?.textContent).toContain('Consent until 31/05/2027');
    expect(byTestId('increase-effective-6')?.textContent).toContain('01/06/2027');
  });

  it('records receipt and consent with the chosen date', async () => {
    const { fixture, byTestId } = await render();
    const date = byTestId('increase-date') as HTMLInputElement;
    date.value = '2027-03-10';
    date.dispatchEvent(new Event('input'));
    await fixture.whenStable();

    byTestId('increase-declare-5')!.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(declareRentIncrease, {
      leaseId: 1,
      id: 5,
      body: { receivedDate: '2027-03-10', version: 0 },
    });

    byTestId('increase-consent-6')!.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(consentRentIncrease, {
      leaseId: 1,
      id: 6,
      body: { consentDate: '2027-03-10', version: 1 },
    });
  });

  it('lets clerks prepare and cancel but not declare or record consent', async () => {
    const { byTestId } = await render(true, false);

    expect(byTestId('increase-declare-5')).toBeNull();
    expect(byTestId('increase-consent-6')).toBeNull();
    expect(byTestId('increase-cancel-5')).not.toBeNull();
  });

  it('opens the dialog for a new increase', async () => {
    dialog.open.mockReturnValue({ afterClosed: () => of(undefined) });
    const { fixture, byTestId } = await render();

    byTestId('increase-add')!.click();
    await fixture.whenStable();
    expect(dialog.open).toHaveBeenCalledWith(RentIncreaseDialog, { data: lease });
  });

  it('offers no actions without permission', async () => {
    const { byTestId } = await render(false);

    expect(byTestId('increase-add')).toBeNull();
    expect(byTestId('increase-declare-5')).toBeNull();
  });
});
