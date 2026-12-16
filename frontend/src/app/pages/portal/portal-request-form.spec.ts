import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { TestBed } from '@angular/core/testing';

import { Api, listPortalConfirmationPersons, listPortalOccupants } from '../../api';
import { translocoTesting } from '../../../testing/transloco-testing';
import { PortalRequestForm } from './portal-request-form';

describe('PortalRequestForm', () => {
  const api = {
    invoke: vi.fn((fn: unknown) => {
      if (fn === listPortalOccupants) {
        return Promise.resolve([
          {
            id: 4,
            firstName: 'Lea',
            lastName: 'Berg',
            relationship: 'PARTNER',
            movedInOn: '2027-01-01',
          },
        ]);
      }
      if (fn === listPortalConfirmationPersons) {
        return Promise.resolve(['Jonas Schulz', 'Lea Berg']);
      }
      return Promise.resolve(undefined);
    }),
  };

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [PortalRequestForm, translocoTesting()],
      providers: [
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
        { provide: Api, useValue: api },
      ],
    }).compileComponents();
  });

  async function render(type: string) {
    const fixture = TestBed.createComponent(PortalRequestForm);
    fixture.componentRef.setInput('type', type);
    fixture.componentRef.setInput('leaseId', 9);
    await fixture.whenStable();
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    return {
      fixture,
      element,
      byTestId: (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`),
    };
  }

  it('asks for name, relationship and date of a co-resident', async () => {
    const { fixture, byTestId } = await render('CO_RESIDENT');

    expect(byTestId('request-co-first-name')).not.toBeNull();
    expect(fixture.componentInstance.payload()).toBeNull();
  });

  it('lists the persons for a landlord confirmation', async () => {
    const { element } = await render('LANDLORD_CONFIRMATION');

    expect(element.textContent).toContain('Lea Berg');
  });
});
