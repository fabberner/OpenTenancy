# Feature: Monthly consumption information (§ 6a HeizkostenV)

- **Phase:** 36 – Consumption and contractors, item 1
- **Status:** Done (2026-12-07), approved 2026-12-07 (decisions 522–526)
- **Replaces in part:** "monthly consumption information (§ 6a)" under "Not included" of requirements 028 and 060

## Goal
Where remotely readable meters are installed, tenants must receive their consumption every month (§ 6a HeizkostenV). The metering companies deliver the values; afterwards OpenTenancy fetches them – through the web service the metering companies agreed on in their association bved, or as a file – and shows each tenant their monthly information in the portal, by email or as a letter.

## Users and roles
- Accesses to metering companies, mapping, import: ADMIN, MANAGER (`MASTER_DATA_WRITE`; access secrets only ADMIN, `ORGANIZATION_SETTINGS`).
- Sending the information: automatic; letters by `LETTER_WRITE`.
- Tenants see their own information in the portal.

## Flow (main scenario)
1. **Access (decision 522):** Settings › Metering services: name of the metering company, base address of its web service, authentication Basic (user, password) or OAuth2 client credentials (token address, client id, secret); secrets encrypted (`SecretBox`); "Test connection" calls `GET /eedbillingunits/count`.
2. **Mapping (decision 523):** "Fetch billing units" lists the billing units of the company (`GET /eedbillingunits`) with their service status; each is assigned to a property (proposal by our number `pmnumber`, else by address). Residential units of the data are assigned to units by `pmnumber` (our unit reference) or by hand; the number of the metering company is stored on the property (billing unit) and unit (residential unit).
3. **Fetch (decision 522):** nightly per access and billing unit `GET /billingunits/{id}/consumptions/periods` and the new periods; per residential unit and service the consumption (amount, unit KWH/M3/HCU, converted, estimated, errors, remark codes) and the benchmarks are stored per month. A manual "Fetch now" exists.
4. **File import (decision 522):** Settings › Metering services › "Import file": CSV or Excel; columns mapped once (billing unit, residential unit, month, service, amount, unit, benchmark optional) and saved as profile per company; the same storage as the web service.
5. **Information (decisions 524–525):** for every unit with a consumption of the previous month and the current lease: the monthly information – consumption in kWh per service, compared with the previous month, the same month of the previous year (from the stored months) and the average user (benchmark), a note for estimated or faulty values, a short text on the legal background and contact of the management. Tenants with portal account see it under "Consumption" with a notification; tenants without portal get an email with PDF; "Letters" creates one PDF for the rest. Generated around the 10th of the month, or when the data arrive.
6. **Staff view:** on the property and unit a chart of the monthly consumption; a list of units without data or with remark codes (e.g. NO_RADIO_EQUIPMENT).

## Edge cases and error cases
- A unit without remote reading gets no information; the remark codes of the company are shown to staff.
- A lease change within the month: the information goes to the tenant of the last day of the month.
- HCU without conversion is shown as units without kWh and with the note that a conversion is missing.
- Failed fetches are retried the next night; three failures in a row create a task for the admin.
- The web service is tested against a stub implementing the published OpenAPI document (no real company in tests).

## Data
- `metering_service` (name, base_url, auth type, user, secret encrypted, token_url, client_id, file profile jsonb), `metering_billing_unit` (service, msc number, property), `metering_residential_unit` (billing unit, msc number, unit), `monthly_consumption` (residential unit, period, service, amount, unit, converted, estimated, errors, remark codes, benchmark, source API/FILE), `consumption_information` (lease, period, sent channel, document_id, read_at).
- Module `property` (consumption), `communication` (sending).

## API
- `/metering-services` (CRUD, test, billing units, mapping, fetch now, import file), `/units/{id}/consumption`, `/properties/{id}/consumption`, portal `/portal/consumption`.

## Acceptance criteria
- [x] The client fetches billing units and periods from a stub of the bved specification 1.2.1 with Basic and OAuth2 (integration tests).
- [x] The file import with a saved profile stores the same data (integration test).
- [x] The information contains the previous month, previous-year month and benchmark comparison with a hand-calculated example (unit test).
- [x] Portal, email and letter channels as decided; E2E: import a file, tenant sees the information in the portal.

## User documentation
- **Help:** new chapter "Consumption information" (`consumption-information.md`, de/en: metering services, mapping, import, what tenants get; legal background § 6a HeizkostenV, not legal advice); "Tenant portal" (consumption); screenshots.
- **What's new**; website feature text.

## Deviations from the plan
- **Module:** a new module `metering` (accesses, data, information, job); the portal endpoint lives in `portal` (`PortalConsumptionController`). Tables as planned; `metering_service.auth_type` FILE marks accesses without web service, `metering_billing_unit.period_updates` remembers the last update of every fetched period.
- **Settings page:** Settings › Organization › Metering services (visible with `MASTER_DATA_WRITE`; adding, changing and deleting accesses only with `ORGANIZATION_ADMIN`).
- **Mapping proposals:** the billing unit by "our number" = name or ID of the property, the residential unit by our number or the company's number = name of a unit of that property (units have no separate reference number).
- **Failures:** three failed fetches in a row notify the administrators with the new notification kind `METERING_FAILED` (bell and email) instead of a task; the counter is reset by a successful fetch.
- **Information:** created every night after the fetch for every unit with data of the previous month (not only around the 10th); "Create information now" for any month. One PDF per lease, unit and month, stored as document (category STATEMENT) of the lease; portal users get it as a shared document (which notifies them), others by email (`EmailSource.CONSUMPTION`) with the PDF, the rest as collected letters ("Letters to print"). The portal page computes the months live from the data while the lease ran on the last day of the month.
- **Staff view:** the property shows a table of its units (assigned, newest month, remark codes) instead of a chart; the unit shows a chart per service with the benchmark and a table view.
- **Security:** web service addresses must be HTTPS (HTTP only with `app.metering.allow-http`, used by the tests); no redirects; responses are never logged.
- **Not done:** the information as a separate "read" state per tenant (`read_at`); the portal document's read state applies.

## Not included
The annual exchange with metering companies (bved Standard 3.10, decision 526 – investigation), meter readings for the heating cost statement from the web service, cooling.
