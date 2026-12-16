# Feature: Help, screenshots and website – what was planned and not written

- **Phase:** 42 – Planned, not built
- **Status:** Approved (2026-12-15); done
- **Gaps:** L67 (requirement 034), L70 (requirement 058), L72 (requirements 095, 157, 175), L73 (requirements 122, 136), L74 (phase 11, requirement 064), L76 (requirements 118, 138, 154, 164, 175), L77 (requirements 149, 106)

## Goal
- **Today:** the features are built, but parts of their documentation planned in the requirements are missing: links between chapters, sections about picture groups, dropped invoices, income and expenses and letters in the portal, the sentence on German law in many legal backgrounds, several screenshots (per step, on the phone, a PDF), a login screenshot and a contribution section on the website.
- **Afterwards:** the help and the website say what the requirements promised, in both languages, and a test keeps the legal-background rule from being forgotten again.

## Users and roles
Everybody who reads the help (staff help; the portal help only where named) and visitors of the website. No permissions change.

## Gaps

### L67 – Organization settings link the dunning settings
- **Original plan:** chapter `organization-settings`: "organization data, bank accounts, accounting start, email sender, dunning settings (link to chapter `dunning`)" (requirement 034, line 14).
- **Today:** `frontend/public/help-content/{en,de}/organization-settings.md` has no word about dunning; the levels, fees and deadlines are described in `dunning.md#settings`, and they live on the page **Open items and dunning**, tab **Settings** (`dunning.tabs.settings`), not under **Settings**.
- **Change:** in `organization-settings.md#good-to-know`, next to the bullet on bank accounts, a bullet: "The **dunning levels**, fees and deadlines are set under **Accounting** › **Open items and dunning**, tab **Settings**, not here, because they belong to dunning; see [Dunning settings](dunning.md#settings)." The same in German with the German labels. `#related` gets "[Open items and dunning](dunning.md#settings)".

### L70 – Leases and meters link the unit page
- **Original plan:** "Links from the chapters `leases` and `meters`." to the unit page (requirement 058, line 113).
- **Today:** neither `leases.md` nor `meters.md` contains `units.md` (de/en).
- **Change:**
  - `leases.md#detail`: after the list of areas a sentence "The names of the units open their own page with all leases and vacancy periods of the unit, see [The unit page](units.md#unit-page)." `#related`: "[Units – Leases and vacancy](units.md#unit-leases)".
  - `meters.md#list`: "The meters of one unit and of its building are also on the [unit page](units.md#unit-page), tab **Meters and components**." `#related`: "[The unit page](units.md#unit-page)".

### L72 – Picture groups, dropped invoices, inspection plan on the property
- **Original plan:**
  - "'Properties' and 'Units' help, section 'Pictures': groups `{#picture-groups}`, comparison; screenshots. 'Tickets' and 'Bills': linked groups." (requirement 095, lines 88-89);
  - "'Bills' (from a dropped invoice)" (requirement 157, line 33);
  - "'Properties' (components, inspections)" (requirement 175, line 72).
- **Today:**
  - `properties.md#picture-groups` exists (with screenshot); `units.md`, `tickets.md`, `bills.md` do not mention groups, although the ticket page (`ticket-detail-page.html:303`) and the bill dialog (`bill-dialog.html:443`) show the linked groups (`ot-linked-picture-groups`, heading `pictureGroups.linked` "Picture groups").
  - Dropping an invoice is described in `documents.md#drop` only; `bills.md` does not say it.
  - `properties.md#detail` lists the area **Operation** as "Meters and components, Tickets and tasks, Processes"; the page has six tabs there (`property-detail-page.ts:183-194`: Meters, Tickets, Contracts, Inspection plan, Keys, Processes), and the chapter has no link to `inspection-plan.md`.
