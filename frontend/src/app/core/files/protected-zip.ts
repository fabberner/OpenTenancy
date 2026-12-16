/** Signature of the first entry of a ZIP file. */
const LOCAL_FILE_HEADER = [0x50, 0x4b, 0x03, 0x04];

/** Whether the first entry of a ZIP file is encrypted (bit 0 of its flags), so the import needs a password. */
export async function isProtectedZip(file: Blob): Promise<boolean> {
  const head = new Uint8Array(await file.slice(0, 8).arrayBuffer());
  return (
    head.length === 8 &&
    LOCAL_FILE_HEADER.every((byte, i) => head[i] === byte) &&
    (head[6] & 1) === 1
  );
}
