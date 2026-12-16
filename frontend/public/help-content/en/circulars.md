# Circulars

"The water is shut off on 12 January from 8 to 12" has to reach every household of a building. A circular does this in one step: in the tenant portal, by email, as a letter to households reached by neither, and as a notice for the stairwell. The portal shows it during its display period, and you see who has read it there.

![Circulars](circulars-list.png)

## Who may do this? {#permissions}

Administrators, managers, clerks and accountants write and withdraw circulars – the roles that write letters. Read-only sees the sent circulars.

## Writing a circular {#create}

![New circular](circulars-dialog.png)

1. Start from **Correspondence › Circulars › New circular**, from **Circular to tenants** on a property page, or with **Inform tenants** on an appointment in the [calendar](calendar.md) or an inspection in the [inspection plan](inspection-plan.md). From an appointment or inspection, date, times and place are already filled in.
2. Choose the **Template**: water shut-off, heating, meter reading, construction work, chimney sweep, stairwell cleaning or general. Subject and text come from the template; change them as needed.
3. Fill in **Date**, **From**, **To** and **Place**; they replace the placeholders of the text.
4. Choose the **Channels** (see below).
5. Under **Recipients** limit the circular to some buildings or units if needed, change **Tenants on** (default today) or add **Also owners**. **In the portal from** and **until** set the display period.
6. **Preview** shows the text and every household with the channels it gets. **Send** sends the circular.

For a property outside Germany the dialog warns when the text refers to German law (§); sending stays possible. See [Jurisdiction](jurisdictions.md#framework).

<!-- decisions 488, 492, 493; decision 202, requirement 217 -->

## Channels {#channels}

- **Portal:** the circular appears on the start page of the tenant portal and under **Notices**; tenants with a portal account get a notification.
- **Email:** one email per household with an email address.
- **Letter:** one PDF with a letter for every household that neither email nor the portal reaches, with the address in the window – ready to print.
- **Stairwell notice:** one A4 page per building in large print with the text and your organization, without names.

![Stairwell notice](circulars-notice.png)

A household with portal and email gets both. Choose only the channels you need: without **Email**, a household with an email address but no portal account gets a letter.

<!-- decision 489 -->

## Sent circulars {#sent}

![Sent circular](circulars-detail.png)

**Correspondence › Circulars** lists the circulars with date, subject, property, channels and how many recipients read them. A click opens one: per household the channel and the status – **Read on …** or **Not read** in the portal, the email status, or **In the letters PDF**. **Letters (PDF)** and **Stairwell notice (PDF)** download the files again; they are also filed with the property.

**Withdraw** removes the circular from the portal. A sent circular cannot be changed; emails and letters already sent stay sent.

<!-- decisions 490, 491 -->

## Good to know {#good-to-know}

- The same text goes to everybody and onto the notice, so circular templates have no tenant placeholders. For a personal letter to each lease use [Serial letters](letters.md#serial).
- Households whose correspondence language is English get the English version of an unchanged shipped template; once you change the text, everybody gets your text.
- Without channels that reach anybody on the reference date, sending is refused – unless you only want the stairwell notice.
- Tenants whose lease ended after sending still see the circular until its display period ends.
- Read status comes only from the portal. Emails carry no tracking pixel.
- You can change the circular templates under **Correspondence › Templates** (category **Circular**) or add your own.

<!-- decisions 489, 491, requirement 178 -->

## Legal background {#legal}

The following rules apply to properties in Germany; for other countries see [Jurisdiction](jurisdictions.md#framework).

Announcing work in good time matters: maintenance and modernisation measures generally have to be announced to tenants beforehand (§§ 555a, 555c BGB), and access to the flat for readings or inspections needs a reasonable notice. A circular documents when and how you informed. This is not legal advice.

## Related chapters {#related}

- [Correspondence](letters.md)
- [Templates](templates.md)
- [Calendar and appointments](calendar.md)
- [Inspection plan](inspection-plan.md)
- [Portal access for tenants and owners](portals-staff.md)
