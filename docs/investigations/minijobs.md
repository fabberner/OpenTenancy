# Investigation: Minijobs for caretaking, cleaning and gardens

- **Phase:** 24, item 3 (decision 392) – result as document, no code.
- **Date:** 2026-12-03. Figures as of 2026; not legal or tax advice – the Minijob-Zentrale or a tax adviser decides a single case.

## Question
Landlords and managements often employ a caretaker, a cleaner for the staircase or a gardener as minijobber. What do they have to do, what of it needs certified software, and what could OpenTenancy offer without such a certification?

## What the employer has to do

| Topic | Rule 2026 | Source |
| --- | --- | --- |
| **Earnings limit** | 603 € a month (7,236 € a year); coupled to the minimum wage since October 2022 (minimum wage × 130 ÷ 3, rounded up). With the minimum wage of 13.90 € about 43 hours a month. | § 8 SGB IV; [flair](https://flair.hr/de/blog/minijob), [LohnDialog](https://www.lohndialog.de/aktuelles-zur-lohnabrechnung/minijob-lohnabrechnung-2026/) |
| **Commercial or household?** | A minijob for a rented property is **commercial**: with income from letting there is no private household; owners' associations (WEG) cannot use the household cheque either. Only work in one's own household goes through the household cheque. | Minijob-Zentrale: [FAQ rented flats](https://www.minijob-zentrale.de/DE/meta/faq-bereich/anmelden/80_haushaltshilfe_in_ferienwohnung/faq_80_haushaltshilfe_in_ferienwohnung), [WEG and minijobs](https://magazin.minijob-zentrale.de/wohnungseigentuemergemeinschaften-und-minijobs-was-ist-zu-beachten/) |
| **Contributions** | Commercial: flat-rate contributions of the employer, up to about 31 % of the wage (health and pension insurance, flat-rate tax 2 %, levies U1/U2/insolvency); pension insurance is compulsory for the employee unless exempted. | [LohnDialog](https://www.lohndialog.de/aktuelles-zur-lohnabrechnung/minijob-lohnabrechnung-2026/), [Nostradamus](https://nostradamus-software.de/abrechnung-minijob/) |
| **Registration and deregistration** | Electronically to the Minijob-Zentrale with the first payroll, at the latest six weeks after the start (§ 28a SGB IV, § 6 DEÜV); also deregistration, annual report and the contribution statement every month. | [Minijob-Zentrale: Meldungen](https://www.minijob-zentrale.de/DE/fuer-gewerbetreibende/minijob-rechner/rund-um-die-meldung) |
| **How to report** | Only from a payroll program **certified by the ITSG** (systemgeprüft) – or by hand in the **SV-Meldeportal**, the successor of sv.net (switched off on 30 June 2024; login with an ELSTER organisation certificate). | [DRV: SV-Meldeportal löst sv.net ab](https://www.deutsche-rentenversicherung.de/DRV/DE/Ueber-uns-und-Presse/Presse/Meldungen/2023/230929-sv-meldeportal-loest-svnet-ab), [TK](https://www.tk.de/firmenkunden/versicherung/meldeverfahren-faq/faq-sv-meldeportal/sv-net-ist-abgeschaltet-2155552) |
| **Accident insurance** | Commercial employers are members of their statutory accident insurance institution (Berufsgenossenschaft) and report the wages there yearly. | general rule |
| **Working hours** | Commercial minijobs: start, end and length of the daily working time recorded within a week and kept for two years (§ 17 MiLoG); not for minijobs in private households. | [Minijob-Zentrale: Mindestlohn](https://www.minijob-zentrale.de/DE/die-minijobs/arbeitsrechte-im-minijob/mindestlohn/mindestlohn_node.html), [IHK Osnabrück](https://www.ihk.de/osnabrueck/recht-und-fair-play/recht/arbeitsrechtliche-informationen/mindestlohn/aufzeichnungspflichten-nach-dem-mindestlohngesetz-1100552) |
| **Contract and payslip** | Written terms (Nachweisgesetz) and a payslip for every payment (§ 108 GewO); paid leave and continued pay in sickness as for every employee. | general rules |
| **Utility statement** | Wages and employer contributions of caretaker, cleaning and garden work are allocable operating costs (§ 2 no. 9, 10, 14 BetrKV) – not the share for repairs or administration. | BetrKV |

## What needs certified software
Every report to the social insurance – registration, deregistration, monthly contribution statement, annual report – leaves the employer electronically. Software may send it only after the ITSG has checked and certified it (systemprüfung, renewed every year with the rules of the year). Without that certification OpenTenancy cannot send reports; the employer types them into the SV-Meldeportal or uses a certified payroll program or a tax adviser.

Certification would mean: the full payroll of the social insurance (not only minijobs), the yearly change of the rules, a test procedure with the ITSG and liability for wrong reports. That is a product of its own and outside the scope of a property management application.

## What OpenTenancy could offer without certification
1. **Minijobbers as contacts with an employment:** contract (start, end, property, tasks, hourly wage, hours), exemption from pension insurance, accident insurance institution.
2. **Working time records** per day (start, end, duration) – by the management or by the minijobber through the portal – kept two years, with a warning near the earnings limit (603 €) and below the minimum wage.
3. **Reminders as tasks:** registration within six weeks, monthly contribution statement, annual report, deregistration at the end, the yearly accident insurance report.
4. **Payslip as letter** from a template (requirement 019) with wage, hours and the flat-rate contributions shown – a document, not a payroll.
5. **Data for the SV-Meldeportal and the tax adviser:** a sheet with the fields of each report to type in, and an export (CSV) of wages and hours; DATEV posting of wages and contributions (requirement 024).
6. **Costs into the utility statement:** wages and contributions as bills of the cost types caretaker, cleaning, garden, split by property where a minijobber works for several.

## Effort and risks
- **Effort:** points 1–3 and 6 about one phase (data model, portal time records, tasks, cost type mapping); point 4 and 5 a further item each.
- **Risks:** users may take the payslip for a payroll – the texts must say that reports go through the SV-Meldeportal or a certified program; the contribution rates change yearly (configuration, not code); working time records are personal data (deletion after two years plus the retention period of the payroll).

## Proposal
A later phase "Minijobs" with points 1–3 and 6 as its core, 4 and 5 as optional items; no reports to the social insurance and no payroll (decision 392 confirmed). Before planning: ask two or three users how they handle their minijobbers today (adviser, payroll program, by hand) to set the order of the points.

## Not covered
Short-term employment (kurzfristige Beschäftigung), the transition zone (Übergangsbereich, up to 2,000 €) and employees above the limit; service providers (invoices) are already contacts with bills.
