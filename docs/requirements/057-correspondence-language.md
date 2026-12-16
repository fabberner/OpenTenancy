# Feature: Correspondence language

- **Phase:** 9 – Templates and languages, item 4 (roadmap item 4)
- **Status:** Done (2026-11-27)

## Goal
Many tenants and owners do not speak German. Letters and emails should reach each contact in the contact's language, German or English for now. The management should still be able to see and send the German version when needed.

## Users and roles
- **ADMIN:** sets the organization language.
- **Staff with `MASTER_DATA_WRITE`:** set the correspondence language of a contact.
- **Tenants and owners:** change their own correspondence language in the portal profile.
- **Everyone who writes letters:** can switch the language in the preview.

## Flow (main scenario)
1. **Organization settings → Organization language:** German (default) or English. It is used for contacts without their own setting and for staff invitations.
2. **Contact form → Correspondence language:** "Organization language (German)", "German" or "English". The value is also in the contact import and export (column "Correspondence language" / "Korrespondenzsprache", values `de`/`en`) and on the contact overview.
3. **Portal → Profile → Correspondence language:** the same choice, plus the portal emails follow it.
4. **Writing a letter, dunning letter, statement or email:** the preview starts in the correspondence language of the recipient (several parties: Q11). A switch **German / English** shows the other version at once. Creating or sending uses the language shown.
5. For English letters, **Attach German version** (Q12) adds the German PDF as a second attachment and archives it too.
6. **Bulk runs (dunning, statements, serial letters):** every letter uses its recipient's language. The run summary shows the count per language.
7. **Templates:** every document template and letter text template exists in German and English. The template list shows both languages, and own copies are per language (requirement 056).

## Formatting (Q13)
| | German | English |
|---|---|---|
| Date in text | 15.01.2027 | 15 January 2027 |
| Date in tables | 15.01.2027 | 15/01/2027 |
| Amount | 1.234,56 € | €1,234.56 |
| Salutation (MS, MR with title) | Sehr geehrte Frau Clarke, / Sehr geehrter Herr Dr. Clarke, | Dear Ms Clarke, / Dear Dr Clarke, |
| Salutation (diverse or none) | Guten Tag Kim Beispiel, | Dear Kim Beispiel, |
| Unknown recipient | Sehr geehrte Damen und Herren, | Dear Sir or Madam, |
| Legal term (first use) | Betriebskostenabrechnung | utility statement (Betriebskostenabrechnung) |

Several persons in one salutation are joined as in German: "Dear Ms Clarke, dear Mr Clarke,".

## Edge cases and error cases
- **An English template was changed and the German one was not (or the other way round):** each language uses its own copy or the shipped template. The template list shows this.
- **A letter text template exists in one language only** (own templates of an organization): the letter dialog offers it and says "only in German". Switching to English keeps the German text and shows a warning. Shipped letter templates exist in both languages.
- **Changing a contact's language later** does not change archived letters.
- **Letters to a WEG community** (all owners) are written per owner in the owner's language. Minutes and the resolution register are one document in the organization language, because they are a record of the community.
- **Handover protocols** are signed on site: the protocol is in the correspondence language of the first tenant, switchable before signing. The signed PDF is archived in that language only, with the German version optional as for letters.
- **Staff invitation:** in the organization language, switchable in the invitation dialog.
- **Free texts** typed by users (letter bodies, ticket descriptions, agenda items) are not translated.

## Data
- `organization.language` (`varchar(2)`, not null, default `de`, check `de|en`).
- `contact.correspondence_language` (`varchar(2)`, null means the organization language, check `de|en`).
- `letter_template.language` (`de|en`):
  - the shipped templates get their English twins;
  - existing own templates get `de`;
  - the unique key changes to (`tenant_id`, `code`, `language`).
- `letter.language` and `outgoing_email.language` record what was sent. `letter.german_copy_document_id` holds the optional German version.
- `document_template.language` already exists (requirement 056). English shipped files `templates/shipped/<type>.en.html` are added.

## Implementation plan
- **Liquibase:** changesets for the columns and the `letter_template` key. Data changeset: shipped English letter templates for existing organizations (`customChange` in `backend/src/migration/java`, ADR-023, as the shipped texts live in Java). Dev seed: one demo tenant and one demo owner with English, and organization B with English as organization language.
- **Backend:**
  - `shared/language`: `Language` enum, `LanguageResolver` (contact, contact list, then organization) and `LetterFormat`, which formats dates, amounts and salutations per language. It replaces `LetterFacts.LOCALE` and the `LETTER_LOCALE` constants.
  - Every data builder from requirement 056 takes the language.
  - `messages_de.properties` and `messages.properties` already hold German and English computed labels.
  - The letter API (`previewLetter`, `writeLetter`, the serial letters) gets `language` and `attachGermanCopy`; the dunning, statement and meeting endpoints and bulk runs resolve the language per recipient.
  - The portal profile endpoint gets `correspondenceLanguage`.
