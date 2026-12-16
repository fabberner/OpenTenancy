import { CostTypeResponse } from '../../api';
import { partsValid } from './allocation-keys';
import {
  EditablePosition,
  movePosition,
  positionName,
  positionsComplete,
  positionsRequest,
  unusedCostTypes,
} from './statement-positions';

const costType = (id: number, active = true): CostTypeResponse => ({
  id,
  code: `C${id}`,
  name: `K${id}`,
  apportionableByDefault: true,
  defaultAllocationKey: 'AREA',
  active,
  expenseGroup: 'OPERATING',
  taxCategory: 'OPERATING_COSTS',
  apportionableGroup: true,
  version: 0,
});

const positions: EditablePosition[] = [
  { nameDe: 'Wasser und Abwasser', nameEn: 'Water and sewage', costTypeIds: [2, 3] },
  { nameDe: 'Grundsteuer', nameEn: '', costTypeIds: [1] },
  { nameDe: '', nameEn: '', costTypeIds: [] },
];

describe('statement positions (requirement 074)', () => {
  it('offers a position its own and the unused active cost types', () => {
    const types = [costType(1), costType(2), costType(3), costType(4), costType(5, false)];
    expect(unusedCostTypes(positions, types, 1).map((c) => c.id)).toEqual([1, 4]);
    expect(unusedCostTypes(positions, types, 2).map((c) => c.id)).toEqual([4]);
  });

  it('drops empty positions and takes the German name if the English one is missing', () => {
    expect(positionsRequest(positions)).toEqual({
      positions: [
        { nameDe: 'Wasser und Abwasser', nameEn: 'Water and sewage', costTypeIds: [2, 3] },
        { nameDe: 'Grundsteuer', nameEn: 'Grundsteuer', costTypeIds: [1] },
      ],
    });
    expect(positionsComplete(positions)).toBe(true);
    expect(positionsComplete([{ nameDe: ' ', nameEn: 'x', costTypeIds: [1] }])).toBe(false);
  });

  it('moves a position and names it in the language of the user', () => {
    expect(movePosition(positions, 0, 1).map((p) => p.nameDe)).toEqual([
      'Grundsteuer',
      'Wasser und Abwasser',
      '',
    ]);
    const line = { positionNameDe: 'Wasser und Abwasser', positionNameEn: 'Water and sewage' };
    expect(positionName(line, 'de')).toBe('Wasser und Abwasser');
    expect(positionName(line, 'en')).toBe('Water and sewage');
  });

  it('accepts two or three parts adding up to 100 %', () => {
    expect(
      partsValid([
        { allocationKey: 'AREA', percent: 33.33 },
        { allocationKey: 'UNITS', percent: 33.33 },
        { allocationKey: 'PERSONS', percent: 33.34 },
      ]),
    ).toBe(true);
    expect(partsValid([{ allocationKey: 'AREA', percent: 100 }])).toBe(false);
    expect(
      partsValid([
        { allocationKey: 'AREA', percent: 30 },
        { allocationKey: 'CONSUMPTION', percent: 70 },
      ]),
    ).toBe(false);
  });
});
