# Phase 36 – Consumption and contractors (phase run)

- **Status:** Approved 2026-12-07 (decisions 522–530); part of the phase run 35–37.
- **Procedure:** phase run, see `docs/roadmap.md` ("Procedure per phase").
- **Scope:** Monthly consumption of remotely read units is fetched from the metering companies (bved web service, file import as fallback) and shown to tenants as the monthly consumption information of § 6a HeizkostenV; contractors handle their orders through a personal link without account.

## Items and order
| # | Requirement | Depends on | New ADRs |
|---|---|---|---|
| 1 | `183-consumption-information.md` – bved consumption-data web service per metering company, CSV/Excel import, monthly information in the portal, by email or as letters | requirement 028 (heating costs), 145 (portal notifications) | ADR-057 |
| 2 | `184-contractor-link.md` – accept or decline an order, propose a date, messages, report done with photos, upload the invoice | requirement 018 (tickets), 182 (e-invoices), 177 (appointments) | ADR-058 |

## Stop points
- None expected. Tests against a real metering company need access data from a contract; the web service is tested against a stub after the published specification.

## Decisions taken on 2026-12-07
| # | Item | Decision |
|---|---|---|
| 522 | 1 | Two ways with one result: the bved web service "consumption-data" (version 1.2.1) with one access per metering company (address, Basic or OAuth2 client credentials, secrets encrypted), fetched nightly; and a CSV/Excel import with saved column profiles for companies without the service. |
| 523 | 1 | Mapping by the billing unit (property) and the residential unit (unit) numbers of the metering company; our own numbers in the data are used when present; unmapped units are listed for assignment. |
| 524 | 1 | Content (§ 6a): consumption of the previous month in kWh, compared with the previous month, the same month of the previous year and the average user (benchmark of the metering company); heating and hot water, cold water shown when present; a note on estimated or faulty values. |
| 525 | 1 | Monthly in the tenant portal with a notification; without portal by email with PDF; letters as one collected PDF on request. |
| 526 | 1 | The annual data exchange with metering companies (bved Standard 3.10) becomes an investigation. |
| 527 | 2 | One secret link per order, sent by email to the contractor, valid until 30 days after the ticket is closed. |
| 528 | 2 | The contractor accepts or declines (with reason), proposes a date (staff confirm; the appointment goes into the calendar and the tenant is informed by the appointment function), writes messages, reports "done" with photos and a note, and uploads the invoice (an e-invoice becomes the bill of the ticket). |
| 529 | 2 | The contractor sees address, unit, description and photos; name and phone of the tenant only if the tenant agreed in the damage report (new tick) or staff release them; otherwise the management is the contact. |
| 530 | 2 | "Done" sets the ticket to "Waiting" with the note "reported done by the contractor"; staff close it; the tenant sees it in the portal and can object. |

## Open questions
All answered on 2026-12-07.
