# Audit log

The audit log records every change of your organization's data: who changed what and when, with the old and the new value. It answers questions such as "who changed the rent of this lease?".

## Who may do it {#permissions}

**Administrators** and **property managers** read the audit log and the history of records with old and new values. **Clerks**, **accountants** and **read-only** users see on the pages of properties, contacts, leases and tickets only who created and last changed the record, and when ([Created and last changed](audit-log.md#change-info)). Only **administrators** undo a change ([Undoing a change](audit-log.md#undo)). Tenants and owners never see change information in the portal.

<!-- decision 136 (replaces decision 84), decision 364 -->

## The audit log {#list}

**Settings** › **Operation** › **Audit log** lists the entries newest first: time, user, action (created, changed, deleted, event), object and changed fields. Filter by period, object, action and **User**; **Search object ID** finds the entries of one record by its number (for example the 42 of "Contact #42"). Each entry shows the profile picture or initials of who changed it; portal users show theirs, entries of the system none. Opening an entry shows each field with old and new value. <!-- requirement 221 -->

![Audit log](audit-log-page.png)

## History of a record {#history}

Administrators and property managers open the history of a property, unit, contact, lease or ticket with **History** at the end of the line "Created by … · last changed by …" below the title. It opens as a panel at the right edge with the entries of the record and of its parts, for example the rent changes of a lease; × closes it.

Each entry reads like a sentence: when, who, what ("changed", "created", "deleted", "undone") and which record. Below it the changed fields appear with the names of the forms ("Valid from", "Rent"), the old value crossed out and the new one; amounts, dates and yes/no look as in the forms, references show the name of the record ("Property Ahornweg 5"), contacts their number. Protected values such as the ID card number or the IBAN stay hidden.

## Undoing a change {#undo}

Administrators can take back a change of master data:

| Record                                                    | What can be set back                                                                      |
| --------------------------------------------------------- | ----------------------------------------------------------------------------------------- |
| Property, building, unit                                  | all fields of the form                                                                    |
| Contact, address of a contact                             | all fields except the protected personal details                                          |
| Bank account of a contact, bank account of the management | name, account holder, BIC – not the IBAN                                                  |
| Lease                                                     | the fields of the lease (rent changes have their own entries)                             |
| Meter                                                     | the fields of the meter – not the readings                                                |
| Ticket                                                    | title, description, priority, responsible, contractor, cost limit, place – not the status |
| Owners' association                                       | name, shares, voting principle, management period                                         |
| Cost type, allocation rule                                | the fields of the form                                                                    |

How to do it:

1. Open the history and find the entry "changed".
2. Click **Undo**. The confirmation lists the fields that get their old values back and those that cannot be set back.
3. Confirm with **Undo**. The record gets the old values; the history shows a new entry "undone".

Good to know:

- Only the fields of that one change are set back, through the normal form rules – a value that is no longer allowed is refused with the usual message.
- An entry that was undone shows "Undone by … on …" and no **Undo** button any more. The "undone" entry itself can be taken back – then the original change applies again.
- If a field was changed again since, undo is refused: the message names the field and the history highlights the later change. Undo that one first.
- Protected values (date of birth, nationality, ID card number, IBAN), deletions, creations and bookings cannot be undone – bookings are cancelled with their own functions. Rent changes have their own entries in the lease.

<!-- requirement 124, decisions 355, 364; requirement 132, decision 373 -->

## Created and last changed {#change-info}

Below the title of a property, contact, lease or ticket every colleague sees a line such as "Created by Mia Manager on 12/03/2027 · last changed by Alice Admin on 18/11/2027, 14:05" – without the changed values. Changes by automatic jobs appear as **System**, changes by tenants or owners in the portal as **Portal**. Records that existed before the audit log show no line.

## What is recorded {#recorded}

- Every creation, change and deletion of business data – also changes made by jobs ("System") and by portal users ("Portal").
- Events such as inviting users, changing roles, deactivating users, DATEV exports and finalized statements.
- Only changed fields; technical fields are left out.

<!-- decision 84, requirement 025 -->

## Privacy {#privacy}

- Sensitive personal data (date and place of birth, nationality, ID card number) appear only as "(changed, hidden)".
- IBANs show only their last four characters.
- Long texts such as letters show only their length.
- Entries are kept for 10 years and then deleted automatically; entries of an anonymized contact are anonymized with it.
- Nobody can change or delete entries.

<!-- decisions 85, 86 -->

## Related chapters {#related}

- [Users and roles](users-and-roles.md)
