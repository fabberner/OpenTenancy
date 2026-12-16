# Feature: Documentation – portals

- **Phase:** 7 – User documentation, item 9
- **Status:** Done

## Goal
Staff can give tenants and owners portal access and share documents; tenants and owners find a short, mobile-friendly help inside the portal (Q1).

## Chapters
| Chapter (id) | Audience | Sections |
|---|---|---|
| `portals-staff` | staff | invitation by email, access code in a letter, sharing documents (explicit and automatic), portal damage reports in the ticket list, deactivating accounts, what portal users see |
| `portal-tenant` | portal | registering with invitation or access code, overview, rent account, documents and statements, damage reports with photos, profile and contact data, notifications |
| `portal-owner` | portal | rental owners (statements, reports, documents, tickets), WEG owners (unit account, budget, individual statements, invitations, minutes, resolution register), advisory board |

## Help inside the portal
- The portal navigation gets a tab **Help** (icon `help`, last tab) with the portal chapters only; the same help components as in requirement 033, in the portal layout, mobile first.
- Only the relevant parts are shown (Q1): a tenant sees `portal-tenant`, an owner `portal-owner`, a person with both roles both. Within `portal-owner`, the WEG sections are shown only to WEG owners and the advisory board section only to board members; sections are marked with `<!-- audience: rental-owner | weg-owner | board -->` … `<!-- /audience -->` and removed before rendering, also from the search. The audiences come from the portal session (leases, ownerships, board membership) the portal already loads.
- Staff release notes ("What's new") and staff chapters are never shown in the portal.

## Good to know (special cases and decisions to document)
- Invitation link valid 30 days, access code 90 days; one login can be tenant and owner; deactivation by staff and automatically 6 months after the last lease or ownership ended (decision 89).
- Permissions: invite and share `PORTAL_INVITE` (ADMIN, MANAGER, CLERK), deactivate `PORTAL_ADMIN` (ADMIN, MANAGER) (decision 90).
- Tenant portal content; documents generated for the tenant are shared automatically when sent, uploaded documents only with the flag (decisions 91, 92).
- Damage reports become tickets with up to 5 photos; the tenant sees the status and comments marked "visible to reporter" (decision 93).
- Phone and notification email can be changed directly; name, address and bank changes create a task (decision 94).
- Notification emails contain only a link, no content; they can be switched off (decision 95).
- Owner portal content; former owners see shared documents only until the end of their ownership; advisory board sees the community's bills (decisions 114, 116).

## Screenshots (both languages)
Staff: invitation dialog, access code in a letter, share flag on a document, portal ticket. Portal (phone viewport 390 px): registration with code, tenant overview, rent account, damage report form, owner overview, unit account, minutes.

## Context help
Staff: portal actions on the contact page, document sharing. Portal: overview, documents, damage reports, ownership, profile.

## Implementation plan
As in requirement 034: chapters from requirements 027 and 032 and the decisions above; portal help route `/portal/help` and tab in `PORTAL_NAVIGATION`; the consistency test separates staff and portal chapters (portal pages may link to portal chapters only); screenshot scenarios in `frontend/help-screenshots/portals.spec.ts` with the demo logins `tenant.a` and `owner.a`; glossary terms.

## Acceptance criteria
- [x] Staff and portal chapters are described in both languages with screenshots; portal screenshots use a phone viewport.
- [x] Portal users see only the chapters and sections relevant to them (tenant, rental owner, WEG owner, board member), also in the search; staff do not see a portal help tab.
- [x] Every special case listed above appears under "Good to know" with its source comment.
- [x] The "?" buttons of the listed pages open the matching sections.

## Implementation notes
- Chapters `portals-staff` (staff), `portal-tenant` and `portal-owner` (portal) in both languages; the owner chapter marks the WEG sections (`weg-owner`) and the advisory board section (`board`).
- Portal help at `/portal/help` (tab **Help** in the portal navigation): the route carries `helpArea: 'portal'` and the resolver `portalHelpAudiences` derives the audiences from `GET /portal/me` (tenant, owner) and the owner's communities (WEG owner, board member). Chapters with an `audience` and audience sections are shown only to matching readers, also in the search. The audience `owner` stands for rental and WEG owners (owner statements are listed for every owner); a separate `rental-owner` audience was not needed.
- "?" buttons: staff section "Portal access" (staff help); portal pages for one audience only – rent account and damage report (tenant), my properties, unit account and community (owner). Pages both audiences use (home, documents, tickets, profile) rely on the Help tab, because a link to the other audience's chapter would not open. `help-content.spec.ts` checks that portal pages link to portal chapters only.
- Portal screenshots use a phone viewport (390 × 844).
- Verified locally (GitHub Actions unavailable).

## Not included
Help for registration problems in Keycloak beyond the portal's own messages.
