# Portal access for tenants and owners

Tenants and owners can use their own portal: tenants see their lease, rent account, documents and statements and report damage; owners see their properties, owner statements and – in a WEG – house money, budget, statements, meetings and resolutions. Here you give them access and decide which documents they see.

## Who may do it {#permissions}

- **Administrators**, **property managers** and **clerks** invite to the portal, create access codes and share documents.
- **Administrators** and **property managers** deactivate portal access.

<!-- decision 90 -->

## Giving access {#invite}

Open the contact and the section **Portal access**:

![Portal access of a contact](portals-staff-access.png)

- **Invite by email:** the contact receives an email with a link valid for 30 days. They register (or log in) and confirm the access.
- **Invite by email** sends tenants the invitation to the tenant portal and owners the invitation to the owner portal – each with its own template under **Settings** › **Templates**. <!-- decision 398 -->
- **Access code by letter:** writes the letter **Access to the online portal** with a new code valid for 90 days right away, downloads it as PDF for printing and files it with the contact under **Letters**. The code is only in the letter. The contact opens the address from the letter and enters the code there. Change the text of the letter under **Letter templates**. <!-- decision 397 -->
- The access code letter needs a postal address: the contact's current address, or for a tenant of exactly one current lease the address of the let flat. Without either it is refused with a message, no code is created and an earlier code stays valid; add an address to the contact first. <!-- requirement 217, decision 617 -->

One login can be tenant and owner. A login belongs to one contact of one organization; portal users never see the staff area.

<!-- decision 89, ADR-019 -->

## Sharing documents {#sharing}

- Documents the application creates for a tenant – letters (also dunning letters), utility statements, handover protocols, rent increase declarations – are shared automatically when they are sent.
- Uploaded documents are shared only if you share them in the document section (**Share with the portal**, or **Share with the owners in the portal** for owner documents). **Withdraw** takes a document back.
- Owners who have sold their unit see only what was shared until the end of their ownership.

<!-- decisions 92, 116 -->

## Damage reports from the portal {#tickets}

Tenants report damage with photos in the portal. The report becomes a ticket with status **New**, marked "Reported in the portal". The tenant sees the status and the comments you mark as **Visible to the reporter in the portal**; internal events (contractor, cost limit, bills) stay hidden. See [Tickets](tickets.md#detail).

<!-- decision 93 -->

## Changes by tenants {#requests}

Tenants change their phone numbers and their email address for notifications directly in the portal (recorded in the audit log). Changes of name, address or bank account and all other concerns arrive as requests: see [Requests from the portal](requests.md).

<!-- decision 94 -->

## Deactivating access {#deactivate}

**Deactivate** ends the portal access of a contact at once. Access is deactivated automatically six months after the contact's last lease or ownership ended – late statements can still be read until then.

<!-- decision 89 -->

## Good to know {#good-to-know}

- Notification emails contain only a link, no content; portal users can switch them off.
- Former tenants see what is shared for the property or unit until the end of their lease; documents of the lease itself stay visible. Owners see documents of their unit that are shared from their first day on.
- The portal never shows other tenants or owners – except where WEG law requires it (attendance and votes in the minutes, the resolution register) to owners of the same community.
- Advisory board members also see the bills of their community.
- Owners of let units see the page "Development" with charts of their units – the amounts of their owner statements, vacancy and costs, without tenant names. Switch it off in the [organization settings](organization-settings.md#settings).

<!-- decisions 95, 114, 116 -->

## Related chapters {#related}

- [Contacts](contacts.md)
- [Documents](documents.md#portal)
