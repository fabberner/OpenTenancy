import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { signal, Type } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';

import { Api } from '../../api/api';
import { addKeys } from '../../api/fn/keys/add-keys';
import { createKeyType } from '../../api/fn/keys/create-key-type';
import { updateKeyType } from '../../api/fn/keys/update-key-type';
import type { KeyTypeResponse } from '../../api/models/key-type-response';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { AddKeysDialog, KeyTypeDialog, KeyTypeDialogData, lockOf, placeValue } from './key-dialogs';
import { keyCounts, lockLabel } from './key-register';

const buildings = [{ id: 1, name: 'Haus A' }];
const units = [{ id: 11, name: 'W3' }];
const places = { buildings: signal(buildings), units: signal(units) };

const flat: KeyTypeResponse = {
  id: 5,
  propertyId: 7,
  name: 'Wohnung 3',
  kind: 'APARTMENT',
  locks: [
    { name: 'Haustür', buildingId: 1 },
    { name: 'Wohnung 3', unitId: 11 },
    { name: 'Keller 3' },
  ],
  keys: [
    { id: 1, number: '1', status: 'IN_STOCK', version: 0 },
    { id: 2, number: '2', status: 'IN_STOCK', version: 0 },
    { id: 3, number: '3', status: 'ISSUED', version: 0 },
    { id: 4, number: '4', status: 'LOST', version: 0 },
    { id: 5, number: '5', status: 'DESTROYED', version: 0 },
  ],
  version: 2,
} as KeyTypeResponse;

describe('key register (requirement 216)', () => {
  const close = vi.fn();
  let api: { invoke: ReturnType<typeof vi.fn> };

  beforeEach(() => {
    close.mockReset();
    api = { invoke: vi.fn(() => Promise.resolve({ id: 5 })) };
  });

  async function render<T>(component: Type<T>, data: unknown) {
    await TestBed.configureTestingModule({
      imports: [component, translocoTesting()],
      providers: [
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
        { provide: Api, useValue: api },
        { provide: SaveFeedback, useValue: { saved: vi.fn(), failed: vi.fn() } },
        { provide: MatDialogRef, useValue: { close } },
        { provide: MAT_DIALOG_DATA, useValue: data },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(component);
    await fixture.whenStable();
    return { fixture, element: fixture.nativeElement as HTMLElement };
  }

  it('counts the keys in stock, issued and lost, not the destroyed ones', () => {
    expect(keyCounts(flat)).toEqual([
      { status: 'IN_STOCK', count: 2 },
      { status: 'ISSUED', count: 1 },
      { status: 'LOST', count: 1 },
    ]);
    expect(
      keyCounts({ keys: [{ id: 1, keyTypeId: 5, number: '1', status: 'ISSUED', version: 0 }] }),
    ).toEqual([{ status: 'ISSUED', count: 1 }]);
  });

  it('names a lock with its building or unit', () => {
    expect(flat.locks.map((l) => lockLabel(l, buildings, units))).toEqual([
      'Haustür (Haus A)',
      'Wohnung 3 (W3)',
      'Keller 3',
    ]);
    expect(placeValue({ buildingId: 1 })).toBe('b1');
    expect(placeValue({ unitId: 11 })).toBe('u11');
    expect(placeValue({})).toBe('');
    expect(lockOf('Haustür', 'b1')).toEqual({ name: 'Haustür', buildingId: 1 });
    expect(lockOf('Wohnung 3', 'u11')).toEqual({ name: 'Wohnung 3', unitId: 11 });
    expect(lockOf('Keller 3', '')).toEqual({ name: 'Keller 3' });
  });

  it('keeps the places of the locks when a key type is saved', async () => {
    const data: KeyTypeDialogData = { propertyId: 7, systems: [], type: flat, ...places };
    const { fixture, element } = await render(KeyTypeDialog, data);
    expect(element.querySelectorAll('[data-testid^="key-lock-name-"]')).toHaveLength(3);

    element.querySelector<HTMLElement>('[data-testid="key-lock-remove-2"]')!.click();
    element.querySelector<HTMLElement>('[data-testid="key-lock-add"]')!.click();
    await fixture.whenStable();
    const name = element.querySelector<HTMLInputElement>('[data-testid="key-lock-name-2"]')!;
    name.value = ' Briefkasten ';
    name.dispatchEvent(new Event('input'));
    element.querySelector<HTMLElement>('[data-testid="key-type-save"]')!.click();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(updateKeyType, {
      id: 5,
      body: {
        name: 'Wohnung 3',
        kind: 'APARTMENT',
        locks: [
          { name: 'Haustür', buildingId: 1 },
          { name: 'Wohnung 3', unitId: 11 },
          { name: 'Briefkasten' },
        ],
        version: 2,
      },
    });
  });

  it('links a lock of a new key type to a unit', async () => {
    const data: KeyTypeDialogData = { propertyId: 7, systems: [], ...places };
    const { fixture, element } = await render(KeyTypeDialog, data);
    const dialog = fixture.componentInstance as unknown as {
      form: { controls: { name: { setValue(v: string): void } } };
      locks: { push(row: unknown): void };
      lockRow(name: string, place: string): unknown;
    };
    dialog.form.controls.name.setValue('Keller');
    dialog.locks.push(dialog.lockRow('Kellertür', 'u11'));
    await fixture.whenStable();
    element.querySelector<HTMLElement>('[data-testid="key-type-save"]')!.click();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(createKeyType, {
      propertyId: 7,
      body: {
        name: 'Keller',
        kind: 'APARTMENT',
        locks: [{ name: 'Kellertür', unitId: 11 }],
        count: 2,
      },
    });
  });

  it('adds the chosen number of keys at once', async () => {
    const { fixture, element } = await render(AddKeysDialog, { typeId: 5, typeName: 'Wohnung 3' });
    expect(element.querySelector('h2')?.textContent).toContain('Add keys: Wohnung 3');
    const count = element.querySelector<HTMLInputElement>('[data-testid="add-keys-count"]')!;
    expect(count.value).toBe('1');
    count.value = '3';
    count.dispatchEvent(new Event('input'));
    element.querySelector<HTMLElement>('[data-testid="add-keys-save"]')!.click();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(addKeys, { id: 5, body: { count: 3 } });
    expect(close).toHaveBeenCalledWith(true);
  });

  it('refuses more than 50 keys', async () => {
    const { fixture, element } = await render(AddKeysDialog, { typeId: 5, typeName: 'Wohnung 3' });
    const count = element.querySelector<HTMLInputElement>('[data-testid="add-keys-count"]')!;
    count.value = '51';
    count.dispatchEvent(new Event('input'));
    element.querySelector<HTMLElement>('[data-testid="add-keys-save"]')!.click();
    await fixture.whenStable();

    expect(api.invoke).not.toHaveBeenCalled();
  });
});
