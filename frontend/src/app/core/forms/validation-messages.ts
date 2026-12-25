import { ValidationErrors, ValidatorFn } from '@angular/forms';

/** Translation key and parameters for the first error of a control. */
export interface ValidationMessage {
  readonly key: string;
  readonly params?: Record<string, unknown>;
}

/** Server constraint names (Bean Validation) mapped to translation keys. */
const SERVER_CODES: Record<string, string> = {
  NotBlank: 'validation.required',
  NotNull: 'validation.required',
  NotEmpty: 'validation.required',
  Size: 'validation.size',
  Min: 'validation.outOfRange',
  Max: 'validation.outOfRange',
  DecimalMin: 'validation.outOfRange',
  DecimalMax: 'validation.outOfRange',
  Positive: 'validation.outOfRange',
  Email: 'validation.email',
  Pattern: 'validation.invalid',
  Digits: 'validation.invalid',
  Unique: 'validation.unique',
  ValidZipCode: 'validation.zipCode',
  PlausibleYear: 'validation.outOfRange',
  AreaRequiredForType: 'validation.required',
  SubsidyBindingDate: 'validation.subsidyBindingDate',
  AfterBindingEnd: 'validation.afterBindingEnd',
  HalfSteps: 'validation.halfSteps',
  RequiredNameForKind: 'validation.required',
  ValidIban: 'validation.iban',
  ValidPeriod: 'validation.period',
  Past: 'validation.past',
  OneCurrentAddress: 'validation.oneCurrentAddress',
  ShareAtMostOne: 'validation.shareAtMostOne',
  NoOverlap: 'validation.ownershipOverlap',
  OneRecipientPerUnit: 'validation.oneRecipientPerUnit',
  UnitOwnershipOnly: 'validation.unitOwnershipOnly',
  ContactExists: 'validation.selectContact',
  RetentionNotShortened: 'validation.retentionNotShortened',
  UnitOfProperty: 'validation.invalid',
  UnitLeased: 'validation.unitLeased',
  TenantRequired: 'validation.tenantRequired',
  RentTermsBeforeStart: 'validation.rentTermsOutsideLease',
  RentTermsAfterEnd: 'validation.rentTermsOutsideLease',
  WithinLeasePeriod: 'validation.withinLeasePeriod',
  DuplicateComponent: 'validation.duplicateComponent',
  OtherNeedsDescription: 'validation.required',
  InitialRentTerm: 'validation.invalid',
  PropertyExists: 'validation.required',
  LeaseActive: 'validation.leaseActive',
  AboveIndexChange: 'validation.aboveIndexChange',
  AboveCappingLimit: 'validation.aboveCappingLimit',
  AboveCurrentRent: 'validation.aboveCurrentRent',
  IndexValueMissing: 'validation.indexValueMissing',
  IndexBaseMissing: 'validation.indexBaseMissing',
  OneYearUnchanged: 'validation.oneYearUnchanged',
  TooEarly: 'validation.increaseTooEarly',
  AfterLeaseEnd: 'validation.afterLeaseEnd',
  StepRequiresSteppedRent: 'validation.stepRequiresSteppedRent',
  StepNotInFuture: 'validation.stepNotInFuture',
  RentTypeMismatch: 'validation.invalid',
  CappingLimit: 'validation.invalid',
  CostTypeExists: 'validation.required',
  CostTypeInactive: 'validation.costTypeInactive',
  MixedOnlyInRules: 'allocation.mixed.invalid',
  MixedPartCount: 'allocation.mixed.invalid',
  MixedPartKey: 'allocation.mixed.invalid',
  MixedPartDuplicate: 'allocation.mixed.invalid',
  MixedPartPercent: 'allocation.mixed.invalid',
  MixedPartSum: 'allocation.mixed.invalid',
  CostTypeInOnePosition: 'statementPositions.twice',
  CoverageRange: 'statementChecks.coverageRange',
  AfterCurrentVersion: 'houseRules.afterCurrent',
  AtMostGross: 'bills.validation.atMostGross',
  MaintenanceOnly: 'bills.validation.maintenanceOnly',
  BelowAcquisitionCost: 'taxOverview.depreciation.belowAcquisitionCost',
  AtMostApportionable: 'bills.validation.atMostApportionable',
  DocumentOfProperty: 'validation.invalid',
  OneScope: 'validation.invalid',
  PaymentExists: 'validation.invalid',
  MonotonicReading: 'meters.validation.monotonic',
  UnusualConsumption: 'requests.readings.unusualRefused',
  WithinMeterPeriod: 'meters.validation.withinPeriod',
  OnePlace: 'validation.required',
  MoveInOrOut: 'validation.invalid',
  MeterOfLease: 'validation.invalid',
  StatementPeriod: 'statements.validation.period',
  PerSquareMeterOrPercentage: 'bulk.validation.perSquareMeterOrPercentage',
  MaxItems: 'bulk.validation.maxItems',
  TargetExists: 'validation.invalid',
  Date: 'validation.invalid',
  Decimal: 'validation.invalid',
  Invalid: 'validation.invalid',
  LeaseOfRun: 'validation.invalid',
  UserExists: 'validation.invalid',
  OneReference: 'validation.invalid',
  ComponentOfPlace: 'tickets.validation.componentOfPlace',
  PastOrPresent: 'validation.notInFuture',
  NotBeforeSending: 'statements.posting.notBeforeSending',
  TicketOfProperty: 'tickets.validation.ticketOfProperty',
  TicketExists: 'validation.invalid',
  UnknownPlaceholder: 'letters.templates.unknownPlaceholder',
  ShippedCategory: 'validation.invalid',
  OneRecipient: 'validation.invalid',
  LeaseContract: 'validation.leaseContract',
  LeaseOfProperty: 'validation.invalid',
  LeaseEnd: 'validation.invalid',
  MoveOutOnly: 'validation.invalid',
  Signature: 'validation.invalid',
  DocumentOfLease: 'validation.invalid',
  LeaseExists: 'validation.invalid',
  UnitOfLease: 'validation.invalid',
  BuildingOfLease: 'validation.invalid',
  OneDebtor: 'validation.invalid',
  UnitAccountExists: 'validation.invalid',
  BudgetYear: 'condominium.validation.budgetYear',
  ReserveOfCommunity: 'validation.invalid',
  KeyBasis: 'condominium.validation.keyBasis',
  AfterAccountStart: 'condominium.validation.afterAccountStart',
  BankAccountExists: 'validation.invalid',
  AfterResolution: 'condominium.validation.afterResolution',
  NotRepresented: 'meetings.validation.notRepresented',
  OwnerOfUnit: 'meetings.validation.ownerOfUnit',
  ProxyHolder: 'meetings.validation.proxyHolder',
  OneEffect: 'validation.invalid',
  BudgetOfCommunity: 'validation.invalid',
  StatementOfCommunity: 'validation.invalid',
  KeyOfCommunity: 'validation.invalid',
  OwnerOfCommunity: 'meetings.validation.ownerOfCommunity',
  PhoneNumber: 'validation.phone',
  PersonName: 'validation.personName',
  HouseNumber: 'validation.houseNumber',
  PlausibleBirthDate: 'validation.birthDate',
  CreditorId: 'directDebit.creditorId.invalid',
  Iban: 'validation.iban',
  Bic: 'validation.bic',
  ExportPassword: 'validation.exportPassword',
  CollectionDate: 'directDebit.validation.collectionDate',
  NoLines: 'directDebit.runs.noLines',
  NotSuspended: 'validation.invalid',
  NotCreated: 'validation.invalid',
};

