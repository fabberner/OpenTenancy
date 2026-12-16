# Setup

The setup assistant takes a new management to the start in four steps: the management's details, users, templates and email. Then you create the first property or import it.

## Who may do this? {#permissions}

**Administrators** only. Other roles do not see the assistant.

<!-- requirement 154 -->

## The steps {#steps}

At the first login of an administrator of a new management the assistant opens by itself. Each step shows the forms that also exist under **Settings**; what you save there applies at once.

1. **Management:** name, sender of letters and emails, language of letters, colours. Save the details.

   ![Step Management](setup-management.png)

2. **Users:** invite colleagues with their role; they receive an email with a link.

   ![Step Users](setup-users.png)

3. **Templates:** the letter layout with logo, sender line and footer applies to all letters. Below it, **Standard templates** lists the shipped letter templates in the language of your letters, by category. They are switched on; switch off the ones you do not need. A switched-off template is not offered when writing letters, in either language; you switch it on again under **Correspondence** › **Templates**. **See all templates** leads to the list.

   ![The standard templates in the templates step](setup-templates.png)

4. **Email:** sender and server of the installation; **Send test email** sends you an email. Optionally, connect a shared mailbox, for example info@…, so that its emails arrive in the inbox (see [Email](email.md#connect)). Nothing in this step is required to go on.

   ![Step Email](setup-email.png)

5. **Done:** **Create the first property** or **Import a property** opens the matching window, **Import an export of another installation** leads to the [import](organization-settings.md#data); **Finish the setup** leads to the overview.

   ![Step Done](setup-done.png)

**Next** marks a step as done and opens the next one. You can also open the steps by their titles in any order.

<!-- decisions 406, 407, 638 -->

## Continue later {#later}

**Later** at the top right closes the assistant. Until the setup is finished, the **Overview** shows a card with the progress, for example "Setup: 2 of 4 steps done", and **Continue the setup**; the assistant then starts at the first open step. **Hide** on the card asks once more and then finishes the setup, as **Finish the setup** does. Under **Settings** › **Organization**, **Open setup assistant** opens it at any time, also after it was finished.

<!-- decision 639 -->

## Good to know {#good-to-know}

- Managements that existed before the assistant count as set up; the assistant does not open there by itself.
- While the setup is open, the application does not offer the tour yet.
- The operator of the installation enters the email sending service (see [Installation and operation](installation-and-operation.md#email)).

## Related chapters {#related}

- [Organization settings](organization-settings.md)
- [Users and roles](users-and-roles.md)
- [Templates](templates.md)
- [Properties](properties.md)
