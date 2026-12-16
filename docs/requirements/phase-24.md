# Phase 24 – Utility statement assistant (phase run)

- **Status:** Approved (2026-12-02, decisions 387–389, 392); starts after phase 23 without further questions (decision 390).
- **Procedure:** phase run, see `docs/roadmap.md` ("Procedure per phase").
- **Scope:** the utility statement as a guided flow of six steps with a completeness check before calculating; tenants get the link to the explanation of their statement (phase 22, item 6). At the end the Minijobs investigation (document only).

## Items and order
| # | Requirement | Depends on | New ADRs |
|---|---|---|---|
| 1 | `147-statement-flow.md` – six steps on one page instead of tabs | phase 22 | – |
| 2 | `148-statement-completeness.md` – bills, meter readings, persons, heating checked before calculating; readings requested from tenants; link to the explanation in the letter | 1 | – |
| 3 | Investigation "Minijobs" – `docs/investigations/minijobs.md` | – | ADR if a decision results |

- **Order:** the flow first, the checks fill its step 2; the investigation last.

## The Minijobs investigation (item 3)
Result as document, no code (decision 392). Questions to answer: what a landlord or management must do for a minijobber (caretaker, cleaning, garden) – registration and deregistration with the Minijob-Zentrale (Knappschaft-Bahn-See), contributions and flat-rate tax, accident insurance, the household cheque procedure versus the company procedure, records of working hours (MiLoG) –; which of these may be submitted electronically only with certified ("systemgeprüfte") software and whether sv.net is the practical way; what OpenTenancy could offer without certification (minijobbers as contacts with contract, hours and wages, reminders of deadlines, payslip as letter, costs into the utility statement as allocable caretaker or cleaning costs, export for sv.net); effort, risks and a proposal for a phase.

## Stop points
None beyond the usual ones. Any change to the calculation needs a hand-calculated test (quality rules) – the flow must not change results.

## Decisions taken on 2026-12-02
| # | Item | Decision |
|---|---|---|
| 387 | 1 | The run page becomes one guided flow of six steps (property and period, completeness, costs and keys, calculate and check, letter and preview, send); one can stop and continue; finished steps stay clickable. |
| 388 | 2 | Completeness check before calculating: bills per cost type against the previous period (deviation threshold 20 %, from the plausibility settings), meter readings at start, end and changes of tenant, persons, heating; each finding leads to its fix; missing readings can be requested from tenants through the portal. |
| 389 | 2 | Statement letters to tenants with a portal account get a sentence with the link to the portal help "Understanding your utility statement". |
| 392 | 3 | Minijobs: first an investigation (document); electronic registration and payroll need certified software, so a later phase would cover records, contracts, reminders and cost allocation, with registration through sv.net. |

## Open questions
All answered on 2026-12-02.
