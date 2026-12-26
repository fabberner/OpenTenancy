# Users and roles

Administrators invite colleagues into the organization and give them roles. The roles decide what each colleague may do; reading is open to everybody, except sensitive personal data.

## Who may do it {#permissions}

Only **administrators** invite colleagues, change roles and deactivate users.

<!-- decision 70, requirement 022 -->

## The user list {#list}

**Settings** › **Users & access** lists the users of the organization with name, email, roles, status, language and last login, and the **Open invitations**. The **Language** is the one the user chose for the application, or "as organization"; each user chooses it in the language button. Search by name or email, filter by role and status, sort by name, email, status or last login.

![Users and roles](users-and-roles-list.png)

## Inviting a colleague {#invite}

1. Click **Invite colleague**, enter the email address and choose the roles.
2. **Send invitation**: the colleague receives an email with a link that is valid for 7 days.
3. The colleague opens the link, registers (with email verification) or logs in, and clicks **Join**. The login must have the invited email address.

- An expired invitation is marked "Expired – send again"; **Send again** creates a new link, **Withdraw** makes the link invalid. "Invitation not delivered" means that the email did not arrive: check the address, withdraw the invitation and invite again.
- A login belongs to exactly one organization. An email address that already belongs to a user of another organization cannot be invited; the message does not say which organization.

<!-- decision 72 -->

## Roles {#roles}

| Role                 | Typical use                | May do                                          |
| -------------------- | -------------------------- | ----------------------------------------------- |
| **Administrator**    | owner of the account, IT   | everything, plus settings and users             |
| **Property manager** | responsible manager        | all business functions including approvals      |
| **Clerk**            | assistant, trainee         | prepares everything, approves nothing           |
| **Accountant**       | bookkeeping                | payments, bills, dunning, statements, DATEV     |
| **Read only**        | auditors, owners' advisors | reads everything except sensitive personal data |

A colleague can have several roles; their permissions add up. **Change roles** in the row of a user changes them.

**All roles:** in a small management company one person is often administrator, property manager and accountant at once. The checkbox **All roles** above the roles – when inviting and under **Change roles** – sets administrator, property manager, clerk and accountant at once. **Read only** is not part of it, because it adds nothing to the other roles. If you untick one of the roles, **All roles** is cleared. The list shows such users with the chip **All roles**.

![Roles when inviting](users-and-roles-dialog.png)

<!-- decisions 70, 246; requirement 077 -->

## Permissions in detail {#matrix}

The application checks permissions, not roles. Buttons a colleague may not use are not shown.

<!-- permission-matrix: generated from RolePermissions, checked by HelpPermissionMatrixTest -->

