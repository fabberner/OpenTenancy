import { appFileChannel, handToApp } from '../../core/files/app-files';
import { Api, DocumentResponse, downloadDocument } from '../../api';
import { formatDateTime } from '../../core/format';

export type DocumentCategory = DocumentResponse['category'];

/** Categories in the order of the selection (domain model, DocumentCategory). */
export const DOCUMENT_CATEGORIES: readonly DocumentCategory[] = [
  'CONTRACT',
  'BILL',
  'LETTER',
  'STATEMENT',
  'PLAN',
  'PICTURE',
  'PROTOCOL',
  'CERTIFICATE',
  'ENERGY_CERTIFICATE',
  'HOUSE_RULES',
  'INSURANCE',
  'HOUSING_ENTITLEMENT',
  'CONFIRMATION',
  'PROOF',
  'CORRESPONDENCE',
  'OTHER',
];

/** Categories with a validity that matters (renewal reminder or WBS check, requirement 047). */
export const VALIDITY_CATEGORIES: readonly DocumentCategory[] = [
  'ENERGY_CERTIFICATE',
  'INSURANCE',
  'HOUSING_ENTITLEMENT',
];

/** Maximum size of one file, as in the backend (requirement 005). */
export const MAX_DOCUMENT_BYTES = 20 * 1024 * 1024;

// XML only as e-invoice of the category BILL (requirement 182); the backend checks the category.
const EXTENSIONS = ['pdf', 'jpg', 'jpeg', 'png', 'webp', 'heic', 'heif', 'docx', 'xlsx', 'xml'];

/** Value of the file input's `accept` attribute. */
export const DOCUMENT_ACCEPT = EXTENSIONS.map((extension) => `.${extension}`).join(',');

/** Problem the backend would report for this file, checked before uploading it. */
export function fileProblem(file: File): 'FileType' | 'FileSize' | null {
  const extension = file.name.includes('.') ? file.name.split('.').pop()!.toLowerCase() : '';
  if (!EXTENSIONS.includes(extension)) {
    return 'FileType';
  }
  if (file.size === 0 || file.size > MAX_DOCUMENT_BYTES) {
    return 'FileSize';
  }
  return null;
}

/** PDFs and common images are opened in a new tab, everything else is downloaded. */
export function previewable(mimeType: string): boolean {
  return ['application/pdf', 'image/jpeg', 'image/png', 'image/webp'].includes(mimeType);
}

/** "820 KB" or "1.4 MB" in the notation of the UI language. */
export function formatFileSize(bytes: number, language: string): string {
  const megabytes = bytes / (1024 * 1024);
  if (megabytes >= 1) {
    return new Intl.NumberFormat(language, {
      style: 'unit',
      unit: 'megabyte',
      maximumFractionDigits: 1,
    }).format(megabytes);
  }
  return new Intl.NumberFormat(language, {
    style: 'unit',
    unit: 'kilobyte',
    maximumFractionDigits: 0,
  }).format(Math.max(1, Math.round(bytes / 1024)));
}

/** Date and time of an instant in Europe/Berlin (AGENTS.md: timestamps are shown in Berlin time). */
export function formatInstant(value: string, language: string): string {
  return formatDateTime(value, language);
}

/** How long a preview or download link stays valid in the browser. */
const OBJECT_URL_LIFETIME_MS = 60_000;

/**
 * Downloads the file with the user's token; PDFs and images open in a new tab, other files are saved. The tab is
 * opened before loading, so popup blockers accept it as a reaction to the click. In the apps, the system's preview or
 * share menu (decision 353). Throws if loading fails.
 */
export async function openDocumentFile(
  api: Api,
  document: Pick<DocumentResponse, 'id' | 'mimeType' | 'fileName'>,
): Promise<void> {
  const app = appFileChannel();
  if (app) {
    // The apps show the file themselves (decision 353): no tab, no download link.
    const content = await api.invoke(downloadDocument, { id: document.id });
    await handToApp(app, new Blob([content], { type: document.mimeType }), document.fileName);
    return;
  }
  const tab = previewable(document.mimeType) ? window.open('', '_blank') : null;
  try {
    const content = await api.invoke(downloadDocument, { id: document.id });
    const url = URL.createObjectURL(new Blob([content], { type: document.mimeType }));
    if (tab) {
      tab.location.href = url;
    } else {
      const link = window.document.createElement('a');
      link.href = url;
      link.download = document.fileName;
      link.click();
    }
    setTimeout(() => URL.revokeObjectURL(url), OBJECT_URL_LIFETIME_MS);
  } catch (error) {
    tab?.close();
    throw error;
  }
}
