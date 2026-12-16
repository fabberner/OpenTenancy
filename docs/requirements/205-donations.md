# Feature: Donations to the costs of the project

- **Status:** Approved (2026-12-13); done; switched off until the PayPal account accepts donations (#369)
- **Switching on:** enter the link in `DONATION_URL` in `frontend/src/app/core/donation/donation.ts` and in `website/src/i18n.ts`, adapt the test "is switched off …" in `donation.spec.ts`, and bring back the help texts (de/en: "Supporting the project" in `installation-and-operation.md`, the notes in `dashboard.md` and `portal-owner.md`, the "What's new" entry with the new date) from the commit "feat: ask administrators, managers and owners for a donation through PayPal".

## Goal
- **Today:** OpenTenancy is free and a hobby project (decision 581); the website says "donations follow after the test phase" (decision 306).
- **Afterwards (decision 582, replaces decision 306):** administrators, managers and owners are asked for a voluntary contribution to the costs of the project (servers, licenses, developer accounts, AI tools) through PayPal; tenants and the other staff roles are not asked.

## Rules
- **Link:** the PayPal donation page of the project, in a new window; without a link (`null`) nothing is shown anywhere; the same value in the application (`core/donation/donation.ts`) and on the website (`DONATION_URL` in `website/src/i18n.ts`).
- **Staff area:** a notice at the end of the "Overview" for the permission `DONATION_NOTICE` (ADMIN, MANAGER); "Hide" hides it for half a year in this browser (`localStorage`).
- **Portal:** the same notice on the start page of owners.
- **About:** a row "Support" with the link, for the same people.
- **Apps for Android and iOS:** never a donation link: the stores allow links to donations for the developer only within narrow limits. The apps add `OpenTenancyApp` to the user agent of their web view (`appendUserAgent`); apps of older versions show the link until they are updated. The desktop app shows it like the browser.
- **Wording:** a voluntary contribution to the costs of a private hobby project, not a tax-deductible donation; no receipt; every function stays available without it.
- **Website:** the card "Donations" on the support page links the same page.

## Tests
- `donation.spec.ts`: link, hiding for half a year, coming back, never in the apps.
- `dashboard-page.spec.ts`, `about-dialog.spec.ts`: who sees it.
- `RolePermissionsTest`: `DONATION_NOTICE` for managers (administrators have every permission).
- `help-content.spec.ts`, the website build.
