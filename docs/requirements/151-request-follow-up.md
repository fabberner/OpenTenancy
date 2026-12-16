# Feature: Follow-up tasks for requests

- **Phase:** 25, item 3
- **Status:** Done (2026-12-03, phase 25)

## Goal
An approved request does not get lost: approving asks what has to happen next and creates the tasks; the list of other requests shows the message itself.

## Users and roles
Users who decide requests (`REQUEST_DECIDE`); assignees of the tasks.

## Flow (main scenario)
1. **List (decision 401):** each row of "Other requests" shows the subject and the first two lines of the message as the main text; requester, unit, date and status are a smaller second line; the detail shows the full message first.
2. **Approve (decision 400):** "Approve" opens a dialog: answer to the requester (as today) and a list of proposed follow-up tasks for the kind of request, each with a tick, title, responsible person (default: the responsible person of the property) and due date (default: in 7 days); own tasks can be added. Proposals per kind, e.g.:
   - pet / subletting / structural change: "Check documents", "Add the permission to the lease file";
   - other / repair-like: "Order a craftsman", "Inform the requester about the date";
   - contact data / bank details change: "Update master data".
3. **Status:** approved requests with open tasks are "In progress"; when the last task is done the request becomes "Done" (shown to the requester as "approved").
4. The tasks link back to the request; the request shows its tasks.

## Edge cases and error cases
- **No task chosen:** allowed; the request is "Done" at once.
- **Rejecting:** no tasks (as today).
- **Task deleted:** counts as done for the status.

## Data
`task.request_id` (nullable, FK); request status gains `IN_PROGRESS` and `DONE` (approved stays as the decision).

## Acceptance criteria
- [ ] Approving with two tasks creates them with the request link; the status turns "Done" after both are done (integration test).
- [ ] The list shows the message preview (E2E).

## User documentation
- **Help:** "Requests" (list, approve with tasks, status), "Tasks" (link to the request); screenshots.
- **What's new:** "Follow-up tasks when approving requests".

## Not included
- Automatic craftsman orders.

## Implementation plan
1. Changeset: `task.request_id`, status values; repository and service; event when a task is done.
2. API: approve with tasks; proposals endpoint per kind.
3. UI: list layout, approve dialog, tasks on the request.

## Implementation notes
- **Follow-up tasks** are ordinary tasks with `task.portal_request_id` (the column existed for the review task); the review task (kind `PORTAL_REQUEST`) is closed on the decision, the follow-ups stay. No changeset was needed.
- **Status (deviation):** no new stored statuses. "In progress" is derived: an approved request with open follow-up tasks shows "In progress" to staff (list, section, detail); the requester always sees "Approved". This avoids a second status that must follow the tasks.
- **Proposals** live in the frontend per kind of request (de/en texts) and are unticked; the button says how many tasks are created. Meter readings are approved without the dialog (also the bulk approval).
- **List:** `preview` (first 160 characters of an other request) and `openTasks` in the summary; the detail shows the message as a highlighted block.
