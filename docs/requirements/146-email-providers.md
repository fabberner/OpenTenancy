# Feature: Guide for email providers

- **Phase:** 23 – Notifications, item 4
- **Status:** Implemented (2026-12-03, phase 23); done

## Goal
Operators of an installation can connect a sending service (Mailgun, Brevo, Mailjet, Amazon SES, Postmark or their own mailbox) without guessing, and check that sending works.

## Users and roles
Operators of a self-hosted installation; administrators (test email).

## Flow (main scenario)
1. **No provider-specific code (decision 386):** all of them offer SMTP, which the installation already uses (`SMTP_*` in `.env`). A provider's HTTP API would add code, keys and a dependency for no gain at our volumes.
2. **Guide** in the self-hosting README (de/en), section "Sending emails": a table per provider with host, port, TLS mode, user name, where to create the SMTP password, the EU region (Mailgun EU `smtp.eu.mailgun.org`, Amazon SES in `eu-central-1`, Brevo and Mailjet in the EU), and a note on the data processing agreement (GDPR) and on SPF, DKIM and DMARC records for the sender domain.
3. **Test email:** organization settings › "Email" shows the sender address and a button "Send test email" to the administrator's own address; the result (sent / error message of the SMTP server without credentials) appears on the page and in the log.
4. **Installer:** `install.sh` offers the providers as presets (host and port filled in) besides "Other SMTP server".

## Edge cases and error cases
- **Wrong password / blocked port:** the test email shows the SMTP error class ("authentication failed", "connection refused") and a hint.
- **Placeholder configuration** (`localhost:25`): the settings page warns that emails cannot be sent.

## Data
None.

## Acceptance criteria
- [x] Guide with the five providers in both languages (website "Installation" links to it).
- [x] Test email works against Mailpit (E2E) and reports an authentication error from a GreenMail server with a wrong password (integration test).
- [x] Installer presets tested in `install-test.sh`.

## User documentation
- **Help:** "Installation and operation › Email" (test email, providers); self-hosting README.
- **What's new:** "Test email and a guide for email providers".
- **Website:** installation page links to the guide.

## Not included
- Inbound email (replies by email into tickets); a provider's HTTP API.

## Open questions
None.

## Implementation plan
- `EmailTestController` (`POST /api/v1/organization/email-test`, `ORGANIZATION_ADMIN`), uses `JavaMailSender` directly, maps exceptions to codes.
- README sections; `install.sh` menu; ADR not needed (decision 386 recorded in the phase).

## Implementation notes (2026-12-03)
- **Endpoints:** `GET /api/v1/organization/email` (sender, server, configured) and `POST /api/v1/organization/email-test`, both `ORGANIZATION_ADMIN`; the test email goes to the administrator's own user address past the outbox.
- **Problems:** authentication, connection, TLS, not configured, other – derived from the exception chain; the server's message is never shown (it can quote the user name). The wrong password is tested against a GreenMail server that requires authentication (`EmailTestTest`); the success path against the shared GreenMail (`EmailTestIntegrationTest`) and in the E2E test.
- **Placeholder detection:** an empty host, `localhost:25` and the `smtp.example.de` of `.env.example` count as not configured.
- **Installer:** `SMTP_PROVIDER` (`mailgun`, `mailgun-eu`, `brevo`, `mailjet`, `ses-eu`, `postmark`, `other`) fills in host and port unless set; tested in `lib-test.sh` (runs without Docker) instead of `install-test.sh`.
- **Website:** the installation page names the guide; a link follows with the publication of the repository (the README is not online yet).
