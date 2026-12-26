# Site inspection

A regular walk through the building finds defects before they become damage and documents that you take care of safety. The walk-through runs on the phone or tablet from a checklist – also in cellars and backyards without network. At the end every defect becomes a ticket, and the protocol is filed with the property.

![Walk-through on the phone](site-inspection-walk.png)

## Who may do this? {#permissions}

Administrators, managers and clerks start, carry out and complete walk-throughs. Administrators change the checklists. All staff roles read the protocols.

## Starting a walk-through {#start}

1. Open the property, tab **Inspection plan**, and choose **Start site inspection** under **Site inspections**. If the [inspection plan](inspection-plan.md) contains an inspection of kind **Site inspection**, you can also start it from its menu (⋮); completing then records that inspection.
2. Choose the **Checklist** and, for several buildings, the **Buildings**.
3. **Start site inspection** loads the walk-through onto this device and opens it. Do this while you still have network, e.g. in the office or at the front door.

The checklist is copied at the start; later changes to the checklist do not affect a running walk-through.

<!-- decisions 494, 495, 498 -->

## On site {#walk}

The page shows one section at a time, with large buttons for the thumb:

- Per point choose **In order**, **Defect** or **Not checked**. A second tap removes the choice.
- **Note and place** opens a note; for a defect also **Building**, **Unit**, **Place** (e.g. "cellar corridor") and **Priority**.
- **Photo** opens the camera. Photos are reduced to 1600 pixels and kept on the device until they are sent.
- **Add defect** records a defect that is not on the checklist; it appears under **Further defects**.
- **Next** and **Back**, or the field **Section**, move between the sections; the bar at the top shows how many points are checked.

Avoid photos on which people can be recognised.

<!-- decisions 494, 496 -->

## Without network {#offline}

![Offline on the phone](site-inspection-offline.png)

While the walk-through is open, everything you enter is stored on the device first. Without network the banner **Offline – saved on this device** shows how many photos are waiting. As soon as the network is back, the entries are sent one by one and **Synchronised** confirms it. Closing the app loses nothing: open the walk-through again and continue.

The page also opens without network if the walk-through was loaded onto the device before – in the installed web app and in the apps for iPhone, iPad and Android, also after the app was closed. Open the installation as usual: instead of only **No connection to your installation**, the page lists the **Site inspections on this device** with property, checklist, start date and the photos waiting. Tap one to continue it; **Try again** opens the application as soon as the connection is back.

![The site inspections on this device without network](site-inspection-offline-list.png)

In the apps for iPhone and iPad this works once the installation was opened with the current version of the app: the app then keeps a copy of the site inspection page (program code, no data). Other pages need a connection.

<!-- decision 495, ADR-053; requirement 223, decision 643 -->

## Another device {#device}

A running walk-through belongs to one device. Another device or browser shows **In progress on another device (iPad of …) since …**. **Take over** continues it there after a confirmation. The first device then shows **Taken over on another device** on its next attempt to send; entries it had not sent can be saved with **Download entries** (a file with the entries and photos) and then removed with **Remove from this device**.

<!-- decision 495 -->

## Completing {#complete}

![Completing](site-inspection-complete.png)

Completing needs a connection. On the last section choose **Complete**:

1. Enter **Participants** and **Weather** if you like; they appear in the protocol.
2. For every defect choose **New ticket** (default: title from the point, description from the note, building or unit, priority and photos), **Add to ticket …** (an open ticket of the property gets a comment) or **No ticket**.
3. **Complete** creates the tickets, writes the protocol and completes a planned site inspection of the property.

The protocol "Site inspection <property> <date>" lists every point with its result, notes, places, ticket numbers and the photos of the defects. It is stored with the property as **Protocol**; you can share it with the owners like any document. The list **Site inspections** on the property opens it with **Protocol**.

**Cancel site inspection** in the menu (⋮) deletes a running walk-through with its photos.

<!-- decisions 496, 497, 498 -->

## Checklists {#checklists}

![Checklists](site-inspection-checklists.png)

**Settings › Templates › Checklists** lists the checklists. The shipped **General site inspection** covers stairwell, lighting, doors and locks, cellar, roof and gutter, outdoor area, playground, waste area, and fire protection and escape routes – in German and English. Administrators change a checklist (sections, points and a hint per point), **Copy** it as their own or **Reset** a shipped one.

<!-- decision 494 -->

## Good to know {#good-to-know}

- Only one walk-through per property can run at a time.
- If the device storage is full, a photo is refused with a message; the results are still kept.
- If the server refuses the entries for good (e.g. the property was deleted meanwhile), the page says so; download the entries before removing them from the device.
- Photos on a lost device are personal data until they are sent. Complete walk-throughs promptly. When you log out, the site inspections are removed from the device; if something was not sent yet, you are asked first. An automatic logout keeps them, so nothing gets lost.
- The desktop app does walk-throughs online only.
- There is no caretaker role: a walk-through is done by administrators, managers or clerks.

<!-- decisions 495, 499, requirement 179 -->

## Legal background {#legal}

The following rules apply to properties in Germany; for other countries see [Jurisdiction](jurisdictions.md#framework).

The duty to maintain safety (_Verkehrssicherungspflicht_, § 823 BGB) requires reasonable checks of the building and its outdoor areas; a dated protocol with photos documents them. How often and how thoroughly depends on the building – twice a year is common. This is not legal advice.

## Related chapters {#related}

- [Inspection plan](inspection-plan.md)
- [Tickets](tickets.md)
- [Documents](documents.md)
- [Phone and tablet](phone-and-tablet.md)
