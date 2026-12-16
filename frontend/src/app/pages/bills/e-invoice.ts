import { Api, EInvoiceProposalResponse, getDocumentEInvoice, readEInvoice } from '../../api';
import { problemOf } from '../../core/forms/problem';
import type { BillPrefill, PrefillSource } from './bill-dialog';

/** Files that may be e-invoices: XML, or PDF with an embedded XML (requirement 182). */
export function maybeEInvoice(file: { name: string; type?: string }): boolean {
  return /\.(xml|pdf)$/i.test(file.name) || /(xml|pdf)$/i.test(file.type ?? '');
}

/**
 * Reads the file as XRechnung or ZUGFeRD invoice; null if it is no readable e-invoice (requirement 182, decision
 * 516). Other errors are passed on.
 */
export async function readEInvoiceFile(
  api: Api,
  file: Blob,
): Promise<EInvoiceProposalResponse | null> {
  try {
    return await api.invoke(readEInvoice, { body: { file } });
  } catch (error) {
    if (problemOf(error)?.errors?.[0]?.code === 'EInvoice') {
      return null;
    }
    throw error;
  }
}

/** The proposal for a stored document, or null if it is no readable e-invoice. */
export async function readEInvoiceDocument(
  api: Api,
  id: number,
): Promise<EInvoiceProposalResponse | null> {
  try {
    return await api.invoke(getDocumentEInvoice, { id });
  } catch (error) {
    if (problemOf(error)?.errors?.[0]?.code === 'EInvoice') {
      return null;
    }
    throw error;
  }
}

/** The values of the bill dialog from an e-invoice; read values and suggestions are marked (decision 518). */
export function eInvoicePrefill(p: EInvoiceProposalResponse): BillPrefill {
  const read: PrefillSource = 'eInvoice';
  const suggested: PrefillSource = 'suggested';
  return {
    ...(p.invoiceNumber ? { invoiceNumber: p.invoiceNumber.slice(0, 100) } : {}),
    ...(p.invoiceDate ? { invoiceDate: p.invoiceDate } : {}),
    ...(p.servicePeriodFrom && p.servicePeriodTo
      ? { servicePeriodFrom: p.servicePeriodFrom, servicePeriodTo: p.servicePeriodTo }
      : {}),
    ...(p.grossAmount ? { grossAmount: p.grossAmount } : {}),
    ...(p.laborCost ? { laborCost: p.laborCost } : {}),
    ...(p.vendorContactId
      ? { vendor: { id: p.vendorContactId, displayName: p.vendorName ?? '' } }
      : {}),
    ...(p.costTypeId ? { costTypeId: p.costTypeId } : {}),
    ...(p.buildingId ? { buildingId: p.buildingId } : {}),
    ...(p.unitId ? { unitId: p.unitId } : {}),
    ...(p.ticketId ? { ticketId: p.ticketId } : {}),
    ...(p.serviceContractId ? { serviceContractId: p.serviceContractId } : {}),
    ...(p.apportionable === false ? { apportionable: false } : {}),
    ...(p.lines.length === 1 && p.lines[0].name
      ? { description: p.lines[0].name.slice(0, 2000) }
      : {}),
    sources: {
      ...(p.invoiceNumber ? { invoiceNumber: read } : {}),
      ...(p.invoiceDate ? { invoiceDate: read } : {}),
      ...(p.grossAmount ? { grossAmount: read } : {}),
      ...(p.vendorContactId ? { vendor: suggested } : {}),
      ...(p.propertyId ? { propertyId: suggested } : {}),
      ...(p.costTypeId ? { costTypeId: suggested } : {}),
    },
  };
}

/** "Lieferantenstraße 20a" → street and house number; without a number the whole line is the street. */
export function splitStreet(line: string): { street: string; houseNumber?: string } {
  const match = /^(.*?)\s+(\d+\s*[a-zA-Z]?(?:\s*[-/]\s*\d+\s*[a-zA-Z]?)?)$/.exec(line.trim());
  return match ? { street: match[1], houseNumber: match[2] } : { street: line.trim() };
}
