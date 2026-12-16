/**
 * A small one-page PDF with a text layer (Helvetica, WinAnsi), e.g. a letter whose text the full-text search reads
 * (requirement 167). Only for tests and screenshots: lines are plain text without special characters beyond Latin-1.
 */
export function textPdf(name: string, lines: readonly string[]) {
  const escapeText = (line: string) =>
    line
      .replaceAll('\\', String.raw`\\`)
      .replaceAll('(', String.raw`\(`)
      .replaceAll(')', String.raw`\)`);
  const content = [
    'BT',
    '/F1 12 Tf',
    '14 TL',
    '72 760 Td',
    ...lines.map((line) => `(${escapeText(line)}) '`),
    'ET',
  ].join('\n');
  const objects = [
    '<< /Type /Catalog /Pages 2 0 R >>',
    '<< /Type /Pages /Kids [3 0 R] /Count 1 >>',
    '<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Resources << /Font << /F1 5 0 R >> >> /Contents 4 0 R >>',
    `<< /Length ${Buffer.byteLength(content, 'latin1')} >>\nstream\n${content}\nendstream`,
    '<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>',
  ];
  let pdf = '%PDF-1.4\n';
  const offsets: number[] = [];
  objects.forEach((object, index) => {
    offsets.push(Buffer.byteLength(pdf, 'latin1'));
    pdf += `${index + 1} 0 obj\n${object}\nendobj\n`;
  });
  const xref = Buffer.byteLength(pdf, 'latin1');
  pdf += `xref\n0 ${objects.length + 1}\n0000000000 65535 f \n`;
  pdf += offsets.map((offset) => `${String(offset).padStart(10, '0')} 00000 n \n`).join('');
  pdf += `trailer\n<< /Size ${objects.length + 1} /Root 1 0 R >>\nstartxref\n${xref}\n%%EOF\n`;
  return { name, mimeType: 'application/pdf', buffer: Buffer.from(pdf, 'latin1') };
}

/** The contractor's report of the screenshots and tests: found by "Wasserschaden" although its file name says nothing. */
export const WATER_DAMAGE_REPORT = textPdf('Scan_0042.pdf', [
  'Sanitaer Krueger GmbH - Bericht',
  '',
  'Wohnanlage Lindenhof, Lindenstrasse 12',
  'Wasserschaden im Keller festgestellt: Leitung hinter dem Heizungsraum undicht.',
  'Trocknung veranlasst, Reparatur der Leitung am 08.12.2026.',
]);