| Permission                                                                                     | Administrator | Property manager | Clerk | Accountant | Read only |
| ---------------------------------------------------------------------------------------------- | :-----------: | :--------------: | :---: | :--------: | :-------: |
| Properties, units, owners, contacts, meters, components, leases, tickets, protocols, documents |       ✓       |        ✓         |   ✓   |     –      |     –     |
| Declare rent increases, record consent or refusal                                              |       ✓       |        ✓         |   –   |     –      |     –     |
| Charges, payments, bank statement import, bills, dunning proposals                             |       ✓       |        ✓         |   –   |     ✓      |     –     |
| Approve dunning, finalize, send and correct statements, accept prepayments                     |       ✓       |        ✓         |   –   |     ✓      |     –     |
| Create and calculate statement runs, heating setup, statement letters                          |       ✓       |        ✓         |   ✓   |     ✓      |     –     |
| Meter readings                                                                                 |       ✓       |        ✓         |   ✓   |     ✓      |     –     |
| Tasks                                                                                          |       ✓       |        ✓         |   ✓   |     ✓      |     –     |
| Write and send letters and emails                                                              |       ✓       |        ✓         |   ✓   |     ✓      |     –     |
| Letter templates                                                                               |       ✓       |        ✓         |   –   |     –      |     –     |
| Letter layout, image library and document templates                                            |       ✓       |        –         |   –   |     –      |     –     |
| Own bank accounts and dunning settings                                                         |       ✓       |        –         |   –   |     ✓      |     –     |
| Sensitive personal data and contact documents                                                  |       ✓       |        ✓         |   ✓   |     –      |     –     |
| DATEV clients, accounts and export                                                             |       ✓       |        –         |   –   |     ✓      |     –     |
| Audit log and history of records                                                               |       ✓       |        ✓         |   –   |     –      |     –     |
| Undo a change of master data from the history                                                  |       ✓       |        –         |   –   |     –      |     –     |
| Start, stop and retry bulk runs                                                                |       ✓       |        ✓         |   –   |     ✓      |     –     |
| Invite to the portal, access codes, share documents                                            |       ✓       |        ✓         |   ✓   |     –      |     –     |
| Deactivate portal accounts                                                                     |       ✓       |        ✓         |   –   |     –      |     –     |
| WEG community, shares, budgets, meetings, resolutions                                          |       ✓       |        ✓         |   ✓   |     –      |     –     |
| Organization settings                                                                          |       ✓       |        –         |   –   |     –      |     –     |
| Users, roles and invitations                                                                   |       ✓       |        –         |   –   |     –      |     –     |
| Backup status of a self-hosted installation                                                    |       ✓       |        –         |   –   |     –      |     –     |
| Selection lists for contacts (salutations, titles, frequent countries)                         |       ✓       |        ✓         |   –   |     –      |     –     |
| Import contacts from CSV or Excel                                                              |       ✓       |        ✓         |   ✓   |     –      |     –     |
| Export the contact list (sensitive data only with access to personal data)                     |       ✓       |        ✓         |   –   |     –      |     –     |
| Confirm the end of a subsidy binding                                                           |       ✓       |        ✓         |   –   |     –      |     –     |
| Decide requests from the portal, approve meter readings of tenants                             |       ✓       |        ✓         |   ✓   |     –      |     –     |
| Decide requests with legal declarations (e.g. sublease)                                        |       ✓       |        ✓         |   –   |     –      |     –     |
| Start, complete and cancel processes                                                           |       ✓       |        ✓         |   ✓   |     ✓      |     –     |
| Process templates and schedules                                                                |       ✓       |        ✓         |   –   |     –      |     –     |
| Record and undo sales (change of owner)                                                        |       ✓       |        ✓         |   –   |     –      |     –     |
| Financing data: loans, tax overview, finance report                                            |       ✓       |        ✓         |   –   |     ✓      |     ✓     |
| Export reports and lists (Excel, CSV)                                                          |       ✓       |        ✓         |   –   |     ✓      |     –     |
| See the document inbox from Paperless-ngx and ignore documents                                 |       ✓       |        ✓         |   ✓   |     ✓      |     –     |
| See the request for a donation to the project (if it is switched on)                           |       ✓       |        ✓         |   –   |     –      |     –     |

<!-- /permission-matrix -->

Reading – lists, pages, documents of properties and leases, statements – is allowed to every role.

<!-- decision 71 -->

## Deactivating users {#deactivate}

Colleagues who leave are **deactivated**, never deleted: their name stays in histories and the audit log. A deactivated user cannot use the application any more within one minute. **Reactivate** brings them back.

- You cannot deactivate yourself.
- The last active administrator can neither be deactivated nor lose the administrator role.
- Deactivating deletes the user's profile picture. An administrator removes an unsuitable picture with **Remove picture** in the user's row, without deactivating (see [Profile picture](getting-started.md#profile-picture)).

<!-- decision 73 -->

## Responsible user of a property {#responsible}

On each property you can name a responsible colleague. It does not restrict access; it is used for the filter **My properties** and for the tasks the application creates (see [Properties and buildings](properties.md#responsible)).

<!-- decision 74 -->

## Related chapters {#related}

- [Getting started](getting-started.md#roles)
- [Audit log](audit-log.md)
