import { addressValue, createAddressForm, formatAddress } from './address-form';

describe('address form', () => {
  it('requires street, house number, postal code and city and defaults to Germany', () => {
    const form = createAddressForm();

    expect(form.controls.countryCode.value).toBe('DE');
    expect(form.controls.street.hasError('required')).toBe(true);
    expect(form.controls.zipCode.hasError('required')).toBe(true);
    expect(form.controls.addressSupplement.valid).toBe(true);
  });

  it('checks German postal codes and accepts other countries', () => {
    const form = createAddressForm();
    form.controls.zipCode.setValue('1010');
    expect(form.controls.zipCode.hasError('zipCode')).toBe(true);

    form.controls.countryCode.setValue('AT');
    expect(form.controls.zipCode.valid).toBe(true);

    form.controls.countryCode.setValue('DE');
    expect(form.controls.zipCode.hasError('zipCode')).toBe(true);
    form.controls.zipCode.setValue('10969');
    expect(form.controls.zipCode.valid).toBe(true);
  });

  it('returns a trimmed address without an empty supplement', () => {
    const form = createAddressForm({
      street: ' Lindenstraße ',
      houseNumber: '12 ',
      addressSupplement: '  ',
      zipCode: '10969',
      city: 'Berlin',
      countryCode: 'de',
    });

    expect(addressValue(form)).toEqual({
      street: 'Lindenstraße',
      houseNumber: '12',
      zipCode: '10969',
      city: 'Berlin',
      countryCode: 'DE',
    });
  });

  it('formats an address in one line, with the country only outside Germany', () => {
    const address = { street: 'Ring', houseNumber: '1', zipCode: '1010', city: 'Wien' };
    expect(formatAddress({ ...address, countryCode: 'AT' })).toBe('Ring 1, 1010 Wien, AT');
    expect(formatAddress({ ...address, countryCode: 'DE' })).toBe('Ring 1, 1010 Wien');
    expect(formatAddress(null)).toBe('');
  });
});
