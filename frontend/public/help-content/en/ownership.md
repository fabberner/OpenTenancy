# Owners

Here you record who owns a property or a single unit, with share and period. Property managers need this to manage on behalf of several owners – for owner statements, letters and the owner portal. Private landlords record themselves and their co-owners.

## Who may do it {#permissions}

**Administrators**, **property managers** and **clerks** add, change and delete owners; everybody else sees them. Owners of an archived property cannot be changed.

<!-- decision 16, requirement 004 -->

## Adding an owner {#create}

1. Create the owner as a [contact](contacts.md#create) first.
2. On the property page click **Add owner** in the section **Owners**.
3. Search the contact by name, choose the scope – **Whole property** or one unit – and enter the **Share** as a fraction, for example 1/2. For a unit with several owners, **Recipient of letters for this unit** sends letters about the unit to this owner only.
4. Enter **Owner from** and, if the ownership has ended, **Owner until**. **Save**.

![Owners of a property](ownership-section.png)

The section lists the current owners first, then future and former ones (greyed out). On the page of a contact the section **Ownership** lists what the contact owns.

## Whole property or single units {#scope}

- An owner of the **whole property** owns all units, for example a single landlord or a community of heirs with shares.
- Owners of **single units** own only their unit, for example apartments bought individually.
- Both can be mixed in one property: the house belongs to A, but one apartment was sold to B.

<!-- decision 17 -->

## Shares {#shares}

Shares are fractions with numerator and denominator (1 to 10,000), for example 1/2 or 250/1,000 – never decimals, so nothing is lost by rounding. If the current shares of the whole property or of a unit do not add up to 1/1, the section shows a warning such as "The current shares of the whole property add up to 1/2, not 1/1". It is only a warning: data are often entered step by step.

<!-- decision 13 -->

## Sale and change of owners {#sale}

Record a sale with **Record sale** (see [Change of owner](ownership.md#owner-change)): it changes the ownerships at the right date and leads through everything that follows. If you correct an ownership by hand instead, do not delete it: set **Owner until** to the last day of the old owner and add the new owner from the next day. The old ownership is kept as former ownership, so earlier owner statements stay correct.

## Change of owner {#owner-change}

When a unit, a co-owner's share or the whole property is sold, the wizard **Record sale** changes the ownerships and starts the process "Change of owner", which leads through the tenant letters, the deposits, the owner statement and the buyer's portal access.

**Who may do it:** **administrators** and **property managers**. The steps of the process are worked through like every [process](processes.md).

1. On the property page, tab **Owners and accounting**, section **Sales** (or on the page of the unit) click **Record sale**.
2. **What is sold:** tick the sellers' ownerships – one or more units, or a share of the whole property – and enter the share each sells; by default the whole share. On a unit page its owners are ticked already.
3. **Buyers:** search an existing contact or create one with **New contact**, and enter each buyer's part of what is sold, for example 1/2 and 1/2. The parts must add up to 1/1.
4. **Dates:** the date of the **purchase contract**, the **transfer of benefits and burdens** (required; it may be in the past) and, if already known, the **land register entry**. For a let flat sold for the first time after the division into condominiums, tick **First sale … (§ 577 BGB)**.
5. **Check:** the wizard shows what changes – the seller's ownership ends on the day before the transfer, the buyers own from the transfer –, the WEG unit accounts that are split, the leases of the sold units with their deposits, warnings (an owner statement covering the transfer, open house money of the seller, running processes, shares that no longer add up to 1/1) and the process steps that do not apply. **Record sale** saves everything at once and opens the page of the sale.

![Sale wizard](ownership-sale-wizard.png)

**The sale page** shows what was sold to whom, the dates, the leases with their deposits and the process. There you enter the **land register entry** when the land registry confirms it, and write the letters: **Write change of landlord** sends the letter "Change of landlord" (§ 566 BGB) to every lease of the sold units – in the tenants' language, archived with the lease and shared in the portal –; for a WEG that requires it, **Write administrator consent** writes the consent under § 12 WEG.

![Sale page](ownership-sale-page.png)

**The process "Change of owner"** has these steps; the deadlines count from the transfer unless stated otherwise:

| Step                                              | Deadline          | Ticks itself off when                                             |
| ------------------------------------------------- | ----------------- | ----------------------------------------------------------------- |
| Purchase contract on file                         | +7 days           | a contract is uploaded to the property                            |
| Inform the tenants about their pre-emption right  | contract +7       | – (only for a first sale after the division)                      |
| Administrator consent (§ 12 WEG)                  | contract +14      | the consent letter is written (only if the community requires it) |
| Record the land register entry                    | +90               | the date is entered on the sale page                              |
| Inform the tenants about the change of landlord   | land register +14 | the letters are written; waits for the land register entry        |
| Pass the deposits on to the buyer                 | +30               | –                                                                 |
| Final owner statement for the seller              | +60               | –                                                                 |
| Assign the utility statements                     | +30               | –                                                                 |
| WEG: final house money of the seller              | +30               | – (only for a WEG)                                                |
| Invite the buyer to the owner portal              | +14               | –                                                                 |
| Management contract and payout account (optional) | +30               | –                                                                 |

Steps that do not apply – no WEG, no consent required, no current lease, not a first sale – are skipped automatically with the reason.

**Undo:** while only the first step is done, **Undo sale** restores the ownerships and the unit accounts and cancels the process. Later, correct the ownerships by hand.

<!-- requirement 063, decisions 190-194 -->

## Good to know {#good-to-know}

- The same contact cannot own the same scope twice in overlapping periods.
- A unit with owners cannot be deleted; end or delete the ownerships first.
- A contact who owns something cannot be deleted.
- For condominiums (WEG) the co-ownership shares of the units are recorded with the WEG community, not here.
- **Sales:** a partial sale (A owns 2/3 and sells 1/3) keeps the seller's rest as a new ownership from the transfer. A sale is refused if the seller does not own on the transfer date, sells more than owned, or a later sale of the same unit is recorded.
- **After the transfer:** leases, rent accounts and payment references do not change. Owner statements split income and expenses by the booking date (see [Owner statements](owner-statements.md#calculation)); statements and unit accounts that are already final are not changed – the check names them.
- **WEG:** the seller's unit account ends on the day before the transfer and keeps its arrears; a settlement resolved after the transfer is owed by the buyer. Whether a sale needs the administrator's consent is set with the community (**Sale needs the administrator's consent (§ 12 WEG)**).
- **Utility statements:** periods that ended before the transfer are settled for the seller's side, the running period as a whole for the buyer's side; the application does not split a statement.
- A seller with portal access keeps it for the data up to the transfer; the account is deactivated automatically six months after the last ownership ended.
- **Recipient of letters:** mark an owner only when the co-owners of the unit named this owner to receive letters for all of them, best in writing. Only one owner of a unit can be marked at a time; the mark ends with the ownership, a buyer starts without it. The [dunning](dunning.md#good-to-know) of house money, the individual statements of the [annual statement](weg-annual-statement.md) and the [meeting invitations](weg-meetings.md#invite) then go to this owner only, at this owner's address. Proposals of written resolutions, owner statements and circulars still go to every owner, and every owner with a portal access still sees the unit. The list of owners marks the recipient with **Recipient of letters**. <!-- decisions 610, 611 -->

<!-- requirement 004, decision 103, requirement 215 -->

## Legal background {#legal}

The following rules apply to properties in Germany; for other countries see [Jurisdiction](jurisdictions.md#framework).

- **§ 566 BGB:** the buyer becomes the landlord with the entry in the land register and takes over the leases as they are.
- **§ 566a BGB:** the buyer takes over the rights and duties from the deposit; the seller remains liable if the buyer cannot repay it.
- **§ 577 BGB:** when a let flat is sold for the first time after the building was divided into condominiums, the tenant has a pre-emption right; the application only asks and adds the step, it does not check whether the right applies.
- **§ 12 WEG:** the declaration of division may require the administrator's consent to a sale.
- Utility statements around a sale follow common practice (BGH VIII ZR 168/03).

This is not legal advice.

<!-- decisions 190-194 -->

## Related chapters {#related}

- [Contacts](contacts.md)
- [Properties and buildings](properties.md)
- [Processes](processes.md)
- [House money and unit accounts](weg-house-money.md#owner-change)
