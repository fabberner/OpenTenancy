import { FieldChangeResponse } from '../../api';
import { formatDate, formatDateTime, formatMoney } from '../../core/format';

type Translate = (key: string, params?: Record<string, unknown>) => string;

/** Translations of enum values, by `table.column` (requirement 124); other values are shown in words. */
const ENUMS: Readonly<Record<string, string>> = {
  'unit.type': 'units.types.',
  'contact.kind': 'contacts.kinds.',
  'contact.salutation': 'contacts.salutations.',
  'contact_address.type': 'contacts.addressTypes.',
  'lease.usage': 'leases.usages.',
  'lease.rent_type': 'leases.rentTypes.',
  'lease.rent_due_rule': 'leases.rentDue.choices.',
  'lease_party.role': 'leases.roles.',
  'charge.type': 'charges.types.',
  'charge.origin': 'charges.origins.',
  'charge.rent_component_type': 'leases.components.',
  'deposit.type': 'leases.depositTypes.',
  'heating_setup.system': 'heating.systems.',
  'heating_setup.fuel': 'heating.fuels.',
  'heating_setup.heating_meter_type': 'heating.meterTypes.',
  'community.voting_principle': 'condominium.principles.',
  'management_fee.unit_type': 'ownerStatements.unitTypes.',
};

/** Amounts in euro. */
const MONEY = new Set([
  'amount',
  'current_base_rent',
  'new_base_rent',
  'max_base_rent',
  'monthly_net_amount',
  'returned_amount',
]);

/** References to contacts stay numbers (decision 85). */
const CONTACT_REFERENCES = new Set(['contact_id', 'owner_contact_id', 'vendor_contact_id']);

/** Fields that say nothing to users: the record's own id (requirement 124). */
const HIDDEN = new Set(['id']);

/** The changes to show: without the record's id. */
export function visibleChanges(changes: readonly FieldChangeResponse[]): FieldChangeResponse[] {
  return changes.filter((c) => !HIDDEN.has(c.field));
}

/** The label of a column as in the forms ("Rent", "Valid from"); unknown columns in words. */
export function fieldLabel(field: string, t: Translate): string {
  const key = `audit.fields.${field}`;
  const label = t(key);
  return label === key ? humanize(field) : label;
}

/**
 * A value of the audit log as text (requirement 124): masked values as described by the database rules, references
 * by name, enums, money, dates and yes/no as in the forms.
 */
export function formatAuditValue(
  value: FieldChangeResponse['oldValue'],
  t: Translate,
  context: { table?: string; field?: string; label?: string; language?: string } = {},
): string {
  if (value === null || value === undefined) {
    return '–';
  }
  if (typeof value === 'object' && !Array.isArray(value)) {
    const masked = value as { masked?: string; last4?: string; length?: number };
    switch (masked.masked) {
      case 'MASK':
        return t('audit.masked');
      case 'LAST4':
        return `…${masked.last4 ?? ''}`;
      case 'LENGTH':
        return t('audit.length', { length: masked.length ?? 0 });
    }
    return JSON.stringify(value);
  }
  if (Array.isArray(value)) {
    return value.join(', ');
  }
  if (typeof value === 'boolean') {
    return t(value ? 'audit.yes' : 'audit.no');
  }
  const { table, field, label, language = 'en' } = context;
  if (label) {
    return label;
  }
  if (field && CONTACT_REFERENCES.has(field) && typeof value === 'number') {
    return t('audit.reference', { id: value });
  }
  if (field && MONEY.has(field) && typeof value === 'number') {
    return formatMoney(value, language);
  }
  if (typeof value === 'string') {
    const prefix = table && field ? ENUMS[`${table}.${field}`] : undefined;
    if (prefix) {
      const key = prefix + value;
      const translated = t(key);
      return translated === key ? words(value) : translated;
    }
    if (/^\d{4}-\d{2}-\d{2}$/.test(value)) {
      return formatDate(value, language);
    }
    if (/^\d{4}-\d{2}-\d{2}T/.test(value)) {
      return formatDateTime(value, language);
    }
    if (/^[A-Z][A-Z0-9_]+$/.test(value)) {
      return words(value);
    }
  }
  return String(value);
}

/** Column name in words, e.g. `id_card_number` → "Id card number". */
export function humanize(name: string): string {
  return words(name);
}

function words(value: string): string {
  const text = value.replaceAll('_', ' ').toLowerCase();
  return text.charAt(0).toUpperCase() + text.slice(1);
}
