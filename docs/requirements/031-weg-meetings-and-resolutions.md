# Feature: WEG owners' meetings, resolutions and resolution register

- **Phase:** 6 – Portals and extensions, item 5
- **Status:** Done

## Goal
The management convenes the owners' meeting at least once a year (§ 24 WEG), runs it with attendance, proxies and votes, writes the minutes and keeps the resolution register (Beschlusssammlung, § 24 (7) WEG). Budgets, annual statements, special levies and key changes refer to their resolutions, so it is always clear on which basis money was charged. Written resolutions outside a meeting (§ 23 (3)) and the advisory board (Verwaltungsbeirat) complete the item.

## Users and roles
`CONDOMINIUM_WRITE` (ADMIN, MANAGER, CLERK) prepares meetings, records attendance, votes and resolutions and maintains the register and advisory board; every role reads. Owners see invitations, minutes and the register in the owner portal (item 6).

## Flow (main scenario)
1. **Prepare:** the user creates a meeting (date, time, place, online participation yes/no if resolved) and its agenda: items with title, explanation, proposed resolution, kind (resolution or information only), required majority (simple, qualified per § 21 (2), unanimous) and optional links (budget draft, annual statement, special levy draft, key change).
2. **Invite:** the invitation letter (template with agenda and attachments such as budget, annual statement, individual statements) goes to all owners – by email if the owner has an address, otherwise by post (one PDF for printing); the program warns if the date is less than 3 weeks after sending (§ 24 (4)).
3. **Meeting:** attendance list per unit (present in person, online, represented by proxy with holder, absent); votes per agenda item – either totals (yes/no/abstain) or per owner; the program computes the result by the community's voting principle (head, unit or share) and the required majority, and shows it live (reference example "Vote with head and share principle" in `phase-6.md`).
4. **Close:** the minutes PDF is generated (attendance, items, votes, results, wording of resolutions); signed outside the program and uploaded as scan; each resolution (accepted or rejected) enters the resolution register at once with its consecutive number.
5. **Effects:** accepted resolutions linked to a budget, annual statement, special levy or key change can be applied from the resolution (activates the budget, finalizes the statement, charges the levy, sets the key) – with the permission of that action.
6. **Written resolution:** a proposal is sent to all owners; consents are recorded per owner with date; it passes with all consents (or the majority allowed by a prior resolution) and enters the register.
7. **Register:** list per community with number, date, kind (meeting, written, court decision), wording, result, annotations (challenged on …, annulled by court on …, revoked by resolution no. …); searchable; PDF export for buyers and the advisory board.
8. **Advisory board:** members (owners), chair, elected by resolution, term.

## Rules
- **Votes:** head principle – one vote per owner (several units of one owner = one vote; joint owners of a unit vote together, one vote); unit principle – one vote per unit; share principle – the unit's MEA. Abstentions and invalid votes are not counted; a simple majority needs more yes than no votes; qualified (§ 21 (2) no. 1): yes more than 2/3 of the votes cast **and** more than half of all co-ownership shares; unanimous: all owners (not only those present) agree.
- No quorum is required (since 2020); the program still shows the represented shares.
- Proxies need text form; one holder can represent several owners; the proxy document can be attached.
- The register numbers resolutions per community in order of entry, without gaps; entries are never deleted; corrections are annotations with date.
- Rejected proposals are entered as well (with result "rejected"), as courts expect for completeness.
- Minutes and register contain owner names (attendance, votes per owner only if voted by name) – they are shown to owners of the same community only.

## Edge cases and error cases
- Invitation less than 3 weeks before → warning, sending still possible (urgent cases).
- Vote count with more votes than represented → error.
- Unit with joint owners voting differently → the unit's vote is invalid (counted as invalid, not as abstention).
- Meeting cancelled → status CANCELLED; a new invitation is needed.
- Resolution applied to a budget that was changed after the invitation → warning, the user confirms the resolved version.

## Data
- **Meeting:** `communityId`, `kind` (ORDINARY, EXTRAORDINARY), `date`, `place`, `online`, `status` (PLANNED, INVITED, HELD, CANCELLED), `invitationSentAt`, `minutesDocumentId`, `signedMinutesDocumentId`, `chairName`.
- **AgendaItem:** `meetingId`, `position`, `title`, `explanation`, `proposal`, `kind` (RESOLUTION, INFORMATION), `majority` (SIMPLE, QUALIFIED, UNANIMOUS), links (`budgetId`, `statementId`, `specialLevyDraft`, `keyChange`).
- **Attendance:** `meetingId`, `unitId`, `mode` (PRESENT, ONLINE, PROXY, ABSENT), `proxyHolder`, `proxyDocumentId`.
- **Vote:** `agendaItemId`, either totals (`yes`, `no`, `abstain`) or per owner (`contactId`, `unitId`, `choice`).
- **Resolution:** `communityId`, `number`, `date`, `kind` (MEETING, WRITTEN, COURT), `meetingId`/`agendaItemId`, `wording`, `result` (ACCEPTED, REJECTED), `appliedAt`; **ResolutionAnnotation:** `date`, `kind` (CHALLENGED, ANNULLED, REVOKED, NOTE), `text`.
- **WrittenResolution:** `proposal`, `sentAt`, consents per owner (`contactId`, `date`, `consent`).
- **AdvisoryBoardMember:** `communityId`, `contactId`, `chair`, `from`, `to`, `resolutionId`.

