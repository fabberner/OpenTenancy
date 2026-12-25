import { FormControl, FormGroup, Validators } from '@angular/forms';

import {
  bic,
  birthDate,
  emailAddress,
  halfSteps,
  houseNumber,
  idCardNumber,
  isEmailAddress,
  maxDecimals,
  maxIntegerDigits,
  notBlank,
  pastDate,
  personName,
  validPeriod,
  validationMessage,
  wholeNumber,
} from './validation-messages';

describe('validation messages', () => {
  it('has no message without errors', () => {
    expect(validationMessage(null)).toBeNull();
  });

  it('maps client-side validators with their parameters', () => {
    expect(validationMessage({ required: true })).toEqual({ key: 'validation.required' });
    expect(validationMessage({ notBlank: true })).toEqual({ key: 'validation.required' });
    expect(validationMessage({ maxlength: { requiredLength: 200, actualLength: 201 } })).toEqual({
      key: 'validation.maxLength',
      params: { max: 200 },
    });
    expect(validationMessage({ min: { min: 1, actual: 0 } })).toEqual({
      key: 'validation.min',
      params: { min: 1 },
    });
    expect(validationMessage({ email: true })).toEqual({ key: 'validation.email' });
  });

  it('maps server constraint codes and falls back to a generic message', () => {
    expect(validationMessage({ server: 'NotBlank' })).toEqual({ key: 'validation.required' });
    expect(validationMessage({ server: 'Size' })).toEqual({ key: 'validation.size' });
    expect(validationMessage({ server: 'SomethingNew' })).toEqual({ key: 'validation.invalid' });
    expect(validationMessage({ somethingElse: true })).toEqual({ key: 'validation.invalid' });
  });

  it('notBlank rejects whitespace only', () => {
    expect(new FormControl('  ', [notBlank]).errors).toEqual({ notBlank: true });
    expect(new FormControl(' a ', [notBlank]).errors).toBeNull();
    expect(new FormControl('', [Validators.required, notBlank]).hasError('required')).toBe(true);
  });

  it('maxIntegerDigits limits the digits before the decimal point (requirement 121)', () => {
    expect(new FormControl(9_999_999_999.99, [maxIntegerDigits(10)]).errors).toBeNull();
    expect(new FormControl(12_345_678_901, [maxIntegerDigits(10)]).errors).toEqual({
      integerDigits: { max: 10 },
    });
    expect(new FormControl(null, [maxIntegerDigits(10)]).errors).toBeNull();
    expect(validationMessage({ integerDigits: { max: 10 } })).toEqual({
      key: 'validation.integerDigits',
      params: { max: 10 },
    });
  });

  it('maxDecimals limits the decimal places', () => {
    expect(new FormControl(1.25, [maxDecimals(2)]).errors).toBeNull();
    expect(new FormControl(1.255, [maxDecimals(2)]).errors).toEqual({ decimals: { max: 2 } });
    expect(new FormControl(null, [maxDecimals(2)]).errors).toBeNull();
    expect(validationMessage({ decimals: { max: 2 } })).toEqual({
      key: 'validation.decimals',
      params: { max: 2 },
    });
  });

  it('maps the address and uniqueness errors', () => {
    expect(validationMessage({ zipCode: true })).toEqual({ key: 'validation.zipCode' });
    expect(validationMessage({ server: 'ValidZipCode' })).toEqual({ key: 'validation.zipCode' });
    expect(validationMessage({ server: 'Unique' })).toEqual({ key: 'validation.unique' });
  });

  it('wholeNumber accepts integers only', () => {
    expect(new FormControl(3, [wholeNumber]).errors).toBeNull();
    expect(new FormControl(null, [wholeNumber]).errors).toBeNull();
    expect(new FormControl(1.5, [wholeNumber]).errors).toEqual({ integer: true });
    expect(validationMessage({ integer: true })).toEqual({ key: 'validation.integer' });
  });

  it('maps the ownership server codes', () => {
    expect(validationMessage({ server: 'ShareAtMostOne' })).toEqual({
      key: 'validation.shareAtMostOne',
    });
    expect(validationMessage({ server: 'NoOverlap' })).toEqual({
      key: 'validation.ownershipOverlap',
    });
    expect(validationMessage({ server: 'ContactExists' })).toEqual({
      key: 'validation.selectContact',
    });
  });

  it('halfSteps accepts whole and half numbers only', () => {
    expect(new FormControl(2.5, [halfSteps]).errors).toBeNull();
    expect(new FormControl(3, [halfSteps]).errors).toBeNull();
    expect(new FormControl(2.3, [halfSteps]).errors).toEqual({ halfSteps: true });
    expect(new FormControl(null, [halfSteps]).errors).toBeNull();
    expect(validationMessage({ server: 'HalfSteps' })).toEqual({ key: 'validation.halfSteps' });
    expect(validationMessage({ server: 'AreaRequiredForType' })).toEqual({
      key: 'validation.required',
    });
  });

  it('validPeriod marks the end if it is before the start', () => {
    const form = new FormGroup(
      { validFrom: new FormControl('2020-01-01'), validTo: new FormControl('2019-12-31') },
      { validators: validPeriod },
    );
    expect(form.controls.validTo.errors).toEqual({ period: true });
    expect(form.valid).toBe(false);

    form.controls.validTo.setValue('2020-01-01');
    expect(form.controls.validTo.errors).toBeNull();
    form.controls.validTo.setValue('');
    expect(form.valid).toBe(true);
  });

  it('pastDate accepts only dates before today', () => {
    expect(new FormControl('1980-05-17', [pastDate]).errors).toBeNull();
    expect(new FormControl('2999-01-01', [pastDate]).errors).toEqual({ past: true });
    expect(new FormControl('', [pastDate]).errors).toBeNull();
    expect(validationMessage({ server: 'OneCurrentAddress' })).toEqual({
      key: 'validation.oneCurrentAddress',
    });
  });

  it('emailAddress needs a domain with a top-level domain, like the backend', () => {
    for (const valid of ['erika@example.com', 'erika.musterfrau+portal@mail.example.com', '']) {
      expect(new FormControl(valid, [emailAddress]).errors).toBeNull();
    }
    for (const invalid of [
      'erika@example',
      'erika@example.c',
      'erika example@example.com',
      'a@@b.de',
    ]) {
      expect(new FormControl(invalid, [emailAddress]).errors).toEqual({ email: true });
    }
  });

  it('isEmailAddress checks the same pattern on a plain value; empty is no address', () => {
    expect(isEmailAddress(' erika@mail.example.com ')).toBe(true);
    for (const invalid of ['', 'erika@example', 'erika@example.c', 'erika@example..com']) {
      expect(isEmailAddress(invalid)).toBe(false);
    }
  });

  it('personName accepts letters with separators, no digits', () => {
    for (const valid of [
      'Jean-Luc',
      "O'Brien",
      'O’Brien',
      'von der Heide',
      'Hans J.',
      'Zoë',
      'Łukasz',
    ]) {
      expect(new FormControl(valid, [personName]).errors).toBeNull();
    }
    for (const invalid of ['Muster1', 'M@x', '-Erika', 'Erika--']) {
      expect(new FormControl(invalid, [personName]).errors).toEqual({ personName: true });
    }
    expect(validationMessage({ personName: true })).toEqual({ key: 'validation.personName' });
    expect(validationMessage({ server: 'PersonName' })).toEqual({ key: 'validation.personName' });
  });

  it('houseNumber starts with a digit', () => {
    for (const valid of ['12', '12a', '12 a', '12-14', '3/1', '']) {
      expect(new FormControl(valid, [houseNumber]).errors).toBeNull();
    }
    for (const invalid of ['a', 'fünf', '-12', '12!']) {
      expect(new FormControl(invalid, [houseNumber]).errors).toEqual({ houseNumber: true });
    }
    expect(validationMessage({ server: 'HouseNumber' })).toEqual({ key: 'validation.houseNumber' });
  });

  it('bic has 8 or 11 characters', () => {
    expect(new FormControl('COBADEFFXXX', [bic]).errors).toBeNull();
    expect(new FormControl('cobadeff', [bic]).errors).toBeNull();
    expect(new FormControl('COBADE', [bic]).errors).toEqual({ bic: true });
    expect(validationMessage({ bic: true })).toEqual({ key: 'validation.bic' });
  });

  it('idCardNumber has 5 to 20 letters and digits, spaces ignored', () => {
    expect(new FormControl('L01X 00T47', [idCardNumber]).errors).toBeNull();
    expect(new FormControl('L01-X', [idCardNumber]).errors).toEqual({ idCardNumber: true });
    expect(new FormControl('X', [idCardNumber]).errors).toEqual({ idCardNumber: true });
  });

  it('birthDate is not before 1900', () => {
    expect(new FormControl('1900-01-01', [birthDate]).errors).toBeNull();
    expect(new FormControl('0198-05-17', [birthDate]).errors).toEqual({ birthDate: true });
    expect(validationMessage({ server: 'PlausibleBirthDate' })).toEqual({
      key: 'validation.birthDate',
    });
  });
});
