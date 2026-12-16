# Phase 13 – Statements, users and developer documentation (phase run)

- **Status:** Approved (2026-11-28). The domain questions were answered in the conversation of 2026-11-28, with all recommendations confirmed. The new statement layout was shown as a mock-up and approved; changes may follow later. The decisions are recorded as 242–248 in `domain-model.md`. Implementation follows Phase 12 without a separate approval of these documents.
- **Procedure:** phase run, see `docs/roadmap.md` ("Procedure per phase").
- **Scope:** requirements 074–079.

## Items and order
| # | Requirement | Content | Depends on |
|---|---|---|---|
| 1 | `074-statement-positions.md` | statement positions (cost types grouped, named and ordered), default in the settings and changeable per property; mixed allocation keys (e.g. 50 % area, 50 % persons) | – |
| 2 | `075-statement-layout.md` | the new layout of the utility statement (result first, one line per position with the calculation, heating page, § 35a page, explanations), comparison with the previous year | 1 |
| 3 | `076-statement-plausibility.md` | seven new checks against the previous year, duplicates, prepayments and consumption outliers, thresholds in the settings | 1 |
| 4 | `077-role-preset.md` | "All roles" shortcut when inviting and in the role dialog (small management companies) | – |
| 5 | `078-developer-docs.md` | `docs/developer/` with architecture, modules, request flow, generated ER diagrams per module, sequence diagrams, API guide and `.http` files | – |
| 6 | `079-house-rules.md` | house rules per property from a sample template with a form, stored as a document with versions, attached to lease contracts, shown in the tenant portal | – |

**Local verification** as in Phase 12.

## Cross-cutting design
- **Statements stay one calculation** (requirement 015). Positions and the layout change what is shown and how cost types are grouped, not how the costs are split. The existing statement tests must stay green unchanged, except the mixed key, which adds cases.
- **Jurisdiction:** positions, layout and checks apply to all jurisdictions. The legal texts (§ 35a, HeizkostenV, the objection deadline) appear only for Germany, as today.
- **Help:**
  - `utility-statements` (new layout, positions, checks, screenshots of the new PDF pages);
  - `cost-types` (positions, mixed key);
  - `users-and-roles` (preset);
  - new section `properties.md#house-rules`;
  - `portal-tenant` (house rules);
  - "What's new" per item.

  The developer docs are in `docs/developer/`, not in the application help.

## Not in this phase
- Per-user permission checkboxes, restricting users to properties, custom roles (decision 246).
- A Postman collection (decision 247).
- Electronic signatures or tenant acknowledgement of house rules.