/** Message for client-side validators and for server errors set by `applyServerErrors`. */
export function validationMessage(errors: ValidationErrors | null): ValidationMessage | null {
  if (!errors) {
    return null;
  }
  if (errors['required'] || errors['notBlank']) {
    return { key: 'validation.required' };
  }
  if (errors['minlength']) {
    return { key: 'validation.minLength', params: { min: errors['minlength'].requiredLength } };
  }
  if (errors['maxlength']) {
    return { key: 'validation.maxLength', params: { max: errors['maxlength'].requiredLength } };
  }
  if (errors['min']) {
    return { key: 'validation.min', params: { min: errors['min'].min } };
  }
  if (errors['max']) {
    return { key: 'validation.max', params: { max: errors['max'].max } };
  }
  if (errors['email']) {
    return { key: 'validation.email' };
  }
  if (errors['phone']) {
    return { key: 'validation.phone' };
  }
  if (errors['personName']) {
    return { key: 'validation.personName' };
  }
  if (errors['houseNumber']) {
    return { key: 'validation.houseNumber' };
  }
  if (errors['birthDate']) {
    return { key: 'validation.birthDate' };
  }
  if (errors['bic']) {
    return { key: 'validation.bic' };
  }
  if (errors['exportPassword']) {
    return { key: 'validation.exportPassword' };
  }
  if (errors['vatId']) {
    return { key: 'validation.vatId' };
  }
  if (errors['idCardNumber']) {
    return { key: 'validation.idCardNumber' };
  }
  if (errors['zipCode']) {
    return { key: 'validation.zipCode' };
  }
  if (errors['iban']) {
    return { key: 'validation.iban' };
  }
  if (errors['period']) {
    return { key: 'validation.period' };
  }
  if (errors['past']) {
    return { key: 'validation.past' };
  }
  if (errors['halfSteps']) {
    return { key: 'validation.halfSteps' };
  }
  if (errors['integer']) {
    return { key: 'validation.integer' };
  }
  if (errors['shareAtMostOne']) {
    return { key: 'validation.shareAtMostOne' };
  }
  if (errors['selectContact']) {
    return { key: 'validation.selectContact' };
  }
  if (errors['retentionNotShortened']) {
    return { key: 'validation.retentionNotShortened' };
  }
  if (errors['decimals']) {
    return { key: 'validation.decimals', params: { max: errors['decimals'].max } };
  }
  if (errors['integerDigits']) {
    return { key: 'validation.integerDigits', params: { max: errors['integerDigits'].max } };
  }
  if (errors['afterBindingEnd']) {
    return { key: 'validation.afterBindingEnd' };
  }
  if (typeof errors['server'] === 'string') {
    return { key: SERVER_CODES[errors['server']] ?? 'validation.invalid' };
  }
  return { key: 'validation.invalid' };
}

