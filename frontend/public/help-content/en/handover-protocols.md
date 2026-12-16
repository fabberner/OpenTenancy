# Handover protocols

At move-in and move-out the protocol records the condition of the rooms with photos, the meter readings, the keys and the signatures – on a tablet on site, with a PDF for both sides.

## Who may do it {#permissions}

**Administrators**, **property managers** and **clerks** create, fill in and complete protocols; **accountants** and **read-only** users read them.

<!-- decision 52, requirement 022 -->

## Starting a protocol {#start}

On the lease page, section **Handover protocols**, start a **Move-in protocol** or – once the lease has an end date – a **Move-out protocol**. The date is preset to the start or end of the lease.

![Handover protocol](handover-protocols-page.png)

The protocol is saved as a draft while you work; you can interrupt and continue later. A draft can be deleted.

## Filling in the protocol {#fill-in}

1. **Participants:** the tenants of the lease and you as landlord are preset; add witnesses if needed.
2. **Rooms:** a list of rooms is proposed by the type of unit; add, rename or remove rooms. For each room mark walls, floor, ceiling, windows, doors and fixtures as **OK**, **Defect** or **Not checked**, add a note and take photos with **Add photo**.
3. **Meter readings:** all meters of the leased units are listed with their last reading. Enter the current reading, or why it could not be read.
4. **Keys:** the keys handed over or returned, with number. When the property keeps a [key register](keys.md#handover), tick the keys of the register: at move-in keys in stock, at move-out the keys of the lease. Completing the protocol issues them or takes them back.
5. At move-out: the **New address of the tenants**.
6. **Remarks** for everything else.

To agree on the date of the handover, use **More actions** › **Plan appointment** (the current tenants are invited, see [Creating an appointment](calendar.md#create)) or **Offer appointments** (the tenants choose a slot in the portal, see [Offering appointments](calendar.md#offer)) while the protocol is a draft.

## Completing and signing {#complete}

- **Complete with signatures:** every participant signs on the screen; the PDF contains the signatures.
- **Complete and sign on paper:** the PDF is created for signing on paper; upload the signed copy to the documents of the lease afterwards.

Before completing, the application lists what is missing, for example a meter without reading or a participant who has not signed.

Completing:

- stores the PDF in the documents of the lease,
- records the meter readings as move-in or move-out readings,
- fills in key handover and move-in (or move-out and key return) of the lease if they are empty,
- adds the new address as forwarding address of the tenants.

Afterwards the protocol cannot be changed.

The protocol is a document template; see [Document templates](templates.md#documents).

<!-- decisions 65, 66, 67 -->

## After completing {#after}

- **PDF** opens the protocol; **Send by email** sends it to the tenants as attachment.
- **Create tickets for … defects** turns the defects of a move-out protocol into tickets.
- **Send for confirmation by link** (the icon in the list of protocols) lets the tenants confirm the protocol online instead of on paper – see [Confirmation by link](confirmations.md#send).

## Good to know {#good-to-know}

- A lease has at most one completed move-in and one completed move-out protocol.
- Meter readings must fit the other readings of the meter (no lower value than before, one reading per day); conflicts are shown before completing.
- Signatures are kept only until the PDF is created.
- Photos are stored as documents of the lease.

<!-- requirement 020 -->

## Related chapters {#related}

- [Confirmation by link](confirmations.md)
- [Leases](leases.md#end)
- [Documents](documents.md)
