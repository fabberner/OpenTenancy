import { isProtectedZip } from './protected-zip';

describe('isProtectedZip', () => {
  const zip = (flags: number) => new Blob([new Uint8Array([0x50, 0x4b, 3, 4, 51, 0, flags, 0, 9])]);

  it('reads the encryption flag of the first entry', async () => {
    expect(await isProtectedZip(zip(0x09))).toBe(true);
    expect(await isProtectedZip(zip(0x08))).toBe(false);
  });

  it('is false for other and short files', async () => {
    expect(await isProtectedZip(new Blob(['not a zip file']))).toBe(false);
    expect(await isProtectedZip(new Blob(['PK']))).toBe(false);
  });
});