/** Like `Validators.required`, but also rejects text consisting of whitespace only. */
export const notBlank: ValidatorFn = (control) =>
  typeof control.value === 'string' && control.value.trim() === '' ? { notBlank: true } : null;

/** At most `max` digits before the decimal point, like the backend's @Digits(integer = max) (requirement 121). */
export function maxIntegerDigits(max: number): ValidatorFn {
  return (control) => {
    const value = control.value as number | null;
    if (value === null || value === undefined || Number.isNaN(value)) {
      return null;
    }
    const digits = Math.trunc(Math.abs(value)).toString().length;
    return digits > max ? { integerDigits: { max } } : null;
  };
}

/** At most `max` decimal places (e.g. areas with two decimals, like the backend's @Digits). */
export function maxDecimals(max: number): ValidatorFn {
  return (control) => {
    const value = control.value as number | null;
    if (value === null || value === undefined || Number.isNaN(value)) {
      return null;
    }
    const decimals = (String(value).split('.')[1] ?? '').length;
    return decimals > max ? { decimals: { max } } : null;
  };
}

/** A whole number (e.g. the parts of a share), like the backend's integer fields. */
export const wholeNumber: ValidatorFn = (control) => {
  const value = control.value as number | null;
  if (value === null || value === undefined || Number.isNaN(value)) {
    return null;
  }
  return Number.isInteger(value) ? null : { integer: true };
};

