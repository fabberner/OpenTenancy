# Direct debit

With a SEPA direct debit mandate you collect rent and house money yourself instead of waiting for transfers. OpenTenancy creates a direct debit run per month from the open amounts, announces them to the debtors and creates the file (pain.008) for your online banking. The bank statement import recognises collections and returned debits.

## Who may do it {#permissions}

- **Administrators**, **property managers** and **accountants** record mandates and create direct debit runs.
- The creditor identifier is entered by **administrators** and **accountants**.
- Everybody else sees mandates and runs; the full IBAN is shown only to roles that see personal data or book payments.

<!-- decisions 71, 515; requirement 181 -->

## Creditor identifier {#creditor-id}

Direct debits need a creditor identifier of the Deutsche Bundesbank (applied for online at glaeubiger-id.bundesbank.de).

1. Open **Accounting** › **Income** › **Direct debits** and the tab **Creditor identifier**.
2. Enter the **Creditor identifier of the organization** and click **Save**.
3. A community of owners collects with its own creditor identifier: enter it under **Bank accounts with their own identifier** at the community's house money account.

![Creditor identifier](direct-debit-creditor-id.png)

<!-- decision 510 -->

## Mandates {#mandates}

You record the mandate in the lease on the tab **Account**, or on the house money account of a unit, under **SEPA mandates**.

1. Click **New mandate**, check the **Account holder** and enter the **IBAN**.
2. If the signed form is already back, enter **Signed on** – the mandate is then **Active**. Otherwise leave the field empty, and the mandate is **Waiting for signature**.
3. From the menu (⋮) download the **Mandate form (PDF)** for signing and later upload it with **Upload signed form**; it is filed with the lease or the property.

![SEPA mandates on the account](direct-debit-mandates.png)

Instead of the paper form, the tenant can give a waiting mandate online: **Give the mandate online by link** in the menu sends the form; the tenant confirms with account holder and IBAN, and the mandate becomes **Active** – see [Confirmation by link](confirmations.md#proof).

The **mandate reference** is made from the lease number, e.g. M-000001-01. A lease or house money account has at most one active mandate; after a change of account, revoke the old one and record a new one.

<!-- decision 511 -->

## Direct debit run {#runs}

1. **Accounting** › **Income** › **Direct debits** › **New run**: choose the **Bank account**, the **Month** and the **Collection date**. The collection date must be a bank working day at least two working days ahead.
2. OpenTenancy adds one line per active mandate with the open rent or house money of the month. Arrears of earlier months are not collected. If you create the run before the month, its charges do not exist yet: the amount is then planned from the rent components or the latest house money, and the collection later pays the charges of this month. **Also collect additional payments from utility statements** adds due statement balances.
3. Leave out single lines with the tick **Collect**.
4. **Send pre-notifications** emails amount, collection date, mandate reference and creditor identifier to every debtor with an email address. Debtors without one are named: notify them by letter and click **Mark as notified**.
5. **Create file** downloads the file. Upload it in online banking and click **Mark as submitted**. After that it can no longer be changed; **Download file** delivers the same file again.

![Direct debit run](direct-debit-run.png)

<!-- decisions 512–514 -->

## Collections and returned debits {#returns}

Import the bank statement as usual (see [Importing bank statements](payments.md#import)):

- A **collection** is recognised by its end-to-end reference and allocated exactly to the collected amounts. If the bank books the run as one batch credit, OpenTenancy splits it into one collection per line.
- A **returned debit** opens the amounts again; the payment gets the status **Returned debit**. The bank fee is charged to the tenant or house money account as **Returned debit fee**. The run and the mandate show the return reason.
- If the debtor disputes the debit, has no valid mandate, closed the account or has died, the mandate is **Suspended** and no longer collected. Clarify the case and click **Reactivate**, or revoke it.

<!-- decision 514 -->

## Good to know {#good-to-know}

- The first debit of a mandate is submitted as **First**, all further ones as **Recurring**.
- A mandate expires when it has not been used for 36 months; OpenTenancy then no longer adds it to runs.
- The pre-notification stays valid as long as the amount does not change – after a rent increase or an adjustment of prepayments, notify again.
- A mandate signed online through a confirmation link follows in a later version.

<!-- decision 512 -->

## Legal background {#legal}

The following rules apply to properties in Germany; for other countries see [Jurisdiction](jurisdictions.md#framework).

The SEPA Core Direct Debit follows the rulebook of the European Payments Council (SDD Core Rulebook) and § 675x BGB: the debtor can return an authorised debit within eight weeks without giving reasons, an unauthorised one within 13 months. Under the rulebook, the pre-notification is due 14 calendar days before the collection unless agreed otherwise. This help is not legal advice.

## Related chapters {#related}

- [Confirmation by link](confirmations.md)
- [Payments](payments.md)
- [Account and charges](charges.md)
- [Open items and dunning](dunning.md)
