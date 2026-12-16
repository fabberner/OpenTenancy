# Feature: Microsoft 365 and Google mailboxes

- **Phase:** 27, item 4
- **Status:** Done (2026-12-04, phase 27)

## Goal
Mailboxes at Microsoft 365 / Outlook.com and Google Workspace / Gmail are connected by signing in, without app passwords.

## Users and roles
As requirement 158; the operator registers the apps once.

## Flow (main scenario)
1. **Registration:** the self-hosting README (de/en) describes the app registration at Microsoft Entra and Google Cloud (redirect URI `https://<host>/api/v1/mailboxes/oauth/callback`, scopes IMAP/SMTP); client id and secret go into `.env` (`MAIL_OAUTH_MICROSOFT_*`, `MAIL_OAUTH_GOOGLE_*`).
2. **Connect (decision 414):** "Connect Microsoft 365" / "Connect Google" in the mailbox dialog → provider login → back with tokens; IMAP and SMTP use XOAUTH2; refresh tokens encrypted (decision 419), renewed automatically.
3. Buttons only show when the operator configured the provider.

## Edge cases and error cases
- **Consent revoked / token expired:** mailbox shows "sign in again".
- **Google app verification:** documented (test users until verification).

## Data
`mailbox.auth_kind`, encrypted refresh token.

## Acceptance criteria
- [ ] OAuth flow against a mock authorization server and XOAUTH2 against GreenMail (integration test).
- [ ] Buttons hidden without configuration.

## User documentation
- **Help:** "Email and mailboxes" (Microsoft, Google); self-hosting README (registration).
- **What's new:** "Microsoft 365 and Google mailboxes".

## Not included
- Microsoft Graph or Gmail API (IMAP/SMTP only).

## Implementation plan
1. OAuth client (authorization code + PKCE) in the backend, state bound to the user.
2. XOAUTH2 for Jakarta Mail, token refresh.
3. README, `.env.example`, UI buttons.
