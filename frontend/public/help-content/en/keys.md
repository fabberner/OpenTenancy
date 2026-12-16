# Keys

Who holds which key is a question of security and liability: a lost key of a locking system can mean replacing many cylinders. The key register keeps locking systems, key types and numbered keys per property with issue, return and loss.

![Key register](keys-register.png)

## Who may do this? {#permissions}

**Administrators**, **property managers** and **clerks** keep the register, issue keys and take them back. All other roles see it. Tenants see their own keys in the portal.

<!-- decisions 478, 481 -->

## Setting up the register {#register}

1. Open the tab **Keys** of the property.
2. **Record locking system**: name, manufacturer, system number and where the **security card** is kept, which is needed for copies.
3. **Add key type**: name (e.g. "Flat 3 – group key"), **Kind**, the locking system and the **Locks** the key opens: **Add lock** adds a row with the **Lock** name, e.g. "House door", "Flat 3", "Cellar 3", and the **Place** – a building or unit of the property, or "–". **Number of keys** creates numbered keys at once (1, 2, …).
4. **Add keys** on a key type asks for the **Number of keys** (1 to 50) and adds them with the next numbers.

The header of each key type counts its keys, for example "2 in stock · 1 issued · 1 lost"; the locks are listed with their place: "Opens: House door (Haus A), Flat 3 (W3), Cellar 3".

Keys without a locking system – mailbox keys, for example – are added with **No locking system**.

## Issuing and taking back {#issue}

1. Tick the keys. Keys in stock can be **Issued**, issued keys **Taken back**.
2. When issuing, choose to whom: a **Lease**, a **Contact** (e.g. a service provider), a **Staff member** or an **Other person**.
3. **Write a key receipt** creates a PDF with the keys, which the person signs on the device – or later on the printout. The receipt is stored with the lease (visible in the portal), the contact or the property.

The lease and the contact show the keys they hold; the **History** of the tab shows all bookings.

Instead of signing on paper, the holder can confirm the receipt online: send it with **Key receipt** under [Confirmation by link](confirmations.md#send).

<!-- decision 479 -->

## With the handover protocol {#handover}

In the [handover protocol](handover-protocols.md#fill-in) tick the keys of the register under **Keys**: at move-in keys in stock, at move-out the keys of the lease. Completing the protocol issues them or takes them back. If keys are missing at move-out, the protocol shows a warning; these keys stay issued to the lease.

## Loss {#loss}

**Report loss** on a key asks for a note – for example who pays – and then shows the **affected locks**: the locks of the key type, for a **master key** all locks of the locking system. **Ticket "Replace cylinder"** creates a [ticket](tickets.md) with these locks. A key found again goes back to stock with **Found again**.

<!-- decision 480 -->

## Good to know {#good-to-know}

- A key type with issued keys cannot be deleted.
- Older handover protocols keep their key counts; the count rows stay for keys outside the register.
- When a lease ends or has ended and keys of the register are still issued to it, the [lease page](leases.md#end) warns with a link to the keys.
- The process "Termination and move-out" has the step "Take back all keys of the register": it lists the keys still issued to the lease and ticks itself off when the last one is returned – in the register or with the move-out protocol. Without a key register, skip it; see [Steps that tick themselves off](processes.md#automatic).

<!-- requirement 176 -->
<!-- requirement 216, decision 616 -->

## Legal background {#legal}

The following rules apply to properties in Germany; for other countries see [Jurisdiction](jurisdictions.md#framework).

Whether a tenant has to pay for a lost key and the replacement of a locking system depends on the lease and the case (security risk, fault). The register keeps the costs as a note only. This is not legal advice.

## Related chapters {#related}

- [Confirmation by link](confirmations.md)
- [Handover protocols](handover-protocols.md)
- [Tickets](tickets.md)
