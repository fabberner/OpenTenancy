# Email and mailboxes

OpenTenancy connects your email mailboxes: a shared mailbox of the management (for example info@) and your own mailbox. The **Inbox** shows their emails directly from the mail server – OpenTenancy does not copy them.

## Who may do this? {#permissions}

- **Every user** can connect an own mailbox in the **Inbox**; only they see it.
- **Administrators** connect shared mailboxes of the organization under **Settings** › **Organization** › **Shared mailboxes**.
- Shared mailboxes are seen by everybody who may read personal data: **administrators**, **managers** and **clerks**. Only administrators change or remove them.

<!-- decision 413 -->

## Connect a mailbox {#connect}

![The window "Connect mailbox"](email-connect.png)

1. Open **Communication** › **Inbox** in the navigation and choose **Connect mailbox**.
2. Enter the **Email address** and a **Name**, for example "Management Muster".
3. Choose your **Provider**: IONOS, STRATO, WEB.DE, GMX, Telekom, Outlook.com or Gmail fill the servers in. For other providers choose **Other provider** and enter **Incoming server (IMAP)**, **Outgoing server (SMTP)**, **Port** and **Encryption** from your provider's instructions.
4. **User name** is usually the email address; it is filled in.
5. Enter the **Password**. Many providers need an **app password** created in their account settings instead of the normal one.
6. **Test** signs in to both servers and names the problem if it fails. **Save** connects the mailbox.

<!-- decisions 414, 419 -->

## Microsoft 365 and Google {#oauth}

If the operator of the installation registered OpenTenancy at Microsoft or Google, the window **Connect mailbox** shows **Sign in with Microsoft 365** and **Sign in with Google**. A click leads to the provider's login; after you agreed, you come back to the inbox with the mailbox connected – no app password is needed and none is stored. Administrators tick **Shared mailbox of the organization** first to connect the shared mailbox this way.

If the sign-in expires or the access was revoked at the provider, the inbox says so; **Sign in again** in the mailbox settings renews it. Sign in with the same mailbox as before; for another one connect a new mailbox.

<!-- requirement 161, decision 414 -->

## Read emails {#inbox}

![The inbox without a mailbox](email-inbox-empty.png)

- Choose the **Mailbox** and the **Folder** above the list; **Search sender or subject** searches on the mail server.
- Unread emails are shown in bold. Opening an email marks it read on the mail server, too; **Mark as unread** undoes that.
- Attachments are downloaded with a click.
- **Move to …** on an open email moves it into another folder of the mail server; the menu lists the other folders (**Inbox** for the inbox). Flags and the mark "OpenTenancy" move with it.
- The checkbox in front of an email selects it, up to 20 of the page. With a selection, **Take over (3)** takes them over one after the other (see below) and **Move (3)** moves them into a folder; **Clear selection** ends it. Changing the folder, the page or the mailbox clears the selection, too.
- The gear next to the folder opens the **Mailbox settings**: change servers or password, or **Remove mailbox**. The emails stay on the mail server.

<!-- decision 415, requirement 218 -->

## Take an email into the correspondence {#take-over}

1. Open the email in the **Inbox** and choose **Take over**.
2. The window **New note** opens with subject, text, sender and date of the email. If the sender's address belongs to exactly one contact, the contact is chosen – with its current lease and property if it has exactly one. Otherwise choose them from the proposals or search them.
3. **Save** keeps the note with the original email (`.eml`) and its attachments as documents of the first object. The email then shows **Taken over** in the inbox, and the mail server keeps the mark "OpenTenancy" where it supports it.

The email appears in the [timeline](communication.md#timeline) of the property, unit, lease and contact and under **Correspondence** › **Emails** (see [Correspondence](letters.md#sent)).

- **Sender without contact:** if no contact has the sender's address, the window says so and offers **New contact**. The contact form opens with the email address and the name of the sender; the new contact is chosen for the note.
- **Taken over before:** if the email is already in the correspondence, the window says so and offers **Open entry**, which shows the existing note. Saving anyway keeps it a second time.
- **Several emails:** select them in the list and choose **Take over (3)**. The window opens once per email, from top to bottom, each filled from its own sender; its title says **Take over email 1 of 3**. **Save** keeps the email, **Skip** goes on with the next one, **Cancel** stops the rest. A confirmation names how many were taken over and skipped.

<!-- requirement 159, decision 416; requirement 218, decisions 620 and 621 -->

## Reply and forward {#reply}

**Reply** on an open email opens **Reply** with the sender as recipient, "Re:" before the subject and the quoted text. The answer goes out from the same mailbox, refers to the email answered and is kept in the correspondence at the contacts with the recipient's address (see [Send by email](letters.md#send-email)).

**Forward** opens **Forward** without a recipient, with "Fwd:" before the subject and the sender, date, subject and recipients of the email above its text. The attachments of the email are listed by name; remove the ones that should not go along with the cross on their chip. Together they may have at most 20 MB. The forwarded email goes out from the same mailbox, is kept in its folder for sent emails and in the correspondence at the contacts with a recipient's address.

<!-- requirement 160; requirement 218, decision 622 -->

## E-invoices {#e-invoices}

Attachments that are XRechnung or ZUGFeRD invoices are marked **E-invoice**. Administrators, property managers and accountants choose **Record bill** next to the attachment: the window **Record bill** opens prefilled from the invoice with the file attached. See [E-invoices](bills.md#e-invoices).

<!-- requirement 182, decision 517 -->

## Good to know {#good-to-know}

- The inbox always shows the current state of the mail server; emails deleted or moved in another email program disappear here too. Folders are created and renamed in your email program; OpenTenancy moves emails only between existing folders of one mailbox.
- A few old mail servers cannot move a single email safely; OpenTenancy then says so and leaves the email where it is. Move it in your email program. <!-- requirement 218 -->
- Passwords are stored encrypted and never shown again. When you change the settings, an empty password field keeps the stored password – unless you change a server or a port: then enter the password again, so that it never goes to a server it was not entered for. <!-- open-source audit, finding 5.4 -->
- If the operator did not set a secret key (`APP_SECRET_KEY`, see [Installation and operation](installation-and-operation.md#email)), mailboxes cannot be connected.
- The email server of the installation for notifications and invitations is separate; it is set under **Settings** › **Organization** › **Email**. Administrators can choose a shared mailbox there to send the emails of the application instead (see [Organization settings](organization-settings.md#email)). <!-- requirement 218, decision 624 -->
- On an installation of the self-hosting package the IMAP and SMTP servers must not point into the network of the installation itself (for example `localhost`); OpenTenancy refuses them with a message. <!-- requirement 188, decision 548 -->
- A mailbox signed in through Microsoft 365 or Google gets an email naming the organization and the user who connected it, so its owner notices an unexpected sign-in and can remove the access in the account of the provider. Connecting, changing and removing mailboxes is in the audit log; the password or token is not. <!-- requirement 188, decision 549 -->

## Legal background {#legal}

_Not legal advice._ Emails from tenants and owners contain personal data. Shared mailboxes are therefore visible only to roles that may read personal data; your own mailbox is visible only to you.

## Related chapters {#related}

- [Correspondence](letters.md)
- [Communication](communication.md)
- [Organization settings](organization-settings.md)
- [Users and roles](users-and-roles.md)
