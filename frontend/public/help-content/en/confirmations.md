# Confirmation by link

Handover protocols, key receipts, house rules or the consent to a rent increase no longer need to go out on paper and come back signed. Send the document for confirmation: every recipient opens a personal link (or the portal), reads the document, types the name, ticks and may sign with the finger. OpenTenancy files the confirmed PDF with a proof page.

## Who may do it {#permissions}

Who may create the document may send it for confirmation:

- handover protocols, key receipts and house rules: **administrators**, **property managers** and **clerks**,
- consent to a rent increase and any other document: everybody who may write letters,
- SEPA mandates: **administrators**, **property managers** and **accountants**.

Everybody sees the confirmations of a lease or contact. Recipients need no login. Links can be copied only by those who may send for confirmation; documents of contacts are sent only by administrators, property managers and clerks.

<!-- requirement 185 -->

## Sending a document for confirmation {#send}

1. Open the lease (or the contact) and the tab **Documents**. The card **Confirmations by link** lists everything sent so far.
2. Click **Send for confirmation** and choose **What is confirmed**:
   - **Handover protocol**, **Key receipt** or **Document**: choose the PDF of the lease or contact. Lease contracts are not offered, see [Legal background](confirmations.md#legal), <!-- requirement 185, decision 628 -->
   - **House rules**: the current house rules of the property are sent,
   - **Consent to a rent increase**: choose the demand letter and the declared rent increase,
   - **SEPA direct debit mandate**: choose the pending mandate; its form is sent.
3. Tick the **Recipients**. The current tenants are preselected; each recipient confirms separately. A SEPA mandate goes to the account holder only.
4. Optionally write a **Message** and click **Send**.

![Send for confirmation](confirmations-dialog.png)

Shortcuts: the icon **Send for confirmation by link** next to a completed handover protocol, **Ask for consent by link** next to a declared comparative rent increase and **Give the mandate online by link** in the menu of a pending mandate open the same dialog with everything chosen.

Recipients with an email address get the link by email. For recipients without email address, **Copy link** and pass it on, e.g. by text message. Recipients with portal access also find the document in the portal under **Confirmations**.

<!-- decisions 531, 532, 535 -->

## What the recipient sees {#recipient}

The page of the link shows the document, the message and the text to confirm, e.g. "I confirm that the handover protocol … correctly records the handover." The recipient types the full name, ticks **I confirm the text above.**, may sign with the finger and clicks **Confirm** – or **Decline** with a reason. For a SEPA mandate the page also asks for the **Account holder** and the **IBAN**.

![The page of the link on a phone](confirmations-page.png)

<!-- decision 532 -->

## The confirmed PDF and its proof page {#proof}

When a recipient confirms, OpenTenancy appends a proof page to the document and files it with the lease or contact (category **Confirmation**, also shared in the portal). The proof page shows:

- the kind and title of the document and its SHA-256 value – it identifies the confirmed document unchanged,
- the recipient, the typed name and the signature if given,
- the time of the confirmation (Europe/Berlin) and of the link,
- the IP address shortened to the network (e.g. 192.0.2.0/24) and the device (e.g. Chrome / Android),
- for a SEPA mandate the account holder and the IBAN.

The original document stays unchanged.

What happens next:

- **Consent to a rent increase**: once all recipients confirmed, the consent is recorded on the rent increase with the date of the last confirmation; the new rent applies from the effective date.
- **SEPA mandate**: the mandate becomes active with the confirmation date as date of signature, holder and IBAN as entered and the confirmed form as its document.

<!-- decision 533 -->

## Following up {#follow-up}

The card shows the status per recipient: **Sent**, **Opened**, **Confirmed**, **Declined** (with the reason), **Expired** or **Withdrawn**. **Open the confirmed PDF** shows the result.

![Confirmations of a lease](confirmations-section.png)

- Links are valid for 14 days. After 7 days, recipients who were sent the link by email get a reminder.
- If a link expires without an answer, you get a [notification](notifications.md#occasions). Then send a new link or get the signature on paper. <!-- requirement 211, decision 598 -->
- **Send a new link** sends a new link to one recipient; the old one stops working and the 14 days start again.
- **Withdraw** stops all open links of a request; confirmations already given stay. The page then no longer shows the document.

<!-- decision 534 -->

## Good to know {#good-to-know}

- A link is personal: whoever has it can see the document and answer until it expires. Recipients should not forward it.
- If the document was changed after sending, the open links no longer allow an answer; send it again.
- Every tenant confirms separately; a rent increase counts as consented only when all chosen tenants confirmed.
- Leases are not offered for confirmation (see the legal background).
- The house rules are those of the property's current version; a new version needs a new request.

<!-- requirement 185, decisions 531–535 -->

## Legal background {#legal}

The following rules apply to properties in Germany; for other countries see [Jurisdiction](jurisdictions.md#framework).

The confirmation by link is a simple electronic confirmation with a proof page, not a qualified electronic signature. It meets the text form (§ 126b BGB), which suffices for the consent to a rent increase (§ 558b BGB) and for acknowledging protocols and house rules. A SEPA mandate may be given electronically when the creditor can prove it; keep the confirmed form. Fixed-term leases longer than one year need the written form (§ 550 BGB): sign them on paper or with a qualified electronic signature. Not legal advice.

<!-- decision 531 -->

## Related chapters {#related}

- [Handover protocols](handover-protocols.md)
- [Keys](keys.md)
- [Rent adjustments](rent-adjustments.md)
- [Direct debit](direct-debit.md)
- [Documents](documents.md)
