# Desktop app on this computer

With the desktop app **OpenTenancy** you can work entirely on one computer: without a server, without internet and without anyone looking after an installation. The app brings its own database and keeps documents in a folder of your choice. It is meant for private landlords who manage their houses themselves, alone or with a few people on the same computer.

There is **no portal** for tenants and owners in this way of working: letters, statements and reminders go by post as PDF, or by email through your own email account. If you need the portal or several computers, use an installation on a server or NAS (see [Installation and operation](installation-and-operation.md#desktop)).

## Who may do it {#permissions}

Whoever installs the app sets it up and becomes its first **administrator**. Administrators add further users with their roles, as in a server installation (see [Users and roles](users-and-roles.md)). Every user can change their own password. Only administrators see **Users and roles**.

<!-- decisions 272, 291, requirement 100 -->

## The first start {#first-start}

![The start page with the form for working on this computer](desktop-local-setup.png)

1. Install the app as described in [The desktop app](installation-and-operation.md#desktop) and start it.
2. Under **Work on this computer**, click **Set up**.
3. Enter the **Name of your management**, **Your name**, your **Email address (your login)** and a **Password (at least 10 characters)** twice.
4. Keep the suggested **Folder for the data** (in your documents) or choose another one on this computer. Network drives and shared folders do not work; the app refuses them.
5. Click **Set up**. The first start takes about half a minute: the app prepares its programs, creates the database and starts the application.
6. Log in with your email address and password. The tour shows you around.

The installation now appears in the list of the start page under its name, marked **On this computer**. You can keep installations on servers in the same list.

## Starting and quitting {#start-and-quit}

![The app is starting: somebody is moving in on the street](desktop-local-starting.png)

- Every start of the app starts the database and the application in the background, usually within about ten seconds, and then shows the login page.
- Until then you see a street where something different happens depending on the time of day: in the morning the sun rises, during the day somebody moves in, in the evening and at night the lights go on. The current step is shown above the houses. If you have set your operating system to **less motion**, the picture stands still.
- The login page is light by day and dark after sunset. The app computes this from the date and does not ask for your location. <!-- requirement 212, decision 600 -->
- **Stay logged in on this computer** on the login page keeps you logged in for 30 days. Leave it off on a computer that others use.
- **Quit** the app as usual (on the Mac with Cmd+Q). The app stops the database cleanly and, if a backup is set up, backs up – at most once a day.
- If the app crashed, the database repairs itself at the next start.

What the application otherwise does at night, such as charging rents and reminding of deadlines, it makes up for after the start. See [Nightly jobs and technical problems](installation-and-operation.md#operating-problems). <!-- requirement 208 -->

## Users and passwords {#users}

- Administrators add users under **Settings** › **Users & access** with **New user**: email address, name, roles and a first password. Tell the user the password; they log in on this computer with their email address.
- **Set new password** (the password icon in the row of a user) gives a user a new password, for example when they forgot theirs. It also unlocks a user who typed a wrong password five times; otherwise the login is locked for five minutes.
- Every user changes their own password under **Your menu** › **Change password**.

## Backup {#backup}

Without a backup, your data are lost when the computer fails or is stolen. The app therefore warns at every start when something is wrong (see [Backup warnings](desktop-local.md#backup-warnings)).

![The backup settings](desktop-local-backup.png)

1. In the menu choose **OpenTenancy** › **Backup …**.
2. Choose the **Folder for the backups** – best on a USB drive or another device, not on the same disk.
3. Enter a **Backup password (at least 10 characters)** twice and click **Set up backup**. Keep the password apart from the computer: without it, no backup can be restored, not even by us.
4. **Back up now** backs up at once; the app restarts for it.

From then on the app backs up when you quit, at most once a day. Each backup is one encrypted file with the database and all documents; the last 30 are kept.

## Backup warnings {#backup-warnings}

At the start the app tells you

- that no backup is set up, or that none has been made since it was set up,
- that the last backup **failed** – with the date, the reason and the time of the last backup that worked,
- that the backup folder cannot be reached, for example because the USB drive is missing,
- that the last backup is older than 7 days.

Fix the cause and click **Back up now**; with **Later** the app warns again at the next start. After a failure it also tries again the next time you quit. A backup also counts as failed if the computer was switched off during it: after quitting, wait a moment before you shut the computer down or unplug the drive.

If **Back up now** or **Restore** fails, the app says so as soon as it has started again. After a failed restore you keep working with today's data.

<!-- requirement 207, decision 587 -->

## Restoring a backup {#restore}

1. In the menu choose **OpenTenancy** › **Backup …**. The list shows the backups in the backup folder.
2. Enter the backup password next to the backup and click **Restore**.
3. Confirm. The app restarts with the data of that time.

Everything entered after the backup is lost. Today's data stay in the folder `before-restore` of the data folder until the next restore. A backup can also be restored on another computer: set up the app there with any data folder, set up the backup with the folder of the backups and restore.

## If the app does not start {#start-failed}

If the application does not start, the app says so and names its log file, for example `logs/postgres.log` or `logs/backend.log` in the data folder. **Show log file** opens the folder with the file; send it to whoever helps you – it contains no passwords.

If the **database** did not start, for example because files in the data folder are damaged, the message offers a backup as well:

1. Click **Restore from backup …**. The backup window opens.
2. If the backup was not set up on this computer (for example after moving to a new one), enter the **Folder for the backups** and the backup password twice and click **Set up backup**; the list of backups appears.
3. Enter the backup password next to a backup and click **Restore**, then confirm.
4. The app starts with the data of that time. If the database still does not start, the same message appears again.

The damaged `database` and `documents` stay in the folder `before-restore` of the data folder until the next restore. Everything entered after the backup is lost. **Close** returns to the start page. After a failed update or with a database of another version, no restore is offered: there a backup would not help (see [Good to know](desktop-local.md#good-to-know)).

<!-- requirement 100, requirement 223, decision 644 -->

## Automatic export {#export}

The app can write all data regularly as a ZIP file into a folder, for example the folder of your cloud storage. Choose the folder in the menu **OpenTenancy** › **Folder for the export …**; everything else is described in [Automatic export into a folder](organization-settings.md#automatic-export). The export does not replace the backup.

<!-- requirement 206, decision 585 -->

## Sending emails {#email}

Without an email account, the app cannot send emails; you print letters and statements as PDF. Emails you send anyway are **Failed** in the outbox after about a day; with an account, send them there with **Send again**. To send emails through your own account:

1. In the menu choose **OpenTenancy** › **Sending emails …**.
2. Enter **SMTP server**, **Port**, **Encryption**, **User name**, **Password** and **Sender address** as your email provider names them.
3. Click **Save and restart**.

The password is stored encrypted by the operating system. **Remove account** stops sending.

## Updates {#updates}

During the test phase, whoever gives you the app gives you new versions too; install them over the old one. At the first start of a new version, the app copies the database before it converts it. If the conversion fails, the app puts the copy back and asks you to install the previous version again.

## Good to know {#good-to-know}

- **Disk encryption:** the data folder is not encrypted by the app. Switch on the encryption of the operating system – BitLocker on Windows, FileVault on the Mac, LUKS on Linux –, so that a stolen computer does not reveal any data.
- **Only this computer:** the database and the application listen only on this computer; nobody in the network reaches them.
- **One computer at a time:** the data folder must not be opened by two computers, not even through a shared folder. Work with several computers on a server installation.
- **Not available:** the portal for tenants and owners, invitations by email, the backup status of a server installation, and the text recognition of scans and photos – PDFs with text are searchable by their content, scans only by their name.
- **Moving to a server** is not possible yet; it will come as an export for a server installation.
- The logs are in the folder `logs` of the data folder; they contain no passwords.
- **Database version:** the app brings its own PostgreSQL. If a data folder comes from an app with another major version of it, the app says so at the start and changes nothing; open it with that version of the app. Backups, too, can only be restored by an app with the same database version.

<!-- decisions 291, 292, 293, 294, 295, 296, requirement 100, ADR-041; requirement 102 -->

## Legal background {#legal}

Under the GDPR (Art. 32) you must protect personal data appropriately and be able to restore them after an incident. Disk encryption, a password per user and regular encrypted backups on another device help you meet this. The backups are processing of personal data too and belong in your record of processing activities; deleted data leave them after the last 30 backups. This is not legal advice.

## Related chapters {#related}

- [Installation and operation](installation-and-operation.md)
- [Users and roles](users-and-roles.md)
- [Getting started](getting-started.md)