- **Change:**
  - `units.md#unit-page`, bullet **Pictures**: "… Pictures of the unit can be kept in groups with before and after; see [Picture groups](properties.md#picture-groups)."
  - `tickets.md#detail`: bullet "**Picture groups** of the property or unit linked to the ticket – for example the before and after pictures of the repair – are listed on the ticket page; see [Picture groups](properties.md#picture-groups)."
  - `bills.md`: new section "From a dropped invoice" `{#drop}` after `#from-document`: drag the PDF or e-invoice onto the application, choose **Record as bill** (one file and a property), the window for a new bill opens with the file as receipt; phones have no dragging; link [Dragging files in](documents.md#drop). And in `#good-to-know`: "A bill shows the **Picture groups** linked to it, for example the pictures of the work it pays for; see [Picture groups](properties.md#picture-groups)."
  - `properties.md#detail`: the line **Operation** names all six tabs; a bullet "**Inspection plan:** the inspections of the property with due dates and proofs, see [Inspection plan](inspection-plan.md#plan)"; `#related` gets "[Inspection plan](inspection-plan.md)". Also "Contracts" → [Service contracts](service-contracts.md) and "Keys" → [Keys](keys.md) in the same line, since the line is rewritten anyway.
  - No new screenshots: the picture group screenshot of `properties.md` shows the feature; the ticket and bill pages are unchanged.

### L73 – Income and expenses in the account and bill chapters; letters in the portal
- **Original plan:**
  - "'Payments', 'Lease account', 'Bills' – one short section 'Income and expenses' with a screenshot" (requirement 122, line 42);
  - "'Letters' (letters appear in the portal)" (requirement 136, line 35).
- **Today:**
  - `payments.md#direction` exists with the screenshot `payments-list.png`; the lease account (`charges.md`, "Account and charges") and `bills.md` have no such section.
  - `letters.md` does not say that letters appear in the portal; only `organization-settings.md#settings` names the switch **Show letters in the portal** (`organization.fields.showLettersInPortal`).
- **Change:**
  - `charges.md`: new section "Income and expenses" `{#direction}` after `#account`: in the account the charges are "−" with an arrow pointing out, the payments "+" with an arrow pointing in; the balance "− €5.00 outstanding" or "+ … credit"; the hand-checked example of requirement 122 (rent €800.00 "− 800.00", payment €800.00 "+ 800.00", dunning fee €5.00 "− 5.00", balance "− €5.00 outstanding"); link [Income and expenses](payments.md#direction). Screenshot `charges-account.png` exists and shows it; it is referenced here, no new one.
  - `leases.md#detail`, area **Finances**: "… **Account** (charges, payments, balance – not for drafts; see [Income and expenses](charges.md#direction))".
  - `bills.md`: new section "Income and expenses" `{#direction}` before `#good-to-know`: bills are expenses ("−", red, arrow pointing out), and so are the payments of a bill; link to `payments.md#direction`. Screenshot `bills-list.png` (already shows the amounts).
  - `letters.md#write`, after "For a lease all current tenants are recipients …": "Letters to tenants and contacts with a portal account appear in their portal under **Documents** › **Letters** as soon as they are written. Switch this off in the organization settings with **Show letters in the portal**; see [Organization settings](organization-settings.md#settings)."

### L74 – "Applies to properties in Germany" in every legal background on German law
- **Original plan:** "every chapter with a 'Legal background' section gets a sentence 'applies to properties in Germany'" (phase 11, line 29); "one sentence 'applies to properties in Germany; see Jurisdictions'" (requirement 064, line 67).
- **Today:** 10 staff chapters have it ("The following rules apply to properties in Germany; for other countries see [Jurisdiction](jurisdictions.md#framework)."). 31 legal backgrounds do not. Of these, 17 rest on German law and need it; the other 14 rest on the GDPR (EU law, independent of where the property is) or give no legal rule, and stay as they are.
- **Change:** the same sentence (de: "Die folgenden Regeln gelten für Liegenschaften in Deutschland; für andere Länder siehe [Rechtsordnung](jurisdictions.md#framework).") as first paragraph of `#legal` in:
  - the nine named in the audit: `cost-types`, `payments`, `processes`, `documents`, `confirmations`, `circulars`, `direct-debit`, `consumption-information`, `reletting`;
  - and the eight others that cite German law: `bills` (UStG), `inspection-plan` and `site-inspection` (§ 823 BGB), `keys` (lease law), `service-contracts` (BGB, BetrKV), `tax-overview` (EStG), `templates` (German courts).
  - The portal chapter `portal-utility-statement` already says "German Operating Costs Ordinance"; it may only link portal chapters (`help-content.spec.ts`, "links only to … the same area"), so it gets the sentence without link: "These rules apply to flats in Germany."
  - **Not changed (GDPR or no legal rule):** `calendar`, `communication`, `contacts`, `desktop-local`, `email`, `installation-and-operation`, `loans`, `notifications`, `paperless`, `phone-and-tablet`, `portal-phone-and-tablet`, `portal-search`, `search`, and `jurisdictions` itself.
- **Guard:** a new test in `frontend/src/app/help/help-content.spec.ts`: "names the jurisdiction in every legal background on German law" – a staff chapter whose `#legal` section cites a German statute (`§`, `BGB`, `BetrKV`, `HeizkostenV`, `UStG`, `EStG`, `GEG`, `WEG`, `BMG`, `WoFG`) links `jurisdictions.md`; for portal chapters the sentence must be there without link.

### L76 – Missing screenshots
- **Original plan:**
  - "phone screenshots (`mobile: true`) for the overview, a list, a ticket with a photo" (requirement 118, line 50);
  - "'Leases › New lease' (steps, screenshots per step)" (requirement 138, line 30);
  - "new chapter 'Setting up' (de/en) with screenshots of each step" (requirement 154, line 34);
  - "document inbox with preview and filing form (desktop and phone)" (requirement 164, line 58);
  - "screenshots of the plan page, the dialog and the PDF" (requirement 175, line 72).
- **Already done:** the overview and lists on the phone: `dashboard-page.mobile.png`, `bills-list.mobile.png`, `payments-list.mobile.png` (in `images/mobile.json`) and `phone-and-tablet-tasks.png` (the tasks as cards); the plan page and the dialog of the inspection plan (`inspection-plan-list.png`, `inspection-plan-dialog.png`).
- **Today, missing:**
  - a ticket with a photo on the phone: `tickets-detail.png` is taken on the desktop only (`help-screenshots/operations.spec.ts:40`), and the demo tickets have no photo;
  - one picture for "New lease" (`leases-form.png`, `help-screenshots/leases.spec.ts:18-19`, the first step only) instead of one per step;
  - one picture for the setup assistant (`setup-steps.png`, `help-screenshots/setup.spec.ts`, the first step only);
  - the Paperless inbox on the desktop only (`help-screenshots/paperless.spec.ts:38`);
  - no picture of the inspection plan PDF.
- **Change:**
  - **Ticket with photo:** `operations.spec.ts` uploads a photo of the kind `damage` (`e2e/support/photos.ts`, `demoPhoto`) to the ticket's documents before the shot and takes `tickets-detail` with `{ mobile: true }`; `tickets.md#detail` keeps the image (the phone variant is shown on phones).
  - **New lease per step:** `leases.spec.ts` walks the four steps with the demo data (Wohnanlage Lindenhof, a vacant unit, a demo tenant) and shoots `leases-form-units`, `leases-form-terms`, `leases-form-tenants`, `leases-form-check` (area: the dialog); `leases.md#create` shows each picture under its step; `leases-form.png` is removed (de/en).
  - **Setup per step:** `setup.spec.ts` opens each step by its title (`setup-next-<STEP>` and the step headers) and shoots `setup-management`, `setup-users`, `setup-templates`, `setup-email`, `setup-done`; `setup.md#steps` shows each under its step; `setup-steps.png` is removed. The shots change nothing (no **Save**, no **Next**, which would mark steps done).
  - **Paperless inbox on the phone:** `paperless.spec.ts` takes `paperless-inbox` with `{ mobile: true }`; the tool adds it to `images/mobile.json`.
  - **Inspection plan PDF:** a helper `shootPdf(page, language, chapter, name, pdf: Buffer)` in `help-screenshots/support/shoot.ts` renders the first page of a PDF with `pdfjs-dist` (new devDependency, Apache-2.0, allowed by `licenses:check`) into a canvas on an empty page and takes it like any screenshot. `inspection-plan.spec.ts` downloads `GET /api/v1/properties/{id}/inspection-plan.pdf` of Wohnanlage Lindenhof with the session of the page and shoots `inspection-plan-pdf`; `inspection-plan.md#plan` shows it after "**Print inspection plan** …". The frontend license notices are regenerated (`npm run licenses:notices`).

### L77 – Website: login screenshot and contribution section
- **Original plan:** "**Website:** login screenshot." (requirement 149, line 36); "`CONTRIBUTING.md`, `NOTICE` and the website say CLA instead of DCO" and "website: contribution section (CLA)" (requirement 106, lines 28, 65, 80).
- **Today:** `website/src/assets/screenshots/{de,en}` has no login picture; `frontend/website-screenshots/website.spec.ts` takes none. `CONTRIBUTING.md` and `CLA.md` describe the CLA; the website has no contribution section at all (`website/src/i18n.ts` only says "to review, adapt and contribute" under downloads).
- **Change:**
  - **Login:** `website.spec.ts` opens the staff login of the demo stack with the clock fixed at noon (as `e2e/shell.spec.ts` does) and saves `login-light.png` (de/en); `website/src/features.ts`, feature `operation` (today `screenshots: []`), gets `screenshots: ["login"]`.
  - In the same feature list, the point "Login page, portal and desktop app in the same mode" of the feature `appearance` is wrong since decision 394 (the login page follows the time of day); it becomes "Portal and desktop app in the same mode; the login page light by day and dark at night" (de/en).
  - **Contribution:** a fourth card in `support.cards` of `website/src/i18n.ts` (de/en), title "Contribute" / "Mitwirken": "Bugs, translations and improvements are welcome as issues and pull requests on GitHub. Before your first pull request is merged, you sign the Contributor License Agreement once; a bot asks for it in the pull request. It lets the project be licensed under other terms too, for example commercially, while your contribution stays under the AGPL-3.0 in OpenTenancy." With links "How to contribute" (`CONTRIBUTING.md`) and "Contributor License Agreement" (`CLA.md`) on `SOURCE_URL` (`website/src/lib/downloads.mjs`). `views/Support.astro` renders the links of a card generically (today only the donation link).
  - The website tests (`cd website && npm test`) get a check that the support page names the CLA and links both files.

## Implementation plan
One branch `feature/help-gaps`, one pull request:
1. **Text changes (de/en together):** `organization-settings.md`, `leases.md`, `meters.md`, `units.md`, `tickets.md`, `bills.md` (two new sections, Good to know), `charges.md` (new section), `letters.md`, `properties.md`.
2. **L74:** the sentence in the 17 staff chapters and `portal-utility-statement.md`; the new test in `help-content.spec.ts`.
3. **Screenshots:** `help-screenshots/operations.spec.ts`, `leases.spec.ts`, `setup.spec.ts`, `paperless.spec.ts`, `inspection-plan.spec.ts`, `support/shoot.ts` (`shootPdf`), `package.json` (`pdfjs-dist`); run `npm run help:screenshots -- --grep "operations|leases|setup|paperless|inspection-plan"` on a fresh database; remove `leases-form.png`, `setup-steps.png` (de/en); `images/mobile.json` from the tool; license notices.
4. **Website:** `website.spec.ts` (login), `npm run website:screenshots`, `features.ts`, `i18n.ts`, `Support.astro`, website test; `npm run build` (link check).
5. `npm run test:ci` (help-content spec: anchors, links, images, mobile.json) – after help edits, as the memory note says.

## Tests
- `help-content.spec.ts` (existing checks: same anchors in both languages, links and images exist, every image used, `mobile.json` matches) and the new legal-background test.
- The screenshot specs themselves (they fail if a step cannot be reached).
- Website: `npm test` with the new support-page check, `npm run build` with its link check.

## Acceptance criteria
- [ ] `organization-settings` links `dunning.md#settings`; `leases` and `meters` link the unit page (de/en).
- [ ] `units`, `tickets` and `bills` mention picture groups; `bills` has "From a dropped invoice"; `properties` lists all tabs of **Operation** and links the inspection plan.
- [ ] `charges` and `bills` have "Income and expenses" with the hand-checked example in `charges`; `letters` says letters appear in the portal and names the switch.
- [ ] Every staff legal background on German law links `jurisdictions.md#framework`; a test fails if one is added without it.
- [ ] Phone shot of a ticket with a photo; one picture per step for "New lease" and the setup assistant; Paperless inbox on the phone; the inspection plan PDF – in both languages.
- [ ] The website shows the login page under "Own server, security and privacy" and a "Contribute" card that names the CLA and links `CONTRIBUTING.md` and `CLA.md`.

## User documentation
This package is documentation. No "What's new" entry: nothing in the application changes (decision 579). The pull request has help changes, so no `no-docs`; it changes `website/` without a "What's new" entry, so the website check does not ask for a label.

## Not included
- New screenshots of pages that did not change (picture groups on tickets and bills, the account).
- A PDF picture for other chapters (the house rules picture stays as it is).
- Publishing the repository; the contribution card links GitHub as the download section already does.

## Open questions
- **Q224.1 – Legal background on GDPR only (L74):** the rule says "every chapter with a legal background". The 14 chapters whose legal background is GDPR or no law at all would get a sentence that is misleading there (the GDPR applies to the management, wherever the property is). **Recommendation:** add the sentence only where German law is cited (17 chapters plus the portal statement), and record the narrower rule with the test.
- **Q224.2 – Contribution card on the website before the repository is public (L77):** the card links `CONTRIBUTING.md` and `CLA.md` on GitHub. If the repository is still private when the website goes online, the links fail for visitors. **Recommendation:** add the card now with the links (the download section links the same repository), and hide it with the same switch as the source code link if there is one at publication time; no separate switch.

## Decisions (2026-12-15)
All open questions answered as recommended: Q224.1 → decision 647, Q224.2 → decision 648.

## Implementation notes
- **Branch:** `feature/phase42-help` (the plan said `feature/help-gaps`).
- **L67:** the menu path is **Accounting** › **Income** › **Open items and dunning** (the plan left out **Income**); the help quotes the real path.
- **L73, lease account:** the account shows the balance as **Open** "− €5.00" (or **Credit** "+ …"), not as "− €5.00 outstanding"; the new section describes what the page shows and does the hand-checked example with it. The picture `charges-account.png` sits directly above the new section (in `#account`), so it is referred to as "picture above" instead of being shown twice. `bills.md#direction` shows `bills-list.png` again, as planned, because the list picture is far up in the chapter.
- **L74:** the plan says "17" chapters but names 16 (nine plus seven); all 16 got the sentence, and a scan of all legal backgrounds found no other staff chapter citing German law. `keys` and `templates` got it as planned although they name no statute (the test does not require it there). The test also skips `jurisdictions` itself.
- **L76, setup:** the templates step keeps its existing picture `setup-templates.png` (the standard templates with their switches, requirement 222) as its step picture, shown under step 3, instead of a second picture of the same step under the same name. The other steps got `setup-management`, `setup-users`, `setup-email`, `setup-done`.
- **L76, new lease:** the walk uses a stepped rent (as the existing `leases-form-steps.png` does), the demo contact "Kim Beispiel" as tenant and a cash deposit; nothing is saved.
- **L76, ticket photo:** the photo `wasserschaden.jpg` is uploaded once into the documents of the first ticket of the list (the run of the second language finds it). The ticket page lists it among its documents at the end of the page (no preview), out of view in `tickets-detail`; so a second picture `tickets-photo` (the documents section, also on the phone) shows it, with a bullet **Documents** in `tickets.md#detail`. The help-screenshot spec waits up to five seconds for the photo of the other language's run, because the list shows its empty row while it loads.
- **L76, PDF:** `shootPdf` serves pdfjs-dist from `node_modules` to its own page under a made-up origin answered by the test (nothing is fetched from outside) and renders page 1 at scale 1.4 on a grey background. The PDF is fetched in the page with its access token, as `e2e/support/api.ts` does.
- **L76, pdfjs-dist not in the frontend's devDependencies:** pdfjs-dist has the optional dependency `@napi-rs/canvas`, and jsdom 31 uses that package when it is installed: the unit tests then really draw the charts and fail with 30 unhandled errors (`ResizeObserver is not defined`, "Canvas is already in use"). pdfjs-dist (Apache-2.0) is therefore a package of its own, `frontend/help-screenshots/pdf` (with its lock file), installed with `npm ci --omit=optional --prefix help-screenshots/pdf`; `npm run help:screenshots` does that first, and `shootPdf` names the command if the files are missing. The frontend's dependencies, its license check and the third-party notices (production dependencies only) do not change.
- **L77:** the card names the "Contributor License Agreement (CLA)" in its text; the link rule lives in `website/src/lib/support.mjs` (`cardLinks`), used by `Support.astro` for the donation link and the repository files alike, and tested by `website/scripts/support.test.mjs`. The login picture was taken with a Keycloak that imported the realm of this branch (theme `opentenancy` with `daytime.js`); a Keycloak whose realm was imported before the login theme existed keeps `keycloak.v2`, and the spec then fails on `data-daytime`, which is intended. With the login picture the feature "Own server, security and privacy" no longer shows the three icon cards it showed without screenshots.

