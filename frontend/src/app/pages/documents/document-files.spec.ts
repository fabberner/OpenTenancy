import { Api } from '../../api';
import {
  fileProblem,
  formatFileSize,
  formatInstant,
  openDocumentFile,
  previewable,
} from './document-files';

describe('document files', () => {
  const file = (name: string, size: number) => new File([new Uint8Array(size)], name);

  it('accepts the allowed types up to 20 MB', () => {
    expect(fileProblem(file('Mietvertrag.PDF', 10))).toBeNull();
    expect(fileProblem(file('photo.heic', 10))).toBeNull();
    expect(fileProblem(file('list.xlsx', 20 * 1024 * 1024))).toBeNull();
  });

  it('rejects other types, empty and too large files', () => {
    expect(fileProblem(file('tool.exe', 10))).toBe('FileType');
    expect(fileProblem(file('README', 10))).toBe('FileType');
    expect(fileProblem(file('empty.pdf', 0))).toBe('FileSize');
    expect(fileProblem(file('large.pdf', 20 * 1024 * 1024 + 1))).toBe('FileSize');
  });

  it('previews PDFs and common images only', () => {
    expect(previewable('application/pdf')).toBe(true);
    expect(previewable('image/png')).toBe(true);
    expect(previewable('image/heic')).toBe(false);
    expect(
      previewable('application/vnd.openxmlformats-officedocument.wordprocessingml.document'),
    ).toBe(false);
  });

  it('formats sizes and upload times in the UI language and Berlin time', () => {
    expect(formatFileSize(1_468_006, 'en')).toBe('1.4 MB');
    expect(formatFileSize(1_468_006, 'de')).toBe('1,4 MB');
    expect(formatFileSize(839_680, 'en')).toBe('820 kB');
    expect(formatFileSize(10, 'en')).toBe('1 kB');
    expect(formatInstant('2026-11-18T22:30:00Z', 'de')).toBe('18.11.2026, 23:30');
  });

  it('hands a document to the app instead of opening a tab (decision 353)', async () => {
    const postMessage = vi.fn();
    const app = globalThis as { opentenancyFiles?: unknown };
    app.opentenancyFiles = { postMessage };
    const open = vi.spyOn(window, 'open');
    const api = { invoke: vi.fn().mockResolvedValue(new Blob(['%PDF'])) } as unknown as Api;
    try {
      await openDocumentFile(api, { id: 7, mimeType: 'application/pdf', fileName: 'Vertrag.pdf' });
      expect(JSON.parse(postMessage.mock.calls[0][0])).toEqual({
        name: 'Vertrag.pdf',
        type: 'application/pdf',
        data: btoa('%PDF'),
      });
      expect(open).not.toHaveBeenCalled();
    } finally {
      delete app.opentenancyFiles;
      open.mockRestore();
    }
  });
});