/** Multiples of 0.5, e.g. 2.5 rooms (like the backend's @HalfSteps). */
export const halfSteps: ValidatorFn = (control) => {
  const value = control.value as number | null;
  if (value === null || value === undefined || Number.isNaN(value)) {
    return null;
  }
  return Number.isInteger(value * 2) ? null : { halfSteps: true };
};

/**
 * Group validator: `validFrom` is not after `validTo` (dates as ISO strings, like the backend's
 * @ValidPeriod). The error is set at `validTo`.
 */
export const validPeriod: ValidatorFn = (group) => {
  const from = group.get('validFrom');
  const to = group.get('validTo');
  if (!from || !to) {
    return null;
  }
  const invalid = !!from.value && !!to.value && (from.value as string) > (to.value as string);
  const others = Object.fromEntries(
    Object.entries(to.errors ?? {}).filter(([key]) => key !== 'period'),
  );
  if (invalid) {
    to.setErrors({ ...others, period: true });
  } else {
    to.setErrors(Object.keys(others).length ? others : null);
  }
  return null;
};

/** A date (ISO string) before today, like the backend's @Past. */
export const pastDate: ValidatorFn = (control) => {
  const value = control.value as string | null;
  return value && value >= new Date().toISOString().slice(0, 10) ? { past: true } : null;
};

/** Empty or the trimmed value matches `pattern` completely; otherwise the error `key`. */
function matching(pattern: RegExp, key: string): ValidatorFn {
  return (control) => {
    const value = ((control.value as string | null) ?? '').trim();
    return value === '' || pattern.test(value) ? null : { [key]: true };
  };
}

/** The pattern of an email address, the same as the backend's EmailAddress. */
const EMAIL_ADDRESS = /^[^@\s]+@([^@\s.]+\.)+[^@\s.]{2,}$/;

/** Whether the trimmed value is an email address, for forms without validators; an empty value is none. */
export function isEmailAddress(value: string): boolean {
  return EMAIL_ADDRESS.test(value.trim());
}

/**
 * An email address with a domain and a top-level domain (stricter than `Validators.email`, which accepts "a@b"); same
 * pattern as the backend's EmailAddress.
 */
export const emailAddress = matching(EMAIL_ADDRESS, 'email');

/**
 * First or last name: letters, separated by spaces, hyphens, apostrophes or dots ("Jean-Luc", "O'Brien",
 * "von der Heide", "Hans J."); same pattern as the backend's @PersonName.
 */
export const personName = matching(/^[\p{L}\p{M}]+([ '’.-]+[\p{L}\p{M}]+)*\.?$/u, 'personName');

/** Starts with a digit, then digits, letters, spaces and . / - ("12a", "12-14", "3/1"); like @HouseNumber. */
export const houseNumber = matching(/^\d[\d\p{L} ./-]*$/u, 'houseNumber');

/** BIC with 8 or 11 characters, case-insensitive (the form sends it in upper case). */
/** A VAT identification number such as "DE 123 456 789"; same pattern as the backend (requirement 182). */
export const vatId = matching(/^[A-Za-z]{2}[0-9A-Za-z+*. ]{2,22}$/, 'vatId');

export const bic = matching(/^[A-Za-z]{6}[A-Za-z0-9]{2}([A-Za-z0-9]{3})?$/, 'bic');

/** Identity card or passport number: 5 to 20 letters and digits; spaces are ignored. */
export const idCardNumber: ValidatorFn = (control) => {
  const value = ((control.value as string | null) ?? '').replace(/\s/g, '');
  return value === '' || /^[A-Za-z0-9]{5,20}$/.test(value) ? null : { idCardNumber: true };
};

/** Earliest accepted date of birth, like the backend's @PlausibleBirthDate. */
export const EARLIEST_BIRTH_DATE = '1900-01-01';

/** A date of birth (ISO string) not before 1900 – catches typing errors like "0198". */
export const birthDate: ValidatorFn = (control) => {
  const value = control.value as string | null;
  return value && value < EARLIEST_BIRTH_DATE ? { birthDate: true } : null;
};
