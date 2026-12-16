import { FormGroup } from '@angular/forms';
import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialog, MatDialogRef } from '@angular/material/dialog';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';

import { Api, CostTypeResponse, createCostType, listCostTypes, updateCostType } from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { CostTypeDialog } from './cost-type-dialog';
import { CostTypesPage } from './cost-types-page';

const water: CostTypeResponse = {
  id: 2,
  code: 'BETRKV_02_WATER_SUPPLY',
  name: 'Wasserversorgung',
  apportionableByDefault: true,
  defaultAllocationKey: 'PERSONS',
  active: true,
  expenseGroup: 'OPERATING',
  taxCategory: 'OPERATING_COSTS',
  apportionableGroup: true,
  version: 0,
};

describe('CostTypesPage', () => {
  const dialog = { open: vi.fn() };
  let api: { invoke: ReturnType<typeof vi.fn> };

  async function render(canEdit: boolean) {
    dialog.open.mockReset();
    api = {
      invoke: vi
        .fn()
        .mockResolvedValue([
          water,
          { ...water, id: 3, code: 'CUSTOM_1', name: 'Dachrinne', active: false },
        ]),
    };
    await TestBed.configureTestingModule({
      imports: [CostTypesPage, translocoTesting()],
      providers: [
        provideRouter([]),
        { provide: Api, useValue: api },
        { provide: MatDialog, useValue: dialog },
        { provide: CurrentUserService, useValue: { canEditMasterData: () => canEdit } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(CostTypesPage);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    return { fixture, byTestId };
  }

  it('lists the catalogue with default key and marks deactivated types', async () => {
    const { byTestId } = await render(true);

    expect(api.invoke).toHaveBeenCalledWith(listCostTypes);
    expect(byTestId('cost-type-BETRKV_02_WATER_SUPPLY')?.textContent).toContain('Persons');
    expect(byTestId('cost-type-CUSTOM_1')?.textContent).toContain('deactivated');
  });

  it('opens the dialog and reloads after saving', async () => {
    const { fixture, byTestId } = await render(true);
    dialog.open.mockReturnValue({ afterClosed: () => of(water) });

    byTestId('cost-type-edit-2')!.click();
    await fixture.whenStable();

    expect(dialog.open).toHaveBeenCalledWith(CostTypeDialog, { data: water });
    expect(api.invoke).toHaveBeenCalledTimes(2);
  });

  it('offers no changes to readers', async () => {
    const { byTestId } = await render(false);

    expect(byTestId('cost-type-add')).toBeNull();
    expect(byTestId('cost-type-edit-2')).toBeNull();
  });
});

describe('CostTypeDialog', () => {
  const dialogRef = { close: vi.fn() };
  const feedback = { saved: vi.fn(), failed: vi.fn() };
  let api: { invoke: ReturnType<typeof vi.fn> };

  async function render(data: CostTypeResponse | undefined) {
    dialogRef.close.mockReset();
    api = { invoke: vi.fn().mockResolvedValue({ id: 5 }) };
    await TestBed.configureTestingModule({
      imports: [CostTypeDialog, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: SaveFeedback, useValue: feedback },
        { provide: MatDialogRef, useValue: dialogRef },
        { provide: MAT_DIALOG_DATA, useValue: data },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(CostTypeDialog);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    const submit = async () => {
      byTestId('cost-type-save')!.click();
      await fixture.whenStable();
    };
    return { fixture, byTestId, submit };
  }

  it('creates an own cost type with a trimmed name', async () => {
    const { byTestId, submit } = await render(undefined);

    expect(byTestId('cost-type-active')).toBeNull();
    const name = byTestId('cost-type-name') as HTMLInputElement;
    name.value = ' Dachrinnenreinigung ';
    name.dispatchEvent(new Event('input'));
    await submit();

    expect(api.invoke).toHaveBeenCalledWith(createCostType, {
      body: {
        name: 'Dachrinnenreinigung',
        defaultAllocationKey: 'AREA',
        apportionableByDefault: true,
        expenseGroup: 'OPERATING',
        taxCategory: 'OPERATING_COSTS',
      },
    });
    expect(dialogRef.close).toHaveBeenCalledWith({ id: 5 });
  });

  it('deactivates a cost type with its version', async () => {
    const { byTestId, submit } = await render(water);

    (byTestId('cost-type-active')?.querySelector('input') as HTMLInputElement).click();
    await submit();

    expect(api.invoke).toHaveBeenCalledWith(updateCostType, {
      id: 2,
      body: {
        name: 'Wasserversorgung',
        defaultAllocationKey: 'PERSONS',
        apportionableByDefault: true,
        expenseGroup: 'OPERATING',
        taxCategory: 'OPERATING_COSTS',
        active: false,
        version: 0,
      },
    });
  });

  it('a maintenance type is never apportionable and gets its tax category', async () => {
    // Requirement 067, decision 226.
    const { fixture, byTestId, submit } = await render(undefined);
    const form = (fixture.componentInstance as unknown as { form: FormGroup }).form;
    const name = byTestId('cost-type-name') as HTMLInputElement;
    name.value = 'Dachsanierung';
    name.dispatchEvent(new Event('input'));

    form.controls['expenseGroup'].setValue('MAINTENANCE');
    fixture.detectChanges();
    await fixture.whenStable();
    expect(form.controls['apportionableByDefault'].disabled).toBe(true);
    expect(byTestId('cost-type-not-apportionable')).not.toBeNull();
    await submit();

    expect(api.invoke).toHaveBeenCalledWith(createCostType, {
      body: {
        name: 'Dachsanierung',
        defaultAllocationKey: 'AREA',
        apportionableByDefault: false,
        expenseGroup: 'MAINTENANCE',
        taxCategory: 'MAINTENANCE',
      },
    });
  });

  it('requires a name', async () => {
    const { submit } = await render(undefined);

    await submit();

    expect(api.invoke).not.toHaveBeenCalled();
  });
});
