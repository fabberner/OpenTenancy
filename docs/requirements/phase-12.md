# Phase 12 – Reports and landlord finances (phase run)

- **Status:** Approved (2026-11-28). The domain questions were answered in the conversation of 2026-11-28 (all recommendations confirmed, with the changes below) and are recorded as decisions 219–241 in `domain-model.md`.
  - **Changes to the recommendations:**
    - charts for owners in the owner portal come in this phase (decision 233);
    - tenants see missing rent in the portal, after a configurable number of days (decisions 221, 222);
    - the due date is configurable per lease (decision 220).
  - The user asked for implementation without a separate approval of these documents.
- **Procedure:** phase run, see `docs/roadmap.md` ("Procedure per phase").
- **Scope:** the eight items of Phase 12 in the roadmap, requirements 066–073. They were added on 2026-11-28 before the self-hosting package, which moved to Phase 14 (decision 219).

## Items and order
| # | Requirement | Content | Depends on | New ADRs |
|---|---|---|---|---|
| 1 | `066-due-dates-and-arrears.md` | due date per lease (default third working day), days after which rent counts as missing, missing rent in the tenant portal, arrears by age | – | – |
| 2 | `067-expense-groups.md` | cost types for expenses that are not passed on (maintenance, management, financing …) with an expense group and a tax category | – | – |
| 3 | `068-reports.md` | menu "Reports" with charts and tables: letting, rents and arrears, costs, finances; two charts on the dashboard | 1, 2 | ADR-035 |
| 4 | `069-exports.md` | Excel and CSV exports of the reports and the main lists, charts as PNG, permission `REPORT_EXPORT` | 3 | – |
| 5 | `070-loans.md` | loans per property and owner with repayment plan, special repayments, interest changes, assignment of bank payments, task before the fixed interest ends | 2 | – |
| 6 | `071-tax-overview.md` | income and expenses per property, owner and year with the labels of the "Anlage V", depreciation (AfA), maintenance spread over 2–5 years, Excel for the tax advisor | 2, 5 | – |
| 7 | `072-deposits.md` | deposit instalments, interest, overview of all deposits, deposit settlement at move-out with letter | 1 | – |
| 8 | `073-owner-portal-charts.md` | charts for owners in the owner portal: income and expenses, vacancy, cost development of their units | 3 | – |

Each item has its own branch and pull request.

**Local verification** (GitHub Actions unavailable until early December 2026), as in Phases 10 and 11, before each merge:
- backend `./gradlew build`;
- frontend lint, format check, unit tests, build and license check;
- the affected E2E tests on a fresh demo database;
- help screenshots of the changed chapters.

## Cross-cutting design
- **Reports are computed from the existing data, never stored.**
  - Each report is one SQL query (jOOQ) over charges, payments, bills, statements, leases and units. RLS applies as everywhere.
  - Results are cached per request only. With 200 units and 10 years the queries stay below one second; a test checks this with generated data.
  - Monthly series use `generate_series` over the months of the period.
- **Charts (ADR-035):**
  - **Library:** Chart.js (MIT), wrapped in one component `pm-chart`. Types: line, bar, stacked bar, doughnut.
  - **Colors:** from the theme tokens, so light and dark mode work.
  - **Accessibility:** every chart has a table view ("Show as table"), and the numbers are always available as text.
  - **Download:** PNG (white background).
  - **Loading:** the library loads only on report pages (lazy route chunk), so the dashboard loads one small chart chunk.
- **Filters:** property, owner, period (from–to months, default the last 12 months or the last calendar year depending on the report) and comparison years. They are kept in the URL as in the lists (requirement 044).
- **Amounts:** BigDecimal in the backend, sent as strings (as today), and formatted in the frontend. Charts use numbers only for drawing, never for sums.
- **Permissions (ADR-016):**
  - All staff roles see the reports (decision 224).
  - **New `REPORT_EXPORT`** (ADMIN, MANAGER, ACCOUNTANT): exports of reports and lists, written to the audit log.
  - **New `FINANCE_READ`** (ADMIN, MANAGER, ACCOUNTANT, READONLY): loans, the tax overview and the finance report (decision 236). CLERK does not see financing data.
  - Loans are written with `ACCOUNTING_WRITE`, deposits as today with `MASTER_DATA_WRITE` and `ACCOUNTING_WRITE`.
- **Jurisdiction (ADR-033):**
  - The tax overview, AfA and § 82b are German tax law: they are offered for properties in Germany only, with the hint of requirement 064 elsewhere (legal area `TAX`, new).
  - The default due date follows `RentDueLaw`.
  - The deposit settlement is offered everywhere. The interest note and the § 551 texts appear only for Germany.
- **Personal data:**
  - Reports show tenant names like the lists today, but no contact details.
  - Exports with names are logged in the audit log (who, which export, when; no content).
  - The tax overview contains no tenant names, only sums.
- **Demo data:** a new dev changeset adds three years of history to organization A:
  - bills 2024–2026 including maintenance and management expenses;
  - leases that ended and started (for turnover);
  - final statements 2024 and 2025;
  - one loan for Lindenhof;
  - deposits with instalments and one settled deposit.

  The Austrian and Swiss properties get a few bills.
- **Help:**
  - new chapter `reports` (de/en) with one section per report page, each with a screenshot;
  - updated chapters: `leases` (due date, deposit), `portal-tenant` (missing rent), `portal-owner` (charts), `cost-types` (expense groups), `bills` (spreading maintenance);
  - new chapters `loans` and `tax-overview`;
  - `dashboard` (charts), `users-and-roles` (new permissions);
  - "What's new" per item.

## Domain decisions (summary)
The decisions are numbered 219–241 in `domain-model.md`. The main rules per item are in the requirement documents.

## Not in this phase
- Tax forms themselves (ELSTER), line numbers of the Anlage V, degressive depreciation, special depreciation (§ 7b EStG).
- External comparison values (operating cost index of the tenants' association).
- Forecasts and budgets for rentals; bank connection (roadmap "Later").
- Reports for WEG house money and reserves (WEG has its own statements).
