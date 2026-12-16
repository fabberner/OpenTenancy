// A stand-in for Paperless-ngx 3.x (requirement 163, ADR-050) for development, demo data, end-to-end tests and help
// screenshots: the REST endpoints OpenTenancy uses, in memory, with sample documents that match the demo data of
// organization A. Not Paperless-ngx: no OCR, no permissions; uploads (requirement 169) are consumed at once.
// POST /__reset restores the samples.
import { createHash } from "node:crypto";
import { createServer } from "node:http";
import { deflateSync } from "node:zlib";

const PORT = Number(process.env.PORT ?? 8010);
const TOKEN = process.env.PAPERLESS_TOKEN ?? "demo-paperless-token";
const API_VERSION = 10;

// --- Sample data -------------------------------------------------------------------------------------------------

function samples() {
  const tags = [
    { id: 1, name: "opentenancy" },
    { id: 2, name: "Wohnanlage Lindenhof" },
    { id: 3, name: "Ahornweg 5" },
    { id: 4, name: "Steuer" },
  ];
  const correspondents = [
    { id: 1, name: "Hausmeisterservice Schmidt GmbH" },
    { id: 2, name: "Max Mustermann" },
    { id: 3, name: "Bezirkskasse Musterstadt" },
    { id: 4, name: "Krüger Heizungsbau" },
    { id: 5, name: "Cloud Tools Inc." },
  ];
  const documentTypes = [
    { id: 1, name: "Rechnung" },
    { id: 2, name: "Brief" },
    { id: 3, name: "Bescheid" },
  ];
  const customFields = [
    { id: 1, name: "Rechnungsnummer", data_type: "string" },
    { id: 2, name: "Betrag", data_type: "monetary" },
  ];
  const documents = [
    doc(
      11,
      "Rechnung Hausmeisterdienst November 2026",
      "2026-11-28",
      1,
      1,
      [1, 2],
      [
        [1, "HS-2026-117"],
        [2, "EUR357.00"],
      ],
      [
        "Hausmeisterservice Schmidt GmbH · Werkstraße 8 · 12347 Berlin",
        "Rechnung HS-2026-117",
        "Wohnanlage Lindenhof, Lindenstraße 12",
        "Hausmeisterdienst November 2026",
        "Netto 300,00 EUR  ·  USt 19 % 57,00 EUR",
        "Gesamtbetrag 357,00 EUR",
      ],
    ),
    doc(
      12,
      "Schreiben Max Mustermann – Fahrradkeller",
      "2026-11-30",
      2,
      2,
      [1, 2],
      [],
      [
        "Max Mustermann · Lindenstraße 12 · 10969 Berlin",
        "Fahrradkeller",
        "Sehr geehrte Damen und Herren,",
        "der Fahrradkeller lässt sich seit einer Woche nicht mehr abschließen.",
        "Bitte veranlassen Sie die Reparatur des Schlosses.",
        "Mit freundlichen Grüßen, Max Mustermann",
      ],
    ),
    doc(
      13,
      "Grundsteuerbescheid 2027 Ahornweg 5",
      "2026-12-01",
      3,
      3,
      [1, 3, 4],
      [],
      [
        "Bezirkskasse Musterstadt",
        "Grundsteuerbescheid für das Kalenderjahr 2027",
        "Grundstück Ahornweg 5, 10115 Berlin",
        "Festgesetzte Grundsteuer: 1.912,00 EUR",
        "Fällig zu je einem Viertel am 15.2., 15.5., 15.8. und 15.11.",
      ],
    ),
    doc(
      14,
      "Rechnung Heizungswartung Lindenhof",
      "2026-12-02",
      4,
      1,
      [1],
      [
        [1, "HK-2026-311"],
        [2, "535.50"],
      ],
      [
        "Heizungsbau Krüger GmbH",
        "Rechnung HK-2026-311",
        "Wartung der Gasheizung, Wohnanlage Lindenhof",
        "Gesamtbetrag 535,50 EUR",
      ],
    ),
    doc(
      15,
      "Invoice software subscription",
      "2026-12-03",
      5,
      1,
      [1],
      [
        [1, "CT-88812"],
        [2, "USD120.00"],
      ],
      [
        "Cloud Tools Inc.",
        "Invoice CT-88812",
        "Annual subscription",
        "Total USD 120.00",
      ],
    ),
  ];
  // A new mark per reset makes every file new for OpenTenancy, so repeated test runs are not taken as copies.
  const mark = `${Date.now()}-${Math.random().toString(36).slice(2)}`;
  return {
    tags,
    correspondents,
    documentTypes,
    customFields,
    documents,
    tasks: {},
    nextId: 100,
    mark,
  };
}

