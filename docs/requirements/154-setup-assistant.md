# Feature: Setup assistant

- **Phase:** 26 – Setup assistant, export and import, item 1
- **Status:** Done (2026-12-03, phase 26)

## Goal
A new management is ready to work after one guided pass: organization, users, templates and email are set, and the way to the first property or an import is clear.

## Users and roles
Administrators (`ORGANIZATION_WRITE`).

## Flow (main scenario)
1. **When (decision 406):** at the first login of an administrator of an organization whose setup is not finished, the app opens `/setup`; "Later" closes it; settings › organization has "Open setup assistant"; the dashboard shows a card "Setup: 2 of 4 steps done" until it is finished or dismissed.
2. **Steps (decision 407):**
   1. *Organization:* name, address, logo, bank details, colour scheme.
   2. *Users:* invite users with role (one row per person), list of invitations.
   3. *Templates:* letterhead (logo, sender line, footer), preview of a letter; the standard templates are on, each can be switched off.
   4. *Email:* sender address, provider hint (requirement 146) and test email; from phase 27 also connecting a mailbox.
   5. *Done:* buttons "Create the first property", "Import a property" (requirement 156), "Import an export" (requirement 155).
3. Each step saves on "Next"; finished steps show a tick; the assistant can be left and continued.

## Edge cases and error cases
- **Existing organizations:** marked as set up by the migration (the assistant does not pop up).
- **Non-administrators:** never see it.

## Data
`organization.setup_completed_at`, `organization.setup_steps` (done steps).

## Acceptance criteria
- [ ] A new organization's admin lands on `/setup`; after the steps the dashboard opens (E2E with a fresh organization).
- [ ] Existing organizations unaffected (migration test).

## User documentation
- **Help:** new chapter "Setting up" (de/en) with screenshots of each step; "Getting started" links it.
- **What's new:** "Setup assistant".
- **Website:** feature list.

## Not included
- Importing data of other programs (only our formats).

## Implementation plan
1. Changeset, organization API for the setup state.
2. Frontend `/setup` as a stepper reusing the existing settings forms.
3. Guard after login, dashboard card.

## Implementation notes
- **Data:** `organization_setup` (changeset 0123) instead of columns on `organization`, so marking a step does not change the version that an open settings form holds. Existing organizations get a finished row; a new one (installation, desktop, tests) has none until its administrator does a step.
- **API:** `GET /organization/setup`, `PUT /organization/setup/steps/{step}`, `POST /organization/setup/completion` (`ORGANIZATION_ADMIN`); `/me` carries `setupPending`.
- **Frontend:** `/setup` as a vertical stepper embedding the existing settings (organization without its email part, users, letter layout, the email section extracted to `EmailSettingsSection`). After login an administrator with a pending setup is led there from the overview once per tab, and the tour waits. The overview shows a card until finished; settings › organization links the assistant.
- **Deviations:** the organization step uses the existing organization form (name, sender, language, colours); address, logo and bank details live in the letter layout and the accounts as before. "Import an export" is added with requirement 155.
