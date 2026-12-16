import type { InspectionResponse } from '../../api/models/inspection-response';

/** Statuses of an inspection (requirement 175); WITHOUT_PROOF is a filter only. */
export const INSPECTION_STATUSES = ['OVERDUE', 'DUE', 'PLANNED', 'WITHOUT_PROOF'] as const;
export type InspectionStatus = InspectionResponse['status'];

/** Icon of a status, so it is not told by color alone. */
export function inspectionIcon(status: InspectionStatus): string {
  switch (status) {
    case 'OVERDUE':
      return 'error';
    case 'DUE':
      return 'schedule';
    default:
      return 'event_available';
  }
}

/** The name of an inspection made from the catalogue in the UI language, otherwise as entered. */
export function catalogueName(
  kind: string | undefined,
  translate: (key: string) => string,
): string | null {
  if (!kind || kind === 'MAINTENANCE') {
    return null;
  }
  return translate('inspections.catalogue.' + kind);
}