function doc(
  id,
  title,
  created,
  correspondent,
  documentType,
  tags,
  fields,
  lines,
) {
  return {
    id,
    title,
    created,
    added: `${created}T09:${String(id).padStart(2, "0")}:00Z`,
    correspondent,
    document_type: documentType,
    tags,
    custom_fields: fields.map(([field, value]) => ({ field, value })),
    original_file_name: `${title}.pdf`,
    archived_file_name: `${title}.pdf`,
    page_count: 1,
    mime_type: "application/pdf",
    notes: [],
    lines,
  };
}

let state = samples();

// --- Files ---------------------------------------------------------------------------------------------------------

/** A one-page A4 PDF with the lines in Helvetica. */
function pdf(lines) {
  const escape = (s) => s.replace(/[\\()]/g, (c) => `\\${c}`);
  const text = lines
    .map(
      (line, i) =>
        `BT /F1 ${i === 1 ? 16 : 11} Tf 72 ${770 - i * 28} Td (${escape(line)}) Tj ET`,
    )
    .join("\n");
  const objects = [
    "<< /Type /Catalog /Pages 2 0 R >>",
    "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
    "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Contents 4 0 R /Resources << /Font << /F1 5 0 R >> >> >>",
    `<< /Length ${Buffer.byteLength(text, "latin1")} >>\nstream\n${text}\nendstream`,
    "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>",
  ];
  let body = `%PDF-1.4\n% stand-in ${state.mark}\n`;
  const offsets = [];
  objects.forEach((o, i) => {
    offsets.push(Buffer.byteLength(body, "latin1"));
    body += `${i + 1} 0 obj\n${o}\nendobj\n`;
  });
  const xref = Buffer.byteLength(body, "latin1");
  body += `xref\n0 ${objects.length + 1}\n0000000000 65535 f \n`;
  body += offsets
    .map((o) => `${String(o).padStart(10, "0")} 00000 n \n`)
    .join("");
  body += `trailer\n<< /Size ${objects.length + 1} /Root 1 0 R >>\nstartxref\n${xref}\n%%EOF\n`;
  return Buffer.from(body, "latin1");
}

/** A small page-like PNG: white sheet, a dark title bar and grey text lines. */
function thumbnail(lines) {
  const width = 150;
  const height = 212;
  const raw = Buffer.alloc((width * 3 + 1) * height, 0xff);
  const fill = (x0, y0, w, h, grey) => {
    for (let y = y0; y < y0 + h && y < height; y++) {
      for (let x = x0; x < x0 + w && x < width; x++) {
        raw.fill(
          grey,
          y * (width * 3 + 1) + 1 + x * 3,
          y * (width * 3 + 1) + 4 + x * 3,
        );
      }
    }
  };
  for (let y = 0; y < height; y++) raw[y * (width * 3 + 1)] = 0;
  fill(0, 0, width, 1, 0xd0);
  fill(0, height - 1, width, 1, 0xd0);
  fill(14, 18, 90, 5, 0x60);
  lines
    .slice(1)
    .forEach((line, i) =>
      fill(14, 38 + i * 14, Math.min(120, 20 + line.length * 2), 3, 0xb0),
    );
  const chunk = (type, data) => {
    const length = Buffer.alloc(4);
    length.writeUInt32BE(data.length);
    const crc = Buffer.alloc(4);
    crc.writeUInt32BE(crc32(Buffer.concat([Buffer.from(type), data])));
    return Buffer.concat([length, Buffer.from(type), data, crc]);
  };
  const header = Buffer.alloc(13);
  header.writeUInt32BE(width, 0);
  header.writeUInt32BE(height, 4);
  header[8] = 8;
  header[9] = 2;
  return Buffer.concat([
    Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]),
    chunk("IHDR", header),
    chunk("IDAT", deflateSync(raw)),
    chunk("IEND", Buffer.alloc(0)),
  ]);
}

function crc32(buffer) {
  let crc = 0xffffffff;
  for (const byte of buffer) {
    crc ^= byte;
    for (let k = 0; k < 8; k++)
      crc = crc & 1 ? (crc >>> 1) ^ 0xedb88320 : crc >>> 1;
  }
  return (crc ^ 0xffffffff) >>> 0;
}

