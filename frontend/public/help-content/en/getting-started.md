# Getting started

This help describes all functions of OpenTenancy – for private landlords as well as for property management companies. Each chapter explains what a function is for, who may use it, how it works step by step and which special cases and rules apply.

> **Tip:** Many pages have a **?** button next to their title. It opens the matching section of this help.

The application runs in two ways: on a **server or NAS** that everybody of your organization reaches with the browser or the desktop app, with the portal for tenants and owners (see [Installation and operation](installation-and-operation.md)); or as **desktop app on one computer**, without server and without portal (see [Desktop app on this computer](desktop-local.md)). The functions of the staff area are the same.

The administrator of a new management sets it up with the [setup assistant](setup.md). <!-- requirement 154 -->

## Logging in and out {#login}

You log in with your user name or email address and your password. The login page belongs to the central login service of your installation; after logging in you return to the application automatically. Behind the login there is a drawn street in the colours of the application: light with sun and clouds by day, dark with moon, stars and lit windows after sunset. <!-- requirements 139, 149 -->

![Login page](getting-started-login.png)

- **Log out** with the button at the top right of the toolbar.
- If you stay logged in, the session is renewed in the background; you do not have to log in again while you work.
- **Automatic logout:** after 30 minutes without activity (typing, clicking, touching or scrolling) you are logged out; your administrator can change the time. A minute before, a window warns you with a countdown: **Stay logged in** keeps your login, **Log out now** ends it. Unsaved changes are lost at the logout. Working in another tab of the application counts too.
- After logging out you see the login page again at once. After an automatic logout, the next login takes you back to the page you were on, and a message says why. <!-- requirement 149 -->
- Colleagues join your organization by invitation from an administrator (see [Roles](getting-started.md#roles)). Tenants and owners have their own portal and never see the staff area.

<!-- requirement 022, decision 72; ADR-003; requirement 113, decisions 309, 336, 337 -->

## The screen at a glance {#layout}

![Dashboard with menu](getting-started-dashboard.png)

- **Toolbar** (top): the menu button shows or hides the menu; the name of the application leads to the **Overview**; the language button with the flag of the current language switches between English and German; your picture and name open your menu (**Profile picture**, **Appearance**, **About**); logout.
- **Menu** (left): the areas of your daily work. Below the line you find **Settings** and – as the last entry – **Help**. On phones the menu lies over the page: the menu button opens it, and it closes when you choose an entry.
- **Overview** (start page): the most important figures – vacancy, open items, payments to check, tickets, tasks and the deadlines of the next 60 days. Each tile leads to the list behind it.

### The menu {#menu}

The menu groups the areas of your daily work under four headings. Entries that combine several pages show them as tabs at the top of the page, e.g. **Communication** with **Inbox**, **Correspondence** and **Dispatches**; the addresses of the pages stay the same.

| Group                           | Entry             | What you find there                                                                                                                 |
| ------------------------------- | ----------------- | ----------------------------------------------------------------------------------------------------------------------------------- |
| **Portfolio**                   | **Properties**    | Properties with buildings, units, owners, meters, components and – for condominiums – the WEG administration                        |
|                                 | **Contacts**      | Persons and companies: tenants, owners, contractors and other contacts                                                              |
|                                 | **Leases**        | Tabs **Leases** (rent, deposit, charges, rent adjustments, handover protocols) and **Re-letting** (listings, applications)          |
| **Operations**                  | **Issues**        | Tabs **Tickets** (damage reports and repairs with contractor orders) and **Requests** (requests from the portal)                    |
|                                 | **Tasks**         | Tabs **Tasks** (your tasks and those created for deadlines) and **Processes** (running processes with their steps)                  |
|                                 | **Calendar**      | Appointments of the organization                                                                                                    |
|                                 | **Maintenance**   | Tabs **Inspection plan** (inspections required by law) and **Service contracts** (contracts with service providers)                 |
| **Communication and documents** | **Communication** | Tabs **Inbox** (emails of the connected mailboxes), **Correspondence** (letters and emails sent) and **Dispatches** (to the portal) |
|                                 | **Documents**     | All documents of your organization with search and filters, and the Paperless-ngx inbox                                             |
| **Finance**                     | **Accounting**    | Payments, bank accounts and bank statement import, dunning, direct debits, bills, utility statements                                |
|                                 | **Reports**       | Key figures and lists of letting, vacancy and finance                                                                               |
| _Below the line_                | **Settings**      | Organization, users and access, templates, lists (cost types), operation (backup, audit log) – as tabs                              |
|                                 | **Help**          | This documentation                                                                                                                  |

<!-- decision 541 -->

### Language {#language}

The application and this help are available in English and German. Switch the language with the language button in the toolbar. The choice is stored with your user and applies on every device and in every browser, also to the login page. As long as you have not chosen a language, the application shows the one last chosen in this browser, otherwise the language of your organization. Letters and emails do not follow your language but the correspondence language of the recipient; see [Languages](templates.md#languages).

<!-- decision 261, requirement 087 -->

### Appearance (light and dark mode) {#appearance}

Your menu at the top right (your name) offers under **Appearance** three choices; the current one has a check mark:

- **System setting** (default): the application is light or dark like your computer, tablet or phone.
- **Light** or **Dark**: always this appearance, whatever the device is set to.

The choice is remembered in your browser – so a phone can be dark and your office computer light. Signatures are always drawn on white, and PDFs and printouts stay light.

![The overview in dark mode](getting-started-appearance-dark.png)

<!-- decision 151 -->

## How pages are built {#pages}

Every page – a list such as **Leases** as well as a record, for example a property, unit, lease, contact, ticket, request or statement – is built the same way:

- **At the top, the way back:** "← Properties" leads to the list. Where records lie inside each other, a path such as **Properties › Wohnanlage Lindenhof › WE 01** is shown; every part is a link.
- **Below, the title** with picture, status (for example "Active" or "Archived") and **?** for the help.
- **On the right, the actions** of the page, for example **Edit** or **Write letter**; the most important action is highlighted in colour. At most three actions are shown there; more – and always **Archive** and **Delete** – are behind the three dots (**More actions**). On phones the actions are in one row below the title; except for the most important one they show their symbol only.
- **Views** such as table or tiles, list or board, month or week are chosen on the right of the row with search and filters.
- **Below**, who created the record and changed it last, and – for administrators and property managers – **History**.
- **On the overview** the cards stand side by side, as many as the width of the screen allows; the labels have the same width in all cards. Tables use the full width.
- **Empty sections** say that there is nothing yet and – if you may – offer the matching button right away.

Links to other records (a property, a tenant, a lease) are coloured; a click opens the record.

### Status and notices {#status}

A **status** is shown in a small coloured box everywhere, and the colour means the same on every page:

| Colour | Meaning                                | Examples                             |
| ------ | -------------------------------------- | ------------------------------------ |
| Green  | done, in force, received               | Active, Done, Paid, Let              |
| Blue   | under way, planned, waiting for others | New, In progress, Planned, Submitted |
| Yellow | needs attention                        | Waiting, Ending, Due soon            |
| Red    | failed or missing                      | Failed, Overdue, Rejected            |
| Grey   | over or of no concern today            | Draft, Ended, Cancelled              |

The text is always there – the colour only helps. Point at a status – or tap it – to see what it means. <!-- requirement 221, decision 633 --> **Notices** on a page are in a box with a symbol: blue for information, yellow for a warning, red only when something failed or you have to do something first. Tables without entries say so in their first row.

<!-- requirement 133, requirement 191 (decisions 557–559) -->

## Profile picture {#profile-picture}

Your menu at the top right (your name) › **Profile picture** sets a picture of yourself. Your colleagues see it next to your name – in the toolbar, the user list, tasks and requests; without a picture they see your initials.

1. Click **Choose picture** and choose a JPEG, PNG, GIF or WebP file of up to 5 MB.
2. Move the picture with the mouse, a finger or the arrow keys and zoom with the slider (or + and -) until your face fills the circle.
3. Click **Save**. **Remove picture** removes it again.

- The picture is stored as a small square (256 × 256 pixels); location, camera and other data of the photo are removed.
- All staff of your organization see it, including accountants and read-only users. Tenants and owners in the portal do not see pictures of staff: answers of your management appear in its name.
- Administrators can remove a picture of another user (see [Users and roles](users-and-roles.md#deactivate)); a deactivated user's picture is deleted.

<!-- requirement 112, decisions 310, 332-335, 342 -->

## Two-factor sign-in {#two-factor}

With two-factor sign-in, OpenTenancy asks for a six-digit code from an authenticator app on your phone in addition to your password. Somebody who learns your password still cannot sign in. Recommended for everybody who sees bank details and personal data of tenants and owners.

![The user menu with Two-factor sign-in](getting-started-two-factor.png)

1. Install an authenticator app on your phone, for example FreeOTP, Google Authenticator or Microsoft Authenticator.
2. Open your menu at the top right (your name) › **Two-factor sign-in**. The page of your login opens in a new tab.
3. Under **Two-factor authentication** › **Authenticator application**, click **Set up Authenticator application**, scan the QR code with the app and enter the code it shows.
4. From the next sign-in on, OpenTenancy asks for the current code of the app after the password.

- Everybody decides for themselves; nobody is forced to use it. Tenants and owners can set it up in the portal the same way.
- On the same page you can remove the app again or set up a new phone. If you lose your phone, an administrator of the installation removes the second factor in the Keycloak console.
- The desktop app has no two-factor sign-in: it runs on one computer with its own logins.

<!-- requirement 188, decision 551 -->

## Tour {#tour}

After your first login the application offers a tour: **Start tour**, **Not now** (offered again at the next login) or **Don't show again**. The tour walks once through all main pages, in the order of the menu: dashboard, properties and a property, contacts, a lease, accounting, utility statements, tickets, letters, tasks, help – administrators also the settings. The tour opens the pages itself, for detail pages the first entry of the list.

![A step of the tour](getting-started-tour.png)

- **Next** and **Back** move between the steps; the display names the page and the step, for example "Accounting · 18 of 31". **Next page** skips the remaining steps of a page, × ends the tour.
- **Continue:** if you end the tour on the way, the help offers **Continue the tour at …** at the top; **Start tour** begins again.
- The tour shows only what you see: steps for buttons your role does not have, or for areas without data, are left out.
- Every start uses the layout of your current screen: on a computer beside the highlighted element, on a tablet below or above it and on a phone at the bottom of the screen, opening the menu for its steps. If you rotate the device or resize the window, the tour continues at the same step.
- Finished tours are stored for your user, so the tour is not offered again on another device either.

<!-- requirement 052, decision 149; requirement 140, decision 370 -->

### Tours of the pages {#page-tours}

If you want to get to know one page only, choose **Tours of the pages** at the top of the help: a property, a lease, **Accounting**, a utility statement run, **Tickets**, **Correspondence** or **Settings**. The tour opens the page first. The **?** beside a page title opens the matching chapter of the help directly.

![The tours of the pages in the help](getting-started-page-tour.png)

<!-- requirement 127, decision 359; requirement 140 -->

## Lists {#lists}

Most areas start with a list.

![List with search and filter](getting-started-list.png)

- **Search:** type into the search field above the list; the list updates after a short pause. The **×** in the field clears the search.
- **Filters:** the buttons next to the search field filter the list, for example **Status** or **Property**. Click one and choose a value; some filters allow several values at once (for example "Active" and "Future"). An active filter shows its value and has an **×** to remove it. Periods offer "This month", "Last month", "This year", "Last year" or a **Custom period…** with two dates.
- **Reset filters** removes the search and all filters at once (lists with a preset filter, such as bills with status "Recorded", return to it).
- **Sorting:** click a column title; click again to reverse the order. The arrow shows the current order.
- **Shortened texts and greyed-out buttons:** a text that ends in "…" shows in full when you point at it (or tap it on a phone). A greyed-out button says why it cannot be used yet when you point at it – unless the form shows it, for example a missing required field. <!-- requirement 221 -->
- **Pages:** when a list has more than one page, choose the page and the number of rows per page below it.
- **Actions of a row:** the most frequent action is a symbol at the end of the row; the others – and always **Delete** – are behind the three dots (**More actions**). <!-- decision 567 -->
- Click anywhere in a row to open the record; Ctrl or Cmd click (or the middle mouse button) opens it in a new tab. Buttons in a row keep their own action.
- **Links and "back":** search, filters, sorting and page are part of the address in the browser. Reloading the page keeps them, the browser's **back** button returns to the previous filter, and you can send the address to a colleague to show the same list.

<!-- decision 131 -->

## Forms and saving {#forms}

A short hint below a field says what it is for; the **i** button at the end of some fields shows the full explanation – on hover, with the keyboard (Tab) or by a tap on phones. Buttons that show only a symbol name their action when you point at them.

- Required fields are marked; the application explains invalid entries directly below the field.
- Dates are entered as day, month and year – 15/03/2030 – or chosen in the calendar behind the calendar symbol of the field. Month fields such as the accounting start choose a year and then a month.
- **Save** stores the changes; a short message at the bottom of the screen confirms it. Confirmations disappear after 4 seconds, errors and notes after 8, messages with a button such as **Reload** after 10 seconds. <!-- decision 555 -->
- **Nothing gets lost:** if you close a dialog with changed entries (**Cancel**, Esc or a click beside it) or leave a settings page with unsaved changes, the application asks **Discard changes?** – **Keep editing** returns to the form. The browser also warns before the tab is closed. <!-- requirement 138 -->
- If someone else changed the same record in the meantime, the application does not overwrite their changes. You see the message "Someone else changed this record in the meantime" – choose **Reload** and apply your changes again.
- Some changes are not possible in a certain state, for example changing an archived property. The message tells you what to do first.

![A date field with its calendar](getting-started-date-picker.png)

<!-- ADR-013 -->

## Roles: who may do what {#roles}

Every colleague has one or more roles; several roles add up. The buttons you are not allowed to use are not shown.

| Role                 | May do                                          |
| -------------------- | ----------------------------------------------- |
| **Administrator**    | everything, plus settings and users             |
| **Property manager** | all business functions including approvals      |
| **Clerk**            | prepares everything, approves nothing           |
| **Accountant**       | payments, bills, dunning, statements            |
| **Read only**        | reads everything except sensitive personal data |

"Approvals" are the steps with legal effect, for example sending a rent increase, approving dunning letters or finalizing a utility statement. A clerk prepares them, a property manager or administrator approves them.

<!-- decisions 70, 71 -->

## First steps of a new organization {#first-steps}

1. **Settings:** check the name of your organization, the sender name for letters and emails and – if you take over existing leases – the accounting start. Record your bank accounts under **Accounting** › **Income** › **Payments** › **Bank accounts**.
2. **Property:** create the property; the first building is created with the same address. Add the units (apartments, commercial units, parking spaces …) with their areas. Many properties at once come quickest from a file: see [Importing properties](properties.md#import).
3. **Contacts:** record the owners and tenants.
4. **Owners:** assign the owners to the property or to single units.
5. **Lease:** create the lease with tenants, units, rent and deposit, then activate it. The application now creates the monthly charges.
6. **Payments:** import your bank statements; incoming rents are matched to the leases.

From there you continue with dunning, utility statements, tickets and letters – each described in its own chapter.

## Personal data {#privacy}

The application stores personal data of tenants, owners and contractors. Please note:

- Sensitive fields (date and place of birth, nationality, ID card number) are visible to administrators, property managers and clerks only.
- Notifications by email contain a short text and a link; the details are in the application. Letters and statements you send by email contain their text and PDF attachments, and so personal data; emails are usually not encrypted all the way.
- Contacts are not deleted or anonymized automatically: you delete contacts you no longer need, see [Contacts](contacts.md#good-to-know).

<!-- decisions 10, 11, 62, 85 -->

## About this help {#about}

This help is not legal advice. Where it names a law (for example § 556 BGB), it explains how the application applies the rule. The chapter [What's new](whats-new.md) lists the changes of the application; the [Glossary](glossary.md) translates the German terms.

## Licenses {#licenses}

The application is free software under the GNU Affero General Public License 3.0 (AGPL-3.0): Copyright © 2026 Fabian Berner. You may use, change and pass it on; whoever offers a changed version to others over the network must make its changed source available to them (see [Version, license and source](installation-and-operation.md#license)). It uses components of other authors – libraries, fonts and services – under their own licenses. **Licenses** at the end of the chapter list of the help shows them all with version and license; the search field finds a component or a license. Tenants and owners find the same page in the help of the portal.

<!-- requirement 050 -->
