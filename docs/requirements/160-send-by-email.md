# Feature: Send letters and documents by email

- **Phase:** 27, item 3
- **Status:** Done (2026-12-04, phase 27)

## Goal
A letter or any document goes to a tenant, owner or service provider by email from the user's or the shared mailbox, and the email is kept in the correspondence.

## Users and roles
Users with `LETTER_WRITE` / `DOCUMENT_WRITE` and a mailbox they may use.

## Flow (main scenario)
1. **Send (decision 418):** on a letter, a document or several selected documents: "Send by email" → recipients (contacts' emails pre-filled, more addresses possible), mailbox (own or shared), subject and text from an email template, the files as attachments (letters as PDF).
2. Sent through the mailbox's SMTP; a copy is put into the mailbox's "Sent" folder via IMAP.
3. The email is stored as outgoing correspondence linked to the same places as the document; letters show "sent by email on … to …".
4. Replies: a received email can be answered from the inbox (reply/forward) with the same dialog.

## Edge cases and error cases
- **No mailbox connected:** the action explains how to connect one (system SMTP is not used for personal correspondence).
- **Attachments too large** (default 20 MB total): refused before sending.
- **Sending fails:** nothing stored as sent; error shown.

## Data
Outgoing correspondence entries (see requirement 159).

## Acceptance criteria
- [ ] Send a letter PDF to a tenant through GreenMail; stored as outgoing correspondence; copy in "Sent" (integration test).
- [ ] Reply to an inbox email (E2E).

## User documentation
- **Help:** "Correspondence" (send by email, reply), "Documents".
- **What's new:** "Send letters by email".

## Not included
- Serial emails to many recipients (bulk runs stay letters).

## Implementation plan
1. Send service on the mailbox SMTP, append to Sent.
2. Email templates for letters/documents (de/en).
3. Dialog in letters, documents, inbox reply.
