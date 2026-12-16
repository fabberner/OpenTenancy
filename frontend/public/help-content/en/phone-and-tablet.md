# On phone and tablet

OpenTenancy works in the browser of every phone and tablet. If you use it often there, add it to the **home screen**: it then opens like an app, in a window of its own without the browser's address bar, and starts faster. The same works on a computer with Chrome or Edge.

## Who may do it {#permissions}

Everyone who can log in – staff as well as tenants and owners in the portal. Installing is a function of the browser and needs no permission.

<!-- requirement 117, decisions 345, 346 -->

## iPhone and iPad {#ios}

![The steps in OpenTenancy on an iPhone](phone-and-tablet-install-hint.png)

1. Open OpenTenancy in Safari (or another browser) and log in.
2. Tap **Share** in the browser bar (the square with the arrow pointing up).
3. Choose **Add to Home Screen** and tap **Add**.

Until you have done it once, your menu at the top right (your name) shows **Add to Home Screen** with these steps; **Got it** hides the entry.

## Android {#android}

1. Open OpenTenancy in Chrome and log in.
2. Chrome offers **Install app** at the bottom or in its menu (the three dots) › **Add to Home screen** › **Install**.

A long press on the icon shows the shortcuts **Tasks** and **Tickets**.

## Computer {#desktop}

In Chrome or Edge, click the install icon at the right end of the address bar, or in the browser menu choose **Install OpenTenancy**. The app then has its own window and an entry in the start menu or the dock. If you want an app with several installations or one that works without a server, use [the desktop app](installation-and-operation.md#desktop) instead.

## Working in the staff area on the phone {#staff}

![The tasks as cards on a phone](phone-and-tablet-tasks.png)

The staff area adapts to the phone, so the work on the way is quick: the overview, tasks, tickets and requests, looking up properties, units, leases and contacts, photos and meter readings.

- **Lists as cards:** properties, contacts, leases, tasks, tickets, requests and documents show each entry as a card with its name and the most important facts. Tap a card to open it. Other tables, such as statements or reports, keep their columns; swipe sideways inside the table – the page itself never moves sideways.
- **Search:** the magnifier at the top right opens the [search](search.md) on the full screen. <!-- decision 507 -->
- **Menu:** the button with the three lines at the top left opens the main menu. Your name and the language are behind the symbols at the top right.
- **Forms** fill the screen; **Save** and **Cancel** stay at the bottom.
- **Call and write:** on a contact, tap the phone number to call or the email address to write. On a phone, the map button next to an address opens it in the map app.
- **Photos:** in the pictures of a property or unit, **Take photo** opens the camera directly; handover protocols take photos per room as well.

Statements, the DATEV export, reports and templates are desk work; they work on the phone but are easier on a computer.

<!-- requirement 118, decision 347 -->

## The apps {#apps}

![The start page of the app with two installations](phone-and-tablet-app.png)

Besides the home screen, there are apps for Android and – with the App Store release – for iPhone and iPad. They are a window for your installations, like the desktop app:

1. Install the app. For Android, the APK file comes with every version of OpenTenancy; your administrator gives it to you.
2. Under **Address**, enter the address of your installation, or tap **Scan QR code** and point the camera at the code of the page **/device-setup** of your installation.
3. Tap **Add**. The app checks the address and opens the installation; log in as in the browser.

The app keeps the list of installations; tap one to open it. **Remove** deletes it from the list. Back to the list: on the first page of an installation, the back button (Android) or a swipe from the left edge (iPhone, iPad). Links to other websites open in the browser of the device.

Files such as statements, letters, documents and exports open on the device: PDFs and pictures in the preview, where you can share or save them, all other files – CSV, Excel, ZIP – in the share menu, for example with **Save to Files**. Files larger than 50 MB can only be downloaded in the browser.

If the app says that the installation does not answer, the device does not trust its certificate yet: set it up first as described in [Phones and tablets in the local network](installation-and-operation.md#devices).

<!-- requirement 120, decisions 350–353 -->

## New versions {#updates}

When your installation has a new version, a dark bar at the top says **A new version of OpenTenancy is ready.** Click **Reload** when it suits you; nothing reloads on its own, so an open form keeps what you entered. The app checks at every start and every 6 hours.

## Without connection {#offline}

Without network, or when the server is not reachable, the app shows **No connection to your installation**. Check the connection of the device and tap **Try again**. Working without connection is not possible: your data stay on the server. The one exception is a [site inspection](site-inspection.md#offline) loaded onto the device: it opens and records results and photos without network. If walk-throughs are kept on the device, the page lists them under **Site inspections on this device**, also after the app was closed. <!-- requirement 179, requirement 223 -->

## Good to know {#good-to-know}

- **What stays on the device:** only the program itself – scripts, styles, icons and translations; in the apps for iPhone and iPad also a copy of the site inspection page per installation (program code, no data), removed with the installation. Data, documents and photos are not kept on the device – except a [site inspection](site-inspection.md#offline) loaded onto it until it is sent; they are loaded from the server each time.
- **Several installations:** an app belongs to the address of its installation. A second installation is a second app on the home screen; on iPhone and iPad you can change its name when adding it.
- **Certificate:** browsers install only from addresses with a trusted certificate (HTTPS). An installation in the local network with its own certificate (mode "lan") needs that certificate on the device first; until then the browser shows the pages but offers no install. The installation's page **/device-setup** shows how, see [Phones and tablets in the local network](installation-and-operation.md#devices).
- **Desktop app:** the desktop app of OpenTenancy loads the program itself and needs none of this.
- **Files in the apps:** a file you open stays in the app's temporary storage until the app starts again; a file you save or share is where you put it.

## Legal background {#legal}

The web app keeps no personal data on the device, so there is nothing to delete there when a device is lost or passed on. The apps keep a file you open only until their next start; files you save or share yourself stay where you put them – delete them there when they are no longer needed. Log out and remove the app from the home screen like any other app. This is not legal advice.

## Related chapters {#related}

- [Getting started](getting-started.md#login)
- [Installation and operation](installation-and-operation.md#updates)
- [Portals for tenants and owners](portals-staff.md)
