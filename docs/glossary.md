# Glossary

German property management has many terms without a one-to-one English equivalent. This list maps the German term
(as used in the German interface and in German law), the English term of the interface and the name in the code. The
entities and their fields are described in [the domain model](domain-model.md); the rules behind them in the
decisions there and in [the ADRs](decisions.md).

## Objects and people

| German | English (interface) | Code | Meaning |
|---|---|---|---|
| Organisation (Mandant) | Organization | `Organization`, column `tenant_id` | A landlord or management company; the unit of multi-tenancy (ADR-002). "Tenant" in the technical sense means this, not a renter. |
| Benutzer | User | `User` | A staff login of an organization with roles (`ADMIN`, `MANAGER`, `CLERK`, `ACCOUNTANT`, `READONLY`). |
| Portalzugang | Portal access | `PortalAccount` | Login of a tenant or owner for the portal; never a `User` (ADR-019). |
| Liegenschaft | Property | `Property` | A plot with one or more buildings, managed as a whole. |
| Gebäude | Building | `Building` | A building of a property. |
| Mietobjekt, Einheit | Unit | `Unit` | Flat, commercial unit, garage or parking space. |
| Eigentümer | Owner | `Ownership` (with the owner's `Contact`) | Owner of a property or of a unit, with a share. |
| Kontakt | Contact | `Contact` | A person or company; roles (tenant, owner, service provider) follow from relations. |
| Mieter | Tenant | `LeaseParty` with role `TENANT` | A party of a lease. |
| Mitbewohner | Occupant | `LeaseOccupant` | Lives in the unit without being a party of the lease. |
| Handwerker, Dienstleister | Contractor, service provider | `Contact` (company) | Receives orders from tickets and bills. |
| Zähler, Zählerstand | Meter, reading | `Meter`, `MeterReading` | Water, heat, electricity, gas meters and their readings. |

## Leases and rent

| German | English (interface) | Code | Meaning |
|---|---|---|---|
| Mietvertrag | Lease | `Lease`, `LeaseUnit` | A lease covers one or more units (e.g. flat plus garage). |
| Miete, Mietstaffel | Rent, graduated rent | `RentTerm`, `RentComponent` | Rent from a date, split into base rent, advances and surcharges. |
| Indexmiete, Mieterhöhung | Index rent, rent increase | `RentIncrease`, `PriceIndexValue` | Increase by the consumer price index or the local comparative rent. |
| Kaution | Deposit | `Deposit` | Security deposit of a lease. |
| Belegung | Occupancy | `OccupancyPeriod` | Number of persons per period, used for allocation by persons. |
| Kündigung | Termination | process and lease end | Ends a lease; starts the handover and re-letting. |
| Wohnungsübergabe | Handover | `HandoverProtocol` | Move-in or move-out protocol with readings, keys and photos. |
| Wiedervermietung, Exposé | Re-letting, listing | `Listing` | Advertising a vacant unit. |
| Wohnberechtigungsschein (WBS) | Housing entitlement certificate | unit fields `subsidy…` | Required for subsidized flats. |

## Money

| German | English (interface) | Code | Meaning |
|---|---|---|---|
| Sollstellung, Forderung | Charge | `Charge` | What is due: rent, advances, house money, settlements. |
| Zahlung | Payment | `Payment`, `PaymentAllocation` | A booking from a bank statement, allocated to charges. |
| Offene Posten | Open items | charges not fully paid | Basis of dunning. |
| Mahnung | Dunning notice | `DunningNotice`, `DunningLevel` | Reminder for open items, in levels. |
| SEPA-Lastschriftmandat, Lastschrift | SEPA mandate, direct debit | `accounting.DirectDebit…` | Permission to collect by direct debit. |
| Gläubiger-Identifikationsnummer | Creditor identifier | `CreditorId` | Needed for SEPA direct debits. |
| Rechnung, Beleg | Bill | `Bill` | An incoming invoice; the basis of costs in statements. |
| Kostenart | Cost type | `CostType` | Category of a cost, e.g. property tax or caretaker (Betriebskostenverordnung). |
| Umlageschlüssel | Allocation key | `AllocationKey`, `CostAllocationRule` | How a cost is shared: area, units, persons, consumption, co-ownership share. |
| Haushaltsnahe Dienstleistungen (§ 35a EStG) | Household-related services | statement lines | Share of labour costs that tenants or owners can deduct from tax. |
| DATEV-Export | DATEV export | `accounting.Datev…` | Bookings for the tax adviser. |

## Statements

| German | English (interface) | Code | Meaning |
|---|---|---|---|
| Nebenkostenabrechnung, Betriebskostenabrechnung | Utility statement | `UtilityStatementRun`, `UtilityStatement` | Yearly statement of the advances against the apportionable costs (§ 556 BGB). |
| Heizkostenabrechnung | Heating cost statement | `HeatingSetup`, part of the utility statement | Heating and hot water by consumption (Heizkostenverordnung). |
| Messdienst | Metering company | `metering` | Company that reads heat and water meters and delivers consumption data. |
| Unterjährige Verbrauchsinformation | Monthly consumption information | `metering`, portal | Monthly information of tenants about their consumption (§ 6a HeizkostenV). |
| Eigentümerabrechnung | Owner statement | `accounting.OwnerStatement…` | Income and costs of an owner's units for a period. |

## Condominium (WEG)

| German | English (interface) | Code | Meaning |
|---|---|---|---|
| Wohnungseigentümergemeinschaft (WEG) | Owners' association, community | `Community` | The owners of a property divided into units (WEG). |
| Miteigentumsanteil (MEA) | Co-ownership share | allocation key `CO_OWNERSHIP_SHARE` | Share of a unit in the common property. |
| Wirtschaftsplan | Budget | `Budget`, `BudgetLine` | Planned costs of a year; the basis of the house money. |
| Hausgeld | House money | charge type `HOUSE_MONEY`, `UnitAccount` | Monthly advance of an owner. |
| Erhaltungsrücklage | Maintenance reserve | `Reserve` | Savings of the community for repairs. |
| Sonderumlage | Special levy | `SpecialLevy` | One-off payment decided by the owners. |
| Jahresabrechnung | Annual statement | `CommunityStatement`, `UnitStatement` | Yearly statement of the community and of every unit. |
| Eigentümerversammlung | Owners' meeting | `Meeting`, `AgendaItem`, `Vote` | Meeting with invitation, agenda, votes and minutes. |
| Beschluss, Beschlusssammlung | Resolution, register of resolutions | `Resolution` | Decisions of the owners, kept forever (§ 24 WEG). |
| Verwaltungsbeirat | Advisory board | `AdvisoryBoardMember` | Owners elected to support and check the manager. |

## Daily work

| German | English (interface) | Code | Meaning |
|---|---|---|---|
| Schadensmeldung, Auftrag | Ticket | `Ticket` | A damage report or order, also from the portal. |
| Aufgabe | Task | `Task` | A to-do with a due date, also created by the application. |
| Prozess, Checkliste | Process | `ProcessTemplate`, `Process`, `ProcessStep` | A checklist with deadlines on an object, e.g. a move-out (ADR-030). |
| Begehung | Site inspection | `SiteInspection` | A walk through a property with findings. |
| Wartungsvertrag | Service contract | `ServiceContract` | Recurring maintenance by a contractor. |
| Portalanfrage | Portal request | `PortalRequest` | A request of a tenant or owner from the portal (ADR-029). |
| Verkauf | Sale | `Sale`, `SaleItem`, `SaleBuyer` | Sale of units or a property with the change of owners. |