// --- HTTP ----------------------------------------------------------------------------------------------------------

function send(res, status, body, type = "application/json") {
  const payload = Buffer.isBuffer(body)
    ? body
    : Buffer.from(JSON.stringify(body));
  res.writeHead(status, {
    "Content-Type": type,
    "Content-Length": payload.length,
  });
  res.end(payload);
}

function page(results, url, total = results.length) {
  return { count: total, next: url, previous: null, results };
}

async function readRaw(req) {
  const chunks = [];
  for await (const chunk of req) chunks.push(chunk);
  return Buffer.concat(chunks);
}

async function readBody(req) {
  const text = (await readRaw(req)).toString("utf8");
  return text ? JSON.parse(text) : {};
}

/** The file of a document: the uploaded one, or the generated sample PDF. */
function fileOf(d) {
  return d.file ?? pdf(d.lines);
}

function md5(buffer) {
  return createHash("md5").update(buffer).digest("hex");
}

/** post_document (requirement 169): consumed at once; a file Paperless has already gives a FAILURE task. */
async function postDocument(req, res) {
  const form = await new Request("http://stand-in/", {
    method: "POST",
    headers: { "content-type": req.headers["content-type"] },
    body: await readRaw(req),
  }).formData();
  const upload = form.get("document");
  const file = Buffer.from(await upload.arrayBuffer());
  const taskId = `stand-in-${++state.nextId}`;
  const duplicate = state.documents.find((d) => md5(fileOf(d)) === md5(file));
  if (duplicate) {
    state.tasks[taskId] = {
      status: "FAILURE",
      related_document: null,
      result: `Not consuming ${upload.name}: It is a duplicate of ${duplicate.title} (#${duplicate.id}).`,
    };
    return send(res, 200, taskId);
  }
  const id = ++state.nextId;
  const created = String(
    form.get("created") ?? new Date().toISOString().slice(0, 10),
  );
  const number = (name) => (form.get(name) ? Number(form.get(name)) : null);
  state.documents.push({
    ...doc(
      id,
      String(form.get("title") ?? upload.name),
      created,
      number("correspondent"),
      number("document_type"),
      form.getAll("tags").map(Number),
      [],
      [String(form.get("title") ?? upload.name)],
    ),
    original_file_name: upload.name,
    mime_type: upload.type || "application/pdf",
    file,
  });
  state.tasks[taskId] = {
    status: "SUCCESS",
    related_document: String(id),
    result: "Success.",
  };
  return send(res, 200, taskId);
}

function publicDocument(d) {
  const { lines: _lines, file: _file, ...rest } = d;
  return rest;
}

function listDocuments(res, query) {
  let found = [...state.documents];
  if (query.has("tags__id__all")) {
    const ids = query.get("tags__id__all").split(",").map(Number);
    found = found.filter((d) => ids.every((id) => d.tags.includes(id)));
  }
  if (query.has("tags__id__none")) {
    const ids = query.get("tags__id__none").split(",").map(Number);
    found = found.filter((d) => !ids.some((id) => d.tags.includes(id)));
  }
  if (query.has("checksum__iexact")) {
    const checksum = query.get("checksum__iexact").toLowerCase();
    found = found.filter((d) => md5(fileOf(d)) === checksum);
  }
  if (query.has("title__icontains")) {
    const term = query.get("title__icontains").toLowerCase();
    found = found.filter((d) => d.title.toLowerCase().includes(term));
  }
  if (query.has("id__gt")) {
    found = found.filter((d) => d.id > Number(query.get("id__gt")));
  }
  found.sort((a, b) => b.id - a.id);
  const size = Number(query.get("page_size") ?? 25);
  const number = Number(query.get("page") ?? 1);
  const items = found
    .slice((number - 1) * size, number * size)
    .map(publicDocument);
  const more = number * size < found.length;
  send(
    res,
    200,
    page(
      items,
      more ? `/api/documents/?page=${number + 1}` : null,
      found.length,
    ),
  );
}

function objects(res, list, query) {
  const name = query.get("name__iexact");
  const results = name
    ? list.filter((o) => o.name.toLowerCase() === name.toLowerCase())
    : list;
  send(res, 200, page(results, null));
}

