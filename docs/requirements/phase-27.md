# Phase 27 – Mailboxes and correspondence (phase run)

- **Status:** Done (2026-12-04, #268–#271), approved 2026-12-03 (decisions 413–419); starts after phase 26 without further questions.
- **Procedure:** phase run, see `docs/roadmap.md` ("Procedure per phase").
- **Scope:** OpenTenancy reads and sends through real mailboxes – one of the management and one per user – instead of only sending through an SMTP server; received emails are taken into the correspondence with property, unit and contact; letters and documents go out by email.

## Items and order
| # | Requirement | Depends on | New ADRs |
|---|---|---|---|
| 1 | `158-mailboxes.md` – IMAP and SMTP mailboxes per organization and per user, inbox read live | phase 26 | ADR-049 |
| 2 | `159-correspondence.md` – "Letters" becomes "Correspondence"; emails taken over with suggestions from the sender | 1 | – |
| 3 | `160-send-by-email.md` – letters and documents sent as email from a mailbox, kept as outgoing correspondence | 1, 2 | – |
| 4 | `161-mailbox-oauth.md` – Microsoft 365 and Google mailboxes signed in through OAuth | 1 | – |

- **Order:** the mailbox first; the correspondence and the sending build on it; OAuth last, since it needs app registrations that the operator creates.

## Stop points
- Item 4 is tested against mock OAuth servers; a test against real Microsoft and Google accounts needs the user's app registrations (asked for at the end, not blocking).

## Decisions taken on 2026-12-03
| # | Item | Decision |
|---|---|---|
| 413 | 1 | Mailboxes per organization (shared, e.g. info@) and per user; each user sees the shared ones and their own. |
| 414 | 1, 4 | Connections: IMAP + SMTP (all providers, also app passwords), Microsoft 365 and Google through OAuth. |
| 415 | 1 | The inbox is read live from the mailbox; OpenTenancy stores only the emails taken over (with attachments). The mailbox stays the source. |
| 416 | 2 | Taking over suggests contact, lease or unit and property from the sender address; everything can be changed. |
| 417 | 2 | "Letters" is renamed "Correspondence": letters and emails, incoming and outgoing, filterable. |
| 418 | 3 | Letters and documents can be sent by email (PDF attachment) from a mailbox; the email is kept in the correspondence. |
| 419 | 1 | Mailbox passwords and tokens are stored encrypted (key in the installation's `.env`), never shown again and never logged. |

## Open questions
All answered on 2026-12-03.