## Implementation plan
- **Backend (`condominium`):** changesets; `VoteCounter` (pure; head/unit/share, majorities, joint owners, invalid votes; reference example and further cases); `MeetingService` (agenda, invitation via letters/email with attachments, attendance, votes, close with minutes PDF), `ResolutionRegister` (numbering under lock, annotations, PDF export), `WrittenResolutionService`, application of resolutions through the services of items 3 and 4; letter templates "invitation" and "written resolution" (communication, requirement 019) with agenda placeholders; controllers `/communities/{id}/meetings`, `/meetings/{id}/…`, `/communities/{id}/resolutions`, `/communities/{id}/advisory-board`.
- **Frontend:** community tab "Meetings" (list, editor for agenda, invitation dialog, meeting mode page optimised for a tablet: attendance and votes with live result), "Resolutions" (register with search, annotations, export), advisory board; i18n en/de.
- **Tests:** `VoteCounterTest` with hand-calculated cases (reference example, qualified majority with share condition, unanimous, joint owners split vote, proxies), integration tests (invitation warning, register numbering without gaps under concurrency, effects applied once, isolation, permissions), PDF content of minutes; Vitest; E2E: demo WEG meeting with two items, votes, close, register shows both, budget activated from the resolution.
- **Demo data:** a held meeting 2027 of "Ahornweg 5" with resolutions (budget 2027, roof repair from reserve), signed minutes placeholder, advisory board with chair.

## Acceptance criteria
- [x] The reference vote is accepted by head principle and rejected by share principle.
- [x] Qualified majority requires both 2/3 of votes cast and more than half of all shares.
- [x] Every resolution (accepted or rejected, meeting, written or court) enters the register with consecutive number and cannot be deleted.
- [x] The invitation warns below 3 weeks; it goes by email or post per owner.
- [x] Applying a resolution activates the linked budget, finalizes the statement or charges the levy exactly once.

## Implementation notes
- **Database** (changeset `0057`): `meeting`, `agenda_item` (kind, majority, at most one effect: `budget_id`, `community_statement_id`, `special_levy` or `key_change` as JSON; vote totals), `attendance` (per unit, proxy holder masked in the audit log), `vote` (per owner and unit), `resolution` (number unique per community, assigned under an advisory lock; a trigger refuses deletes), `resolution_annotation` (never deleted either), `written_resolution` with `written_consent`, `advisory_board_member`; email sources MEETING and WRITTEN_RESOLUTION. Demo data `0058`: the held meeting of 5 December of the previous year with the resolutions on the budget (applied), the roof repair and the advisory board (chair Olivia Ahorn).
- **Counting:** `VoteCounter` (pure; head principle with joint owners as one voter and several units of the same owners counted once, unit and share principle; simple, qualified and unanimous majority; invalid votes of joint owners voting differently; totals checked against the represented weight). Votes are only accepted for represented units and their owners.
- **Meetings:** `MeetingService` prepares, invites (invitation PDF stored with the property, emailed to owners with an address, the others are listed for the post; the linked annual statement is attached), records attendance and votes, closes (every resolution item needs valid votes; accepted and rejected items enter the register; the minutes PDF is stored) and takes the signed minutes as upload. `ResolutionService` keeps the register (search, annotations, court decisions, PDF), written resolutions (all owners must consent, or a simple majority by the voting principle if a prior resolution allows it) and the advisory board (owners only).
- **Applying resolutions:** `POST /resolutions/{id}/application` (`ACCOUNTING_APPROVE`) applies an accepted resolution exactly once: activates the budget (from January of its year or the month after the resolution, continuing), finalizes the annual statement (settlements due 30 days after the resolution by default), charges the special levy or creates the allocation rule of the key change; the resolution number is the reference on budget, statement and levy.
- **Deviations from the plan:** applying a key change also requires `ACCOUNTING_APPROVE` (one permission for all effects); the invitation attaches only the linked annual statement (budgets have no PDF yet, individual statements follow with the owner portal); the warning "budget changed after the invitation" is not implemented; the UI enters votes per owner, totals only through the API; proxy documents are not uploaded in the UI (column prepared); the numbering is serialized by an advisory lock and a unique index instead of a separate concurrency test.

## Not included
Video conferencing, electronic voting by owners in the portal, electronic signatures of minutes, court procedures (only their result is entered), meeting room booking, automatic agenda proposals from owners (owners write to the management).

## Open questions
Q23–Q26 – see `phase-6.md`.
