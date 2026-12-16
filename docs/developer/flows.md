# Flows

Sequence diagrams of the main background and business flows. Class names are in the backend module named in the
participant.

## Charge generation

Charges are the receivables of a lease (rent, prepayments, deposit instalments). They are generated from the rent terms
(requirement 007, decision 30).

```mermaid
sequenceDiagram
    autonumber
    participant J as NightlyJobs with ChargeJob (accounting, at night or made up for)
    participant L as LeaseChangedListener (accounting)
    participant T as tenancy (lease saved, rent term, prepayment)
    participant CS as ChargeService
    participant G as ChargeGenerator (pure)
    participant DB as PostgreSQL

    J->>DB: organizations with a missed run (job_state)
    loop every organization, every active lease (own transaction)
        J->>CS: TenantContext.callWithTenant(id, generate(lease))
        CS->>DB: lease with its rent terms (LeaseBillingQuery)
        CS->>G: due charges up to the end of the month
        G-->>CS: charges (idempotent: by lease, type and period)
        CS->>DB: insert new charges only
    end
    J->>DB: done until now, or a retry and an operating_problem
    T-->>L: LeaseChanged event (after commit)
    L->>CS: regenerate the lease's future charges
```

## Bank import and matching

```mermaid
sequenceDiagram
    autonumber
    actor Accountant
    participant C as BankAccountController (accounting)
    participant PS as PaymentService
    participant P as CsvStatementParser / Camt053Parser
    participant M as PaymentMatcher (pure)
    participant DB as PostgreSQL

    Accountant->>C: POST /api/v1/bank-accounts/{id}/imports (CSV or CAMT.053)
    C->>PS: importStatement(account, file)
    PS->>P: parse lines
    P-->>PS: bookings (date, amount, IBAN, name, purpose, reference)
    PS->>DB: skip known bank references, insert payments + bank_statement_import
    loop every incoming payment
        PS->>M: candidates by payment reference, sender IBAN, name and amount
        M-->>PS: an unambiguous lease with a matching amount → allocated automatically<br/>else open with suggestions
        PS->>DB: payment_allocation
    end
    PS-->>C: counts (new, matched, open)
```

## Utility statement run

Requirements 015, 016, 074–076.

```mermaid
sequenceDiagram
    autonumber
    actor Accountant
    participant SC as StatementController (accounting)
    participant SS as StatementService
    participant Calc as StatementCalculator (pure)
    participant Pl as StatementPlausibility (pure)
    participant Send as StatementSendingService
    participant Let as StatementLetters + StatementLetterData
    participant DB as PostgreSQL

    Accountant->>SC: POST /statement-runs (property, period)
    Accountant->>SC: POST /statement-runs/{id}/calculation
    SC->>SS: calculate
    SS->>DB: units, leases, persons, bills (period shares), rules, meters, heating setup
    SS->>Calc: Input
    Calc-->>SS: statements with lines, warnings, heating steps
    SS->>DB: replace statements; lines with their statement position (snapshot)
    SS->>Pl: costs, previous final run, bills, leases, consumption
    Pl-->>SS: plausibility warnings
    SS->>DB: run: warnings, calculated_at
    Accountant->>SC: POST /statement-runs/{id}/finalization (version)
    SC->>SS: calculate once more, status FINAL
    Accountant->>SC: POST /statements/{id}/letter, …/sending or …/email
    SC->>Send: letter: previous year, prepayments, meters, contact
    Send->>Let: render (template UTILITY_STATEMENT, ADR-027)
    Let-->>Send: PDF → document of the lease
    Send->>DB: sending: balance charge, new prepayment (PrepaymentAdjustment), portal visibility
```

## Bulk runs

Long operations on many records (serial letters, rent increases, statement actions) run as bulk runs (ADR-018).

```mermaid
sequenceDiagram
    autonumber
    actor User
    participant C as BulkRunController (shared.bulk)
    participant S as BulkRunService
    participant R as BulkRunner (every 10 s, ShedLock)
    participant A as BulkAction (module, e.g. IncreaseLetterBulkAction)
    participant DB as PostgreSQL

    User->>C: POST bulk run (kind, targets, parameters)
    C->>S: check permission and targets
    S->>DB: bulk_run QUEUED + bulk_run_item per target
    R->>DB: queued runs of all organizations
    loop items within the time budget
        R->>A: execute(item) as the user and organization that started it
        A-->>R: outcome (done, skipped, failed with a code)
        R->>DB: item status
    end
    R->>DB: run FINISHED (or continue in the next job)
    User->>C: GET bulk run (progress, results)
```

## Email outbox

Emails are never sent inside a business transaction (ADR-014).

```mermaid
sequenceDiagram
    autonumber
    participant M as Module (e.g. StatementSendingService)
    participant D as EmailDispatch (communication)
    participant J as EmailJob (every minute, ShedLock)
    participant ES as EmailSender (SMTP)
    participant DB as PostgreSQL

    M->>D: queue(recipient, template, attachments)
    D->>DB: outgoing_email QUEUED (same transaction as the business change)
    J->>DB: queued emails of all organizations
    loop every email
        J->>ES: send (template EMAIL_* rendered, attachments from S3)
        ES-->>J: ok or error
        J->>DB: SENT, or tried again for about a day, then FAILED and the sender is told (requirement 209)
    end
```

## Document generation from templates

ADR-027, requirement 056.

```mermaid
sequenceDiagram
    autonumber
    participant M as Module (e.g. StatementLetters)
    participant DT as DocumentTemplates (templates)
    participant LF as LetterFrames
    participant TE as SafeTemplateEngine (restricted Thymeleaf)
    participant PDF as PdfRenderer (OpenHTMLtoPDF)
    participant A as DocumentArchive (documents, S3)

    M->>DT: render(type, variables, locale, frame)
    DT->>DT: the organization's own copy in the language, else the shipped template
    DT->>LF: letter frame (letterhead, address, information block, footer)
    DT->>TE: template + computed variables (no expressions, no calls)
    TE-->>DT: HTML
    DT->>PDF: HTML in the frame
    PDF-->>M: PDF bytes
    M->>A: store for the lease, property or contact
```

## Processes

Process templates guide multi-step work (moves, sales, statements), ADR-030.

```mermaid
sequenceDiagram
    autonumber
    participant M as Module (e.g. StatementService.finalizeRun)
    participant E as ApplicationEventPublisher
    participant L as ProcessSignalListener (processes)
    participant PS as ProcessService
    participant J as ProcessScheduleJob
    participant DB as PostgreSQL

    M->>E: ProcessSignal(kind, action, subject)
    E->>L: after the business change
    L->>PS: apply in a savepoint (a failure never undoes the business change)
    PS->>DB: matching running processes: complete the step, open the next ones, tasks with deadlines
    J->>DB: schedules due (e.g. yearly statement): start processes
```