- **Frontend:**
  - organization settings field;
  - contact form field and import/export mapping;
  - portal profile field;
  - a language toggle in all preview dialogs with the hint for differing parties, and the "Attach German version" checkbox;
  - the template list with a language column.
- **English texts:** all shipped templates, emails and letter text templates in British English (Q14), with key legal terms in German in brackets.
- **Tests:**
  - backend: `LetterFormat` per language (hand-written table above as test cases), the resolver order, a dunning letter in EN and DE with the reference example of `phase-9.md`, bulk run counts per language, the German copy attached and archived, portal profile change, RLS isolation;
  - Vitest: the toggle and hint;
  - E2E: a letter to the English demo tenant previews in English, is switched to German and sent; the English tenant changes the language in the portal.

## Implementation notes
- **Document language as a scope (ADR-028):**
  - `shared/language` holds `Language`, `DocumentLanguage` (a ScopedValue like the tenant context; German when nothing is bound) and `LetterFormat` (dates, long dates in running text and euro amounts per language).
  - The code that knows the recipient binds the language once: dunning, utility and owner statements, WEG unit statements, the handover protocol, the letter service and the rent increase bulk run, and the email of each.
  - Everything below reads it: formats, `messages*.properties`, salutations, document and email templates, and the language stored on letters and emails.
- **`CorrespondenceLanguages`** (communication) resolves the language: organization; contact; the first tenant of a lease, and whether the tenants differ; the first owner of a unit.
- **Changesets:**
  - `0073`: `organization.language`, `contact.correspondence_language`, `letter_template.language` (unique key now includes the language), `letter.language`, `letter.german_copy_document_id` and `outgoing_email.language`;
  - `0074` (dev): Tim Hoffmann (tenant) and Erika Musterfrau (owner) get English.
- **English texts:**
  - English twins of the eight shipped letter templates; key German legal terms in brackets.
  - The handover protocol's labels, roles, conditions, key types and meter types and its email moved to `messages*.properties`; they were German literals in Java and the template before.
  - The shipped document templates use `text.*`, so one file serves both languages (see requirement 056).
- **Letters:**
  - The preview returns the language used, the recipient's language and whether the tenants differ.
  - Writing takes a language and "Attach German version": the German twin of the shipped template is rendered, archived and attached. It is refused for own texts without template and for texts with a portal access code.
  - Serial letters use each lease's language with the template twin if the text is unchanged.
  - Rent increase bulk letters use the template of the lease's language.
- **Frontend:**
  - organization settings: "Language of letters";
  - contact form and detail: "Correspondence language", also in import and export;
  - portal profile: "Language of letters and emails";
  - letter dialog: German/English toggle, starting in the recipient's language (asked from the server when the dialog opens), with the hint for differing tenants, the template twin and "Attach German version";
  - letter templates: language column and field;
  - document templates: one row per language.
- **Deviations:**
  - WEG documents for the whole community (meeting invitation, minutes, resolution register, community statement) are written in the organization language; the emails to the owners use each owner's language. The plan asked for invitations per owner language, which would mean one invitation PDF per language.
  - Staff invitations always use the organization language; there is no switch in the invitation dialog.
  - The preview of document templates uses the German example texts of the template in both languages.
  - The language toggle is in the letter dialog only. Dunning, statement and protocol runs use each recipient's language automatically.

## Acceptance criteria
- [x] Given a contact with English correspondence language, when a dunning letter is generated, then it is in English with English date and amount formats.
- [x] Given the preview, when the user switches to German, then the German letter is created and archived, and only it.
- [x] Given "Attach German version" for an English letter, then the email has both PDFs and both are archived.
- [x] Given a tenant changes the correspondence language in the portal, then the next portal email is in that language.
- [x] Given two tenants with different languages, then the preview shows the hint and uses the language of the first party.

## User documentation
- Chapter `templates`: "Languages" `{#languages}`, with the legal background on the German version, "not legal advice";
- chapters `contacts` (field, import and export), `organization-settings` (organization language), `letters` (toggle and German copy), `dunning`, `utility-statements` (one sentence each), and `portal-tenant` / `portal-owner` (profile);
- screenshots of the toggle, the contact field and the portal profile (mobile);
- a "What's new" entry.

## Not included
- Languages other than German and English.
- Translating user-written texts.
- A bilingual letter in one PDF (two columns).
- The UI language per user stored on the server (it stays in the browser, ADR-011).

## Open questions
None – answered as decisions 152–165 (see `phase-9.md`).
