# Vision

## Goal
A web application that lets both a private landlord with two apartments and a property management company with several hundred units handle their daily tasks efficiently: less Excel, less paper, fewer missed deadlines.

## Target groups
1. **Private landlords** (1 to about 20 units): need simplicity, an overview of rent payments, and correct utility statements.
2. **Professional property managers** (multiple owners, many properties): need multi-tenancy, roles and permissions, owner statements, and efficient bulk operations.
3. **Tenants / owners** (portal, later): view documents, report damage, retrieve statements.

## Core problems to solve
- Master data on properties, units, tenants, and leases is scattered.
- Rent payments and open items must be tracked manually.
- Utility statements are laborious, error-prone, and deadline-bound.
- Documents (contracts, invoices, protocols) are hard to find.
- Damage reports and contractor orders get lost in emails.

## Scope principles
- **Multi-tenant from the start:** An organization (landlord or management company) sees only its own data.
- **One product, two usage levels:** The private landlord uses the same software with fewer roles and less complexity.
- **Core process first, convenience later:** Master data, leases, and payments before portals and integrations.
- **Legal correctness before feature richness:** Statements and deadlines must be correct, otherwise liability arises.

## Deliberately not in the MVP
- Full financial accounting (DATEV export instead of in-house bookkeeping)
- Mobile app (responsive web is sufficient at first)
- Tenant portal
- Automatic bank connection (CSV/CAMT import first)
- Condominium (WEG) management (owners' meetings, resolution register) – later phase

## Success criteria (MVP)
- A landlord can create a property, units, tenants, and a lease in under 15 minutes.
- Rent payments are matched automatically from a bank statement import (define target match rate).
- A utility statement for a property can be generated as a PDF.

## Open questions (please clarify)
1. ~~**Market/legal jurisdiction:** Germany only? Switzerland/Austria later?~~ **Resolved (2026-11-25):** the rules depend on the country of the building; Germany first, Austria and Switzerland as framework with warnings (Phase 11), their legal rules later.
2. ~~**First target group:** Private landlords or property management companies?~~ **Resolved (2026-11-27):** both.
3. ~~**WEG management:** relevant, or only rental and rental special management?~~ **Resolved (2026-11-19):** yes, complete WEG management in Phase 6.
4. ~~**Operation:** SaaS (operated by you), self-hosted, or both?~~ **Resolved (2026-11-27):** self-hosting first (installation package with continuous backups, ADR-031); SaaS in a later phase.
5. ~~**Business model:** Own use, sale as SaaS, open source?~~ **Resolved (2026-12-12):** free and open source under the AGPL-3.0-only; commercial licenses remain possible through the CLA (decisions 305, 323).
6. **Existing data:** Is import from Excel or other programs needed?
7. ~~**Language:** German only or multilingual?~~ **Resolved (2026-11-25):** user interface in German and English; letters and emails in the correspondence language of the contact (German and English first, Phase 9).
8. **Data hosting:** EU hosting mandatory? Requirements for archiving (GoBD, 10 years)?
9. ~~**Product name and branding.**~~ **Resolved (2026-11-30):** OpenTenancy (decision 304).
