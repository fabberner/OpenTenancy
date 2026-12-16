import { Page, expect } from '@playwright/test';

/** The IBAN of the demo account "Mietkonto Musterbank" of organization A. */
export const DEMO_RENT_ACCOUNT_IBAN = 'DE02120300000000202051';

/** One booked transaction of a CAMT.053 statement. */
export interface CamtEntry {
  /** Positive amount in euros, e.g. "850.00". */
  readonly amount: string;
  /** CRDT: money received; DBIT: money paid out (e.g. a payout to an owner). */
  readonly direction?: 'CRDT' | 'DBIT';
  /** Name of the sender (credits) or recipient (debits). */
  readonly party: string;
  readonly purpose: string;
  /** ISO booking date; today by default. */
  readonly date?: string;
}

const escape = (text: string) =>
  text.replaceAll('&', '&amp;').replaceAll('<', '&lt;').replaceAll('>', '&gt;');

/**
 * A CAMT.053 bank statement (version .001.08, the format of `backend/src/test/resources/statements/camt053-v8.xml`)
 * written in memory for E2E tests (requirement 225). Each run gets unique entry references, so the import does not
 * skip the entries as "already imported" in a second run against the same database.
 */
export function camtStatement(iban: string, entries: readonly CamtEntry[]): Buffer {
  const run = `E2E-${Date.now()}-${Math.floor(Math.random() * 1_000_000)}`;
  const today = new Date().toISOString().slice(0, 10);
  const transactions = entries
    .map((entry, index) => {
      const date = entry.date ?? today;
      const debit = entry.direction === 'DBIT';
      const party = debit
        ? `<Cdtr><Pty><Nm>${escape(entry.party)}</Nm></Pty></Cdtr>`
        : `<Dbtr><Pty><Nm>${escape(entry.party)}</Nm></Pty></Dbtr>`;
      return `
      <Ntry>
        <Amt Ccy="EUR">${entry.amount}</Amt>
        <CdtDbtInd>${debit ? 'DBIT' : 'CRDT'}</CdtDbtInd>
        <Sts><Cd>BOOK</Cd></Sts>
        <BookgDt><Dt>${date}</Dt></BookgDt>
        <ValDt><Dt>${date}</Dt></ValDt>
        <AcctSvcrRef>${run}-${index + 1}</AcctSvcrRef>
        <NtryDtls>
          <TxDtls>
            <Refs><EndToEndId>NOTPROVIDED</EndToEndId></Refs>
            <RltdPties>${party}</RltdPties>
            <RmtInf><Ustrd>${escape(entry.purpose)}</Ustrd></RmtInf>
          </TxDtls>
        </NtryDtls>
      </Ntry>`;
    })
    .join('');
  return Buffer.from(`<?xml version="1.0" encoding="UTF-8"?>
<Document xmlns="urn:iso:std:iso:20022:tech:xsd:camt.053.001.08">
  <BkToCstmrStmt>
    <GrpHdr><MsgId>${run}</MsgId><CreDtTm>${new Date().toISOString()}</CreDtTm></GrpHdr>
    <Stmt>
      <Id>${run}</Id>
      <Acct><Id><IBAN>${iban}</IBAN></Id></Acct>${transactions}
    </Stmt>
  </BkToCstmrStmt>
</Document>
`);
}

/**
 * Imports a CAMT file through the dialog of the payments page (requirement 008): the page must show "Import" for an
 * account; the account is chosen by its name. Returns the text of the result line.
 */
export async function importCamt(
  page: Page,
  accountName: RegExp | string,
  entries: readonly CamtEntry[],
  iban = DEMO_RENT_ACCOUNT_IBAN,
): Promise<string> {
  // The dialog gets the accounts the page has loaded when it opens: while they are still loading, it offers none.
  // Then close it and open it again.
  const account = page.getByRole('option', { name: accountName }).first();
  await expect(async () => {
    if (await page.getByRole('listbox').isVisible()) {
      await page.keyboard.press('Escape');
    }
    if (await page.getByTestId('import-close').isVisible()) {
      await page.getByTestId('import-close').click();
      await expect(page.getByTestId('import-close')).toBeHidden();
    }
    await page.getByTestId('import-open').click();
    await page.getByTestId('import-account').click();
    await expect(account).toBeVisible({ timeout: 2_000 });
  }).toPass();
  await account.click();
  await page.getByTestId('import-file').setInputFiles({
    name: 'kontoauszug.xml',
    mimeType: 'application/xml',
    buffer: camtStatement(iban, entries),
  });
  await page.getByTestId('import-run').click();
  const result = page.getByTestId('import-result');
  await expect(result).toBeVisible();
  const text = (await result.textContent()) ?? '';
  await page.getByTestId('import-close').click();
  return text;
}
