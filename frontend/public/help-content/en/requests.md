# Requests from the portal

Tenants and owners send requests from the portal instead of emails and phone calls: a free-text request today, and more kinds of requests (contact data, co-residents, sublease, landlord confirmation, meter readings) as they are added. The management reviews each request, asks questions if needed and decides; the requester sees the status and the answer in the portal.

## Who may do it {#permissions}

- **All staff roles** read requests.
- **Administrators**, **property managers** and **clerks** write messages, ask questions and decide.
- Requests that are declarations of the landlord with legal effect – such as a sublease permission – are decided only by **administrators** and **property managers**; clerks can still write messages.
- The review task of a new request goes to the **responsible user** of the property, or stays unassigned without one.

<!-- decisions 171, 74 -->

## The request list {#list}

**Issues** › **Requests** in the menu lists the requests from the portal, open ones first; the number next to the menu entry **Issues** counts the open requests. Filter by status, kind and property, or search for the requester, property or lease reference. The lease and contact pages show their requests in the tab with the tasks.

For **Other requests** the beginning of the message stands below the kind. An approved request with open follow-up tasks is **In progress** until the tasks are done. <!-- requirement 151 -->

![Request list](requests-list.png)

<!-- requirement 059 -->

## Reviewing a request {#review}

1. Open the request in the list or from its task. If you may decide requests, the status changes from **Submitted** to **In review**.
2. Check the requester, what the request concerns (property, unit, lease), the request itself and its attachments. For co-residents, subleases, landlord confirmations and contact data the page also shows what you need to decide while the request is open:
   - **Co-resident:** the co-residents now, the persons now and the number of persons afterwards, see [Co-residents](leases.md#occupants).
   - **Sublease:** the rent, area and persons of the lease, earlier sublease permissions and a hint if a granted one overlaps, see [Sublease permissions](leases.md#sublease).
   - **Landlord confirmation:** for a move-in the date it is due at the registration office with the days left, see [Landlord confirmation](leases.md#landlord-confirmation).
   - **Contact data:** for a new bank account whether the contact has it already; a known account is not added a second time.
3. Write a **Message to the requester**, or tick **Question – the requester has to answer**: the status becomes **Waiting for the requester** until the requester answers in the portal. An **Internal note** is only for colleagues and never shown in the portal.
4. Decide with **Approve** (see [Follow-up tasks](requests.md#follow-up)) or **Reject**. A rejection needs an answer; for an approval the answer is optional. The requester sees the decision and the answer in the portal, and the review task closes.

![Reviewing a request](requests-detail.png)

If the matter needs a visit – a repair or a reading, for example – **Offer appointments** at the top offers the tenants of the lease time slots in the portal while the request is open, see [Offering appointments](calendar.md#offer). Requests of owners have no lease and no such button.

<!-- decisions 169, 170; requirement 216; requirement 220 -->

## Follow-up tasks when approving {#follow-up}

So that nothing is forgotten after an approval, **Approve** opens a window **Approve the request – what has to be done?**:

1. The application proposes tasks for the kind of request, for example **Order a craftsman** or **Check the documents**. Tick what is due and change the text, **Responsible** and **Due on** if needed.
2. **Add task** adds another row.
3. **Approve and create … tasks** decides the request and creates the tasks; **Approve without tasks** only approves. **Cancel** leaves the request open.

Without a choice the responsible person of the property is in charge and the task is due in seven days. The tasks appear under **Tasks** and on the request under **Follow-up tasks**. Until all are done the request shows **In progress**; the requester sees **Approved** in the portal and never the tasks. Meter readings are taken over without this window.

![Follow-up tasks when approving](requests-follow-up.png)

<!-- decision 400 -->

## Kinds of requests {#types}

| Kind                       | What the requester sends                                                                                    | What an approval does                                                                                                                 |
| -------------------------- | ----------------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------- |
| **Other request**          | free text and up to five attachments                                                                        | nothing beyond the answer: it means "done"                                                                                            |
| **Change of contact data** | a new name, a postal address (owners) or forwarding address (tenants), a bank account; attachments as proof | the contact is changed; the old name stays in the change history, the previous address becomes "previous", proofs move to the contact |
| **Co-resident**            | a person moving in (name, relationship, date) or out                                                        | see [Co-residents](leases.md#occupants)                                                                                               |
| **Sublease permission**    | scope, subtenants, period, reason                                                                           | a permission or refusal letter, see [Sublease permissions](leases.md#sublease); administrators and property managers only             |
| **Landlord confirmation**  | move-in or move-out, date, persons                                                                          | the confirmation is created, see [Landlord confirmation](leases.md#landlord-confirmation)                                             |
| **Meter readings**         | per meter the value, the date and a photo                                                                   | a reading per approved meter, see [Readings by tenants](meters.md#tenant-readings)                                                    |

The message "Change name, address or bank account" from the portal profile arrives as an **Other request** too.

<!-- requirement 059 -->

## Good to know {#good-to-know}

- A tenant or owner can send at most 10 requests per day, each with at most 5 attachments (PDF or pictures up to 20 MB; pictures are stored without location data).
- The requester can **withdraw** an open request; its task then closes. Decided and withdrawn requests cannot be reopened – the requester sends a new one.
- If two colleagues decide at the same time, the second gets a message that the request was changed meanwhile.
- The requester gets an email with a link – never the content – when you ask a question, write a message or decide. They can switch it off in the portal.
- Attachments of requests are not in the document list of the organization; they are shown with their request.
- Requests contain personal data; the change history shows that the data of a request changed, not the values.

<!-- decisions 172, 95 -->

- **Notifications:** new requests and replies reach the responsible user of the property, else everyone who decides requests; the author of a message is never notified. See [Notifications](notifications.md#occasions).

## Related chapters {#related}

- [Portal access](portals-staff.md)
- [Tasks](tasks.md)
- [Contacts](contacts.md)
