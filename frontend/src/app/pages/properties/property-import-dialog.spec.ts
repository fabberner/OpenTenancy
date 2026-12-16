import { TestBed } from '@angular/core/testing';
import { MatDialogRef } from '@angular/material/dialog';

import { Api, checkPropertyImport, importProperties, readPropertyImportColumns } from '../../api';
import { translocoTesting } from '../../../testing/transloco-testing';
import { PropertyImportDialog } from './property-import-dialog';

describe('PropertyImportDialog', () => {
  const close = vi.fn();
  let api: { invoke: ReturnType<typeof vi.fn> };

  async function render() {
    close.mockReset();
    await TestBed.configureTestingModule({
      imports: [PropertyImportDialog, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: MatDialogRef, useValue: { close } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(PropertyImportDialog);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    const settle = async () => {
      await new Promise((resolve) => setTimeout(resolve));
      await fixture.whenStable();
    };
    return { byTestId, settle };
  }

  beforeEach(() => {
    api = {
      invoke: vi.fn((fn: unknown) => {
        if (fn === readPropertyImportColumns) {
          return Promise.resolve({
            headers: ['Objekt', 'Wohnung', 'Art', 'Fläche'],
            proposal: { PROPERTY_NAME: 0, UNIT_NAME: 1, UNIT_TYPE: 2, AREA: 3 },
            rowCount: 2,
          });
        }
        if (fn === checkPropertyImport) {
          return Promise.resolve({
            newProperties: 1,
            newBuildings: 1,
            newUnits: 1,
            existing: 0,
            invalid: 1,
            rows: [
              {
                row: 2,
                property: 'Lindenhof',
                building: 'Lindenhof',
                unit: 'WE 01',
                status: 'NEW',
                newProperty: true,
                newBuilding: true,
                archived: false,
                errors: [],
              },
              {
                row: 3,
                property: 'Lindenhof',
                building: 'Lindenhof',
                unit: 'WE 02',
                status: 'INVALID',
                newProperty: false,
                newBuilding: false,
                archived: false,
                errors: [{ field: 'AREA', code: 'AreaRequiredForType' }],
                values: ['Lindenhof', 'WE 02', 'Wohnung', ''],
              },
            ],
          });
        }
        if (fn === importProperties) {
          return Promise.resolve({ properties: 1, buildings: 1, units: 1, skipped: 0, invalid: 1 });
        }
        return Promise.resolve(undefined);
      }),
    };
  });

  it('maps the columns, shows new and invalid rows with the reason and imports', async () => {
    const { byTestId, settle } = await render();
    const input = byTestId('property-import-file') as HTMLInputElement;
    const file = new File(['x'], 'objekte.csv');
    Object.defineProperty(input, 'files', { value: [file] });
    input.dispatchEvent(new Event('change'));
    await settle();

    expect(byTestId('property-import-required')).toBeNull();
    byTestId('property-import-check')!.click();
    await settle();
    expect(api.invoke).toHaveBeenCalledWith(checkPropertyImport, {
      body: { file, mapping: ['PROPERTY_NAME:0', 'UNIT_NAME:1', 'UNIT_TYPE:2', 'AREA:3'] },
    });
    expect(byTestId('property-import-summary')!.textContent).toContain('properties: 1');
    expect(byTestId('property-import-row-3')!.textContent).toContain(
      'Area: required for apartments and commercial units',
    );
    expect(byTestId('property-import-row-2')!.textContent).toContain('new');

    byTestId('property-import-run')!.click();
    await settle();
    expect(byTestId('property-import-result')!.textContent).toContain('units: 1');
    byTestId('property-import-close')!.click();
    expect(close).toHaveBeenCalledWith(true);
  });
});
