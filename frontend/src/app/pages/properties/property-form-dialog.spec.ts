import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialog, MatDialogRef } from '@angular/material/dialog';
import { of } from 'rxjs';

import { Api, PropertyResponse, createProperty, listUsers, updateProperty } from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { PropertyFormData, PropertyFormDialog } from './property-form-dialog';

describe('PropertyFormDialog', () => {
  const dialogRef = { close: vi.fn() };
  const feedback = { saved: vi.fn(), failed: vi.fn() };
  const saved = { id: 7 } as PropertyResponse;
  let api: { invoke: ReturnType<typeof vi.fn> };

  async function render(data: PropertyFormData) {
    dialogRef.close.mockReset();
    feedback.failed.mockReset();
    api = {
      invoke: vi.fn((fn: unknown) =>
        Promise.resolve(
          fn === listUsers
            ? [
                { id: 3, displayName: 'Mia Manager', active: true },
                { id: 4, displayName: 'Former', active: false },
              ]
            : saved,
        ),
      ),
    };
    await TestBed.configureTestingModule({
      imports: [PropertyFormDialog, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: SaveFeedback, useValue: feedback },
        { provide: MatDialogRef, useValue: dialogRef },
        { provide: MAT_DIALOG_DATA, useValue: data },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(PropertyFormDialog);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const type = (testId: string, value: string) => {
      const input = element.querySelector<HTMLInputElement>(`[data-testid="${testId}"]`)!;
      input.value = value;
      input.dispatchEvent(new Event('input'));
      input.dispatchEvent(new Event('blur'));
    };
    const submit = async () => {
      element.querySelector<HTMLButtonElement>('[data-testid="property-save"]')!.click();
      await fixture.whenStable();
    };
    return { fixture, element, type, submit };
  }

  it('creates a property with trimmed values', async () => {
    const { type, submit } = await render({});

    type('property-name', ' Lindenhof ');
    type('address-street', 'Lindenstraße');
    type('address-house-number', '12');
    type('address-zip-code', '10969');
    type('address-city', 'Berlin');
    await submit();

    expect(api.invoke).toHaveBeenCalledWith(createProperty, {
      body: {
        name: 'Lindenhof',
        address: {
          street: 'Lindenstraße',
          houseNumber: '12',
          zipCode: '10969',
          city: 'Berlin',
          countryCode: 'DE',
        },
        description: undefined,
        cappingLimitPercent: 20,
      },
    });
    expect(dialogRef.close).toHaveBeenCalledWith(saved);
  });

  it('does not send an incomplete form and shows the errors', async () => {
    const { fixture, element, type, submit } = await render({});

    type('property-name', 'Lindenhof');
    type('address-zip-code', '123');
    await submit();
    await fixture.whenStable();

    expect(api.invoke).not.toHaveBeenCalledWith(createProperty, expect.anything());
    expect(element.querySelector('[data-testid="address-zip-code-error"]')?.textContent).toContain(
      'German postal codes have 5 digits.',
    );
  });

  it('updates an existing property with its version', async () => {
    const property: PropertyResponse = {
      id: 7,
      jurisdiction: 'DE',
      name: 'Lindenhof',
      cappingLimitPercent: 20,
      address: {
        street: 'Lindenstraße',
        houseNumber: '12',
        zipCode: '10969',
        city: 'Berlin',
        countryCode: 'DE',
      },
      description: 'Old',
      version: 4,
      buildings: [],
    };
    const { type, submit } = await render({ property });

    type('property-name', 'Lindenhof Nord');
    await submit();

    expect(api.invoke).toHaveBeenCalledWith(updateProperty, {
      id: 7,
      body: expect.objectContaining({ name: 'Lindenhof Nord', description: 'Old', version: 4 }),
    });
  });

  it('offers the capping limit in Germany only and confirms moving a property abroad', async () => {
    const property: PropertyResponse = {
      id: 7,
      jurisdiction: 'DE',
      name: 'Lindenhof',
      cappingLimitPercent: 20,
      address: {
        street: 'Lindenstraße',
        houseNumber: '12',
        zipCode: '10969',
        city: 'Berlin',
        countryCode: 'DE',
      },
      version: 4,
      buildings: [],
    };
    const { fixture, element, type, submit } = await render({ property });
    const confirmDialog = { open: vi.spyOn(fixture.debugElement.injector.get(MatDialog), 'open') };
    expect(element.querySelector('[data-testid="property-capping-limit"]')).not.toBeNull();

    const component = fixture.componentInstance as unknown as {
      form: { controls: { address: { controls: { countryCode: { setValue(v: string): void } } } } };
    };
    component.form.controls.address.controls.countryCode.setValue('AT');
    type('address-zip-code', '1060');
    fixture.detectChanges();
    expect(element.querySelector('[data-testid="property-capping-limit"]')).toBeNull();

    // Declining the confirmation saves nothing (decision 197).
    confirmDialog.open.mockReturnValueOnce({ afterClosed: () => of(false) } as never);
    await submit();
    expect(confirmDialog.open).toHaveBeenCalledWith(
      expect.anything(),
      expect.objectContaining({
        data: expect.objectContaining({ messageKey: 'jurisdictions.countryChange.toFramework' }),
      }),
    );
    expect(api.invoke).not.toHaveBeenCalledWith(updateProperty, expect.anything());

    confirmDialog.open.mockReturnValueOnce({ afterClosed: () => of(true) } as never);
    await submit();
    expect(api.invoke).toHaveBeenCalledWith(updateProperty, {
      id: 7,
      body: expect.objectContaining({ address: expect.objectContaining({ countryCode: 'AT' }) }),
    });
  });

  it('closes with "reload" when the feedback asks for it after a conflict', async () => {
    const { type, submit } = await render({});
    api.invoke.mockRejectedValue(new Error('409'));
    feedback.failed.mockImplementation((_error, _form, reload: () => void) => reload());

    type('property-name', 'Lindenhof');
    type('address-street', 'S');
    type('address-house-number', '1');
    type('address-zip-code', '12345');
    type('address-city', 'C');
    await submit();

    expect(dialogRef.close).toHaveBeenCalledWith('reload');
  });

  it('offers active users as responsible user and sends the choice', async () => {
    const { fixture, element, type, submit } = await render({});
    type('property-name', 'Lindenhof');
    type('address-street', 'Lindenstraße');
    type('address-house-number', '12');
    type('address-zip-code', '10969');
    type('address-city', 'Berlin');

    const component = fixture.componentInstance as unknown as {
      form: { controls: { responsibleUserId: { setValue(v: number): void } } };
      users(): { id: number }[];
    };
    expect(component.users().map((u) => u.id)).toEqual([3]);
    component.form.controls.responsibleUserId.setValue(3);
    await submit();

    expect(api.invoke).toHaveBeenCalledWith(createProperty, {
      body: expect.objectContaining({ responsibleUserId: 3 }),
    });
    expect(element.querySelector('[data-testid="property-responsible"]')).not.toBeNull();
  });
});
