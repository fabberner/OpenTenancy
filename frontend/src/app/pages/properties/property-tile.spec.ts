import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { Api, PropertySummaryResponse } from '../../api';
import { translocoTesting } from '../../../testing/transloco-testing';
import { PropertyTile } from './property-tile';

const lindenhof: PropertySummaryResponse = {
  id: 3,
  name: 'Wohnanlage Lindenhof',
  address: {
    street: 'Lindenstraße',
    houseNumber: '12',
    zipCode: '10969',
    city: 'Berlin',
    countryCode: 'DE',
  },
  buildingCount: 2,
  unitCount: 7,
  archived: false,
  pinnedNotes: 0,
  occupiedUnits: 6,
  openTickets: 2,
};

describe('PropertyTile (requirement 137)', () => {
  async function render(property: PropertySummaryResponse) {
    TestBed.configureTestingModule({
      imports: [PropertyTile, translocoTesting()],
      providers: [provideRouter([]), { provide: Api, useValue: { invoke: vi.fn() } }],
    });
    const fixture = TestBed.createComponent(PropertyTile);
    fixture.componentRef.setInput('property', property);
    await fixture.whenStable();
    return fixture.nativeElement as HTMLElement;
  }

  it('shows name, address, counts, occupancy and open tickets and links to the property', async () => {
    const element = await render(lindenhof);
    const tile = element.querySelector('a') as HTMLAnchorElement;
    expect(tile.getAttribute('href')).toBe('/properties/3');
    expect(tile.textContent).toContain('Wohnanlage Lindenhof');
    expect(tile.textContent).toContain('Lindenstraße 12, 10969 Berlin');
    expect(tile.textContent).toContain('2 buildings');
    expect(
      element.querySelector('[data-testid="property-tile-occupancy-3"]')?.textContent,
    ).toContain('6 of 7 let');
    expect(element.querySelector('[data-testid="property-tile-tickets-3"]')?.textContent).toContain(
      '2 open tickets',
    );
  });

  it('draws the initials without a picture and leaves out tickets when there are none', async () => {
    const element = await render({ ...lindenhof, openTickets: 0 });
    expect(element.querySelector('.initials')?.textContent).toBe('WL');
    expect(element.querySelector('[data-testid="property-tile-tickets-3"]')).toBeNull();
  });
});
