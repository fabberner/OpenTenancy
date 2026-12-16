# Phase 34 – On site and re-letting (phase run)

- **Status:** Approved 2026-12-06 (decisions 494–506); part of the phase run 32–34.
- **Procedure:** phase run, see `docs/roadmap.md` ("Procedure per phase").
- **Scope:** A building walk-through is done on the phone or tablet from a checklist, also without network; defects become tickets with photos. A vacant or terminated flat is marketed from OpenTenancy: exposé, ad text, a public listing page with an application form, a self-disclosure in stages, viewing appointments and the selected applicant as draft lease.

## Items and order
| # | Requirement | Depends on | New ADRs |
|---|---|---|---|
| 1 | `179-site-inspection.md` – checklist templates, walk-through on the device (offline), defects as tickets, protocol PDF, planned in the inspection plan | phase 32 (inspection plan) | ADR-053 |
| 2 | `180-reletting.md` – listing, exposé, public listing page and application, self-disclosure in three stages, viewings, selection, deletion | phase 33 (slot booking) | ADR-054 |

## Stop points
- None expected.

## Decisions taken on 2026-12-06
| # | Item | Decision |
|---|---|---|
| 494 | 1 | Checklist templates edited by administrators; the shipped "General inspection" covers stairwell, lighting, doors and locks, cellar, roof and gutter, outdoor area, playground, waste area, fire protection and escape routes; each point has a result (in order / defect / not checked), note and photos. |
| 495 | 1 | Offline only for walk-throughs: a walk-through is loaded onto the device before, results and photos are stored there and uploaded when the network is back; installed web app and the iOS/Android apps; a running walk-through belongs to one device. |
| 496 | 1 | Completing lists all defects; each becomes a ticket (photos, place, priority) or is added to an existing ticket. |
| 497 | 1 | The protocol PDF is stored with the property (category protocol); sharing with owners as before by hand. |
| 498 | 1 | A walk-through can be planned as inspection with interval in the inspection plan; a completed walk-through completes it. |
| 499 | 1 | No new role "caretaker" (it needs rights per property); ADMIN, MANAGER and CLERK do walk-throughs. |
| 500 | 2 | A listing for a vacant or terminated unit: rent, deposit, available from, description, features, pictures of the picture groups, mandatory energy certificate details for ads (§ 87 GEG) with a warning when missing. |
| 501 | 2 | Publication: exposé PDF, ad text to copy and a public listing page with application form under a link (works only when the installation is reachable from the internet); no OpenImmo/ImmoScout export (stays an investigation). |
| 502 | 2 | Self-disclosure in three stages following the guidance of the German data protection conference (DSK): enquiry (name, contact, preferred date); after the viewing (persons in the household, net household income, kind of employment, pets, WBS for subsidized flats); for the selected applicant only (proof of income, credit report, landlord's certificate as uploads). Spam protection without external services: honeypot field and rate limit. |
| 503 | 2 | Viewings are booked with the slot booking of requirement 177, also as group appointments; applicants book through their link. |
| 504 | 2 | Selecting an applicant creates contacts and a draft lease (unit, rent, start); the others get a rejection email from a template. |
| 505 | 2 | Data of rejected applicants is deleted automatically 6 months after the lease of the unit was signed. |
| 506 | 2 | Listings: ADMIN, MANAGER, CLERK; applicant data only with `PERSONAL_DATA_READ`. |

## Open questions
All answered on 2026-12-06.
