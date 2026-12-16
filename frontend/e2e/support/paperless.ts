import { APIRequestContext, request } from '@playwright/test';

/** The Paperless-ngx stand-in of the demo connection (infra/paperless-stand-in, requirement 163). */
export const PAPERLESS_STAND_IN = process.env['PAPERLESS_STAND_IN_URL'] ?? 'http://localhost:8010';
const TOKEN = 'demo-paperless-token';

/** Restores the sample documents and tags of the stand-in, so a suite starts from the same inbox. */
export async function resetPaperless(): Promise<void> {
  const context = await request.newContext();
  try {
    const response = await context.post(`${PAPERLESS_STAND_IN}/__reset`);
    if (!response.ok()) {
      throw new Error(`Paperless stand-in reset failed: ${response.status()}`);
    }
  } finally {
    await context.dispose();
  }
}

/** The tag names of a document in the stand-in. */
export async function paperlessTags(api: APIRequestContext, documentId: number): Promise<string[]> {
  const headers = { Authorization: `Token ${TOKEN}` };
  const document = await (
    await api.get(`${PAPERLESS_STAND_IN}/api/documents/${documentId}/`, { headers })
  ).json();
  const tags = await (await api.get(`${PAPERLESS_STAND_IN}/api/tags/`, { headers })).json();
  const names = new Map<number, string>(
    (tags.results as { id: number; name: string }[]).map((t) => [t.id, t.name]),
  );
  return (document.tags as number[]).map((id) => names.get(id) ?? String(id));
}