const server = createServer(async (req, res) => {
  const url = new URL(req.url, "http://stand-in");
  const path = url.pathname;
  try {
    if (path === "/__reset" && req.method === "POST") {
      state = samples();
      return send(res, 204, Buffer.alloc(0));
    }
    if (path === "/health") return send(res, 200, { status: "ok" });
    const detail = /^\/documents\/(\d+)\/details\/?$/.exec(path);
    if (detail) {
      const d = state.documents.find((x) => x.id === Number(detail[1]));
      return send(
        res,
        d ? 200 : 404,
        Buffer.from(
          `<!doctype html><meta charset="utf-8"><title>Paperless-ngx stand-in</title>` +
            `<h1>${d ? d.title : "Not found"}</h1><p>Paperless-ngx stand-in for OpenTenancy (development only).</p>`,
        ),
        "text/html; charset=utf-8",
      );
    }
    if (!path.startsWith("/api/"))
      return send(res, 404, { detail: "Not found." });
    if (req.headers.authorization !== `Token ${TOKEN}`) {
      return send(res, 401, { detail: "Invalid token." });
    }
    res.setHeader("X-Api-Version", String(API_VERSION));
    res.setHeader("X-Version", "3.5.1-stand-in");
    const q = url.searchParams;
    if (path === "/api/ui_settings/")
      return send(res, 200, { user: { id: 1 } });
    if (path === "/api/tags/" && req.method === "POST") {
      const body = await readBody(req);
      const tag = { id: ++state.nextId, name: String(body.name) };
      state.tags.push(tag);
      return send(res, 201, tag);
    }
    if (path === "/api/tags/") return objects(res, state.tags, q);
    if (path === "/api/correspondents/")
      return objects(res, state.correspondents, q);
    if (path === "/api/document_types/")
      return objects(res, state.documentTypes, q);
    if (path === "/api/custom_fields/")
      return objects(res, state.customFields, q);
    if (path === "/api/documents/bulk_edit/" && req.method === "POST") {
      const body = await readBody(req);
      if (body.method !== "modify_tags")
        return send(res, 400, { detail: "Unsupported method." });
      for (const id of body.documents ?? []) {
        const d = state.documents.find((x) => x.id === id);
        if (!d) continue;
        const remove = body.parameters?.remove_tags ?? [];
        d.tags = d.tags.filter((t) => !remove.includes(t));
        for (const t of body.parameters?.add_tags ?? [])
          if (!d.tags.includes(t)) d.tags.push(t);
      }
      return send(res, 200, { result: "OK", task_id: "stand-in" });
    }
    if (path === "/api/documents/post_document/" && req.method === "POST")
      return postDocument(req, res);
    if (path === "/api/tasks/") {
      const task = state.tasks[q.get("task_id")];
      return send(
        res,
        200,
        task ? [{ task_id: q.get("task_id"), ...task }] : [],
      );
    }
    if (path === "/api/documents/") return listDocuments(res, q);
    const match =
      /^\/api\/documents\/(\d+)\/(?:(download|thumb|preview)\/)?$/.exec(path);
    if (match) {
      const d = state.documents.find((x) => x.id === Number(match[1]));
      if (!d)
        return send(res, 404, {
          detail: "No Document matches the given query.",
        });
      if (!match[2] && req.method === "PATCH") {
        const body = await readBody(req);
        if (Array.isArray(body.custom_fields))
          d.custom_fields = body.custom_fields;
        return send(res, 200, publicDocument(d));
      }
      if (match[2] === "thumb")
        return send(res, 200, thumbnail(d.lines), "image/png");
      if (match[2]) {
        // Like Paperless-ngx (Django): a plain ASCII name as filename, otherwise filename* (RFC 6266).
        const name = `${d.title}.pdf`;
        res.setHeader(
          "Content-Disposition",
          /^[\x20-\x7e]*$/.test(name) && !/["\\]/.test(name)
            ? `attachment; filename="${name}"`
            : `attachment; filename*=utf-8''${encodeURIComponent(name)}`,
        );
        return send(res, 200, fileOf(d), d.mime_type ?? "application/pdf");
      }
      return send(res, 200, publicDocument(d));
    }
    return send(res, 404, { detail: "Not found." });
  } catch (error) {
    console.error(error);
    return send(res, 500, { detail: "Stand-in error." });
  }
});

server.listen(PORT, () => console.log(`Paperless-ngx stand-in on :${PORT}`));
