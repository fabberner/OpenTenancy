import {
  Api,
  PortalDocumentResponse,
  PortalTicketResponse,
  downloadPortalDocument,
} from '../../api';
import { saveFile } from '../../core/files/save-file';

/** Saves a shared document under its name. */
export async function downloadShared(api: Api, document: PortalDocumentResponse): Promise<void> {
  const content = await api.invoke(downloadPortalDocument, { id: document.id });
  saveFile(content, document.fileName);
}

/** Damage reports that are not done or cancelled. */
export function isOpen(ticket: PortalTicketResponse): boolean {
  return ticket.status !== 'DONE' && ticket.status !== 'CANCELLED';
}

/** Where the damage is: the unit, or the building for common areas. */
export function place(ticket: PortalTicketResponse): string {
  return ticket.unitName ?? ticket.buildingName ?? ticket.propertyName;
}

/** Icon of a document category in the portal lists. */
export function documentIcon(category: PortalDocumentResponse['category']): string {
  switch (category) {
    case 'STATEMENT':
      return 'receipt_long';
    case 'LETTER':
      return 'mail';
    case 'CONTRACT':
      return 'contract';
    case 'PICTURE':
      return 'image';
    default:
      return 'description';
  }
}
