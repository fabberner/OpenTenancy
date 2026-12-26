package org.opentenancy.shared.api;

/**
 * Machine-readable codes in the {@code code} property of problem details (RFC 9457). The frontend
 * maps them to translated messages; they are part of the API contract and must stay stable.
 */
public final class ProblemCodes {

    /** Bean Validation failed; the {@code errors} property lists the fields. */
    public static final String VALIDATION_FAILED = "VALIDATION_FAILED";

    /** The record was changed by someone else since it was loaded (optimistic locking). */
    public static final String CONCURRENT_MODIFICATION = "CONCURRENT_MODIFICATION";

    /** The requested sort field or direction is not supported. */
    public static final String INVALID_SORT = "INVALID_SORT";

    /** At most five notes are pinned per object (requirement 125). */
    public static final String NOTE_PIN_LIMIT = "NOTE_PIN_LIMIT";

    /** A change of the history cannot be undone: not a change of master data, or only masked fields (req. 124). */
    public static final String AUDIT_NOT_UNDOABLE = "AUDIT_NOT_UNDOABLE";

    /** The change was undone already; the history shows by whom (requirement 132). */
    public static final String AUDIT_ALREADY_UNDONE = "AUDIT_ALREADY_UNDONE";

    /**
     * A field of the change was changed again since; the later change has to be undone first (req. 124). The problem
     * names the {@code field} and the {@code laterEntryId} (requirement 132).
     */
    public static final String AUDIT_CHANGED_AGAIN = "AUDIT_CHANGED_AGAIN";

    /** Archived properties are read-only until they are restored. */
    public static final String PROPERTY_ARCHIVED = "PROPERTY_ARCHIVED";

    /** The last building of a property cannot be deleted. */
    public static final String LAST_BUILDING = "LAST_BUILDING";

    /** A building with units cannot be deleted. */
    public static final String BUILDING_HAS_UNITS = "BUILDING_HAS_UNITS";

    /** A property with units cannot be deleted, only archived. */
    public static final String PROPERTY_HAS_UNITS = "PROPERTY_HAS_UNITS";

    /** A unit with owners cannot be deleted; its ownerships must be deleted first. */
    public static final String UNIT_HAS_OWNERS = "UNIT_HAS_OWNERS";

    /** A contact that is referenced, e.g. as an owner, cannot be deleted (decision 11). */
    public static final String CONTACT_IN_USE = "CONTACT_IN_USE";

    /** A property, unit or contact with documents cannot be deleted; its documents must be deleted first. */
    public static final String HAS_DOCUMENTS = "HAS_DOCUMENTS";

    /** A document cannot be deleted before the end of its retention date. */
    public static final String DOCUMENT_RETAINED = "DOCUMENT_RETAINED";

    /** The uploaded file is larger than allowed. */
    public static final String FILE_TOO_LARGE = "FILE_TOO_LARGE";

    /** A lease needs at least one tenant to be activated, and an activated lease keeps at least one. */
    public static final String LEASE_WITHOUT_TENANT = "LEASE_WITHOUT_TENANT";

    /** The lease has already been activated. */
    public static final String LEASE_ALREADY_ACTIVE = "LEASE_ALREADY_ACTIVE";
    /** Requirement 171: a notice on a lease that already has an end date needs "replace". */
    public static final String LEASE_END_DATE_SET = "LEASE_END_DATE_SET";
    /** Requirement 171: drafts and ended leases cannot be terminated. */
    public static final String LEASE_NOT_RUNNING = "LEASE_NOT_RUNNING";

    /** A lease with documents or bookings cannot be deleted. */
    public static final String LEASE_IN_USE = "LEASE_IN_USE";

    /** The initial rent term belongs to the lease and cannot be deleted. */
    public static final String INITIAL_RENT_TERM = "INITIAL_RENT_TERM";

    /** A unit with leases cannot be deleted. */
    public static final String UNIT_HAS_LEASES = "UNIT_HAS_LEASES";

    /** Generated charges cannot be changed; changes of the lease create corrections. */
    public static final String CHARGE_NOT_MANUAL = "CHARGE_NOT_MANUAL";

    /** A charge with payments cannot be changed or deleted. */
    public static final String CHARGE_PAID = "CHARGE_PAID";

    /** The same bank statement file was already imported for the account. */
    public static final String STATEMENT_ALREADY_IMPORTED = "STATEMENT_ALREADY_IMPORTED";

    /** Only open incoming payments can be allocated or ignored. */
    public static final String PAYMENT_NOT_OPEN = "PAYMENT_NOT_OPEN";

    /** The payment is not allocated. */
    public static final String PAYMENT_NOT_ALLOCATED = "PAYMENT_NOT_ALLOCATED";

    /** Only manual payments can be deleted. */
    public static final String PAYMENT_NOT_MANUAL = "PAYMENT_NOT_MANUAL";
    /** The lease or unit account belongs to a property the payment's bank account is not used for (decision 339). */
    public static final String PAYMENT_PROPERTY_MISMATCH = "PAYMENT_PROPERTY_MISMATCH";

    /** A bank account with imported payments cannot be deleted. */
    public static final String BANK_ACCOUNT_IN_USE = "BANK_ACCOUNT_IN_USE";

    /** Only dunning drafts can be approved or discarded. */
    public static final String DUNNING_NOT_DRAFT = "DUNNING_NOT_DRAFT";

    /** Only approved dunning notices can be cancelled. */
    public static final String DUNNING_NOT_APPROVED = "DUNNING_NOT_APPROVED";

    /** The lease has been paid off in the meantime; the dunning draft was discarded. */
    public static final String NOTHING_OVERDUE = "NOTHING_OVERDUE";

    /** The lease already has an open (draft or declared) rent increase. */
    public static final String RENT_INCREASE_OPEN = "RENT_INCREASE_OPEN";

    /** The rent increase is not in a status that allows this step. */
    public static final String RENT_INCREASE_STATUS = "RENT_INCREASE_STATUS";

    /** Rent increases are not possible for this lease (draft, ended, stepped rent, subsidized housing). */
    public static final String RENT_INCREASE_NOT_POSSIBLE = "RENT_INCREASE_NOT_POSSIBLE";

    /** A void bill cannot be changed. */
    public static final String BILL_VOID = "BILL_VOID";

    /** A meter with readings cannot be deleted; it is replaced instead. */
    public static final String METER_HAS_READINGS = "METER_HAS_READINGS";

    /** The meter has already been replaced. */
    public static final String METER_REMOVED = "METER_REMOVED";

    /** A property, building or unit with meters cannot be deleted. */
    public static final String HAS_METERS = "HAS_METERS";

    /** A final utility statement run cannot be changed or recalculated. */
    public static final String STATEMENT_RUN_FINAL = "STATEMENT_RUN_FINAL";

    /** The completeness check of the run has errors that are neither fixed nor accepted with a note. */
    public static final String STATEMENT_INCOMPLETE = "STATEMENT_INCOMPLETE";

    /** The statement has already been sent (or was corrected). */
    public static final String STATEMENT_NOT_DRAFT = "STATEMENT_NOT_DRAFT";

    /** Only a sent statement can be recorded as sent by post (requirement 209). */
    public static final String STATEMENT_NOT_SENT = "STATEMENT_NOT_SENT";

    /** Letters are written and statements sent only for final runs. */
    public static final String STATEMENT_RUN_NOT_FINAL = "STATEMENT_RUN_NOT_FINAL";

    /** Only statements of leases with prepayments are sent (decision 43). */
    public static final String STATEMENT_NOT_BILLED = "STATEMENT_NOT_BILLED";

    /** Only the latest sent version of a statement can be corrected. */
    public static final String STATEMENT_NOT_CORRECTABLE = "STATEMENT_NOT_CORRECTABLE";

    /** Only open tasks can be changed, completed or cancelled; only closed ones reopened. */
    public static final String TASK_NOT_OPEN = "TASK_NOT_OPEN";

    /** The status change is not allowed from the ticket's current status (decision 56). */
    public static final String TICKET_STATUS_TRANSITION = "TICKET_STATUS_TRANSITION";

    /** Done and cancelled tickets cannot be changed; reopen them first. */
    public static final String TICKET_CLOSED = "TICKET_CLOSED";

    /** None of the recipients of an email has an email address; the letter has to go by post. */
    public static final String NO_EMAIL_ADDRESS = "NO_EMAIL_ADDRESS";

    /**
     * The contact has no current postal address (and, as tenant, no single current lease whose unit address could be
     * used); the access code letter is not written (requirement 217, decision 617).
     */
    public static final String NO_POSTAL_ADDRESS = "NO_POSTAL_ADDRESS";

    /** A template preview took longer than its limit and was stopped (requirement 217, L6). */
    public static final String PREVIEW_TIMEOUT = "PREVIEW_TIMEOUT";

    /** Only failed emails can be queued again. */
    public static final String EMAIL_NOT_FAILED = "EMAIL_NOT_FAILED";

    /** The template's category does not fit the recipient (e.g. a contractor order to a lease). */
    public static final String TEMPLATE_CATEGORY = "TEMPLATE_CATEGORY";

    /** Shipped templates cannot be deleted; they can be deactivated or reset. */
    public static final String TEMPLATE_SHIPPED = "TEMPLATE_SHIPPED";

    /** A template or the letter layout has errors; the problem lists the findings per part (requirement 054). */
    public static final String TEMPLATE_INVALID = "TEMPLATE_INVALID";

    /** A stored template or layout no longer passes the check; it has to be fixed (decision 159). */
    public static final String TEMPLATE_BROKEN = "TEMPLATE_BROKEN";

    /** An image of the image library is used by the layout or a template (decision 155). */
    public static final String TEMPLATE_IMAGE_IN_USE = "TEMPLATE_IMAGE_IN_USE";

    /** The image library is full: 20 images or 5 MB (decision 155). */
    public static final String TEMPLATE_IMAGE_LIMIT = "TEMPLATE_IMAGE_LIMIT";

    /** Not a PNG or JPEG image, too large or in a colour model that cannot be embedded (decision 155). */
    public static final String TEMPLATE_IMAGE_UNSUPPORTED = "TEMPLATE_IMAGE_UNSUPPORTED";

    /** An image with this name exists already. */
    public static final String TEMPLATE_IMAGE_NAME_TAKEN = "TEMPLATE_IMAGE_NAME_TAKEN";

    /** Completed handover protocols cannot be changed or deleted. */
    public static final String HANDOVER_NOT_DRAFT = "HANDOVER_NOT_DRAFT";

    /** Only completed handover protocols can be sent or turned into tickets. */
    public static final String HANDOVER_NOT_COMPLETED = "HANDOVER_NOT_COMPLETED";

    /** The lease already has a completed handover protocol of this kind. */
    public static final String HANDOVER_EXISTS = "HANDOVER_EXISTS";

    /** Meter readings or signatures are missing or conflicting; see the protocol's problems. */
    public static final String HANDOVER_INCOMPLETE = "HANDOVER_INCOMPLETE";

    /** Written-form declarations (e.g. terminations) are never sent by email (decision 62). */
    public static final String WRITTEN_FORM_REQUIRED = "WRITTEN_FORM_REQUIRED";

    /** The organization needs at least one active administrator (requirement 022). */
    public static final String LAST_ADMIN = "LAST_ADMIN";

    /** Administrators cannot deactivate themselves. */
    public static final String CANNOT_DEACTIVATE_SELF = "CANNOT_DEACTIVATE_SELF";

    /** The invitation link is unknown, expired, withdrawn or already used. */
    public static final String INVITATION_INVALID = "INVITATION_INVALID";

    /** The email of the login is not the invited address, or was not verified. */
    public static final String INVITATION_OTHER_EMAIL = "INVITATION_OTHER_EMAIL";

    /** The login already belongs to an organization (a login belongs to exactly one, ADR-003). */
    public static final String ALREADY_MEMBER = "ALREADY_MEMBER";

    /** A user or an open invitation with this email address exists already. */
    public static final String USER_EXISTS = "USER_EXISTS";

    /** The property already has an owner statement for (part of) the period (requirement 023). */
    public static final String OWNER_STATEMENT_OVERLAP = "OWNER_STATEMENT_OVERLAP";

    /** Owner statements of a property are finalized in the order of their periods. */
    public static final String OWNER_STATEMENT_ORDER = "OWNER_STATEMENT_ORDER";

    /** Final owner statements cannot be calculated again, changed or deleted. */
    public static final String OWNER_STATEMENT_FINAL = "OWNER_STATEMENT_FINAL";

    /** Letters and sending need a final owner statement. */
    public static final String OWNER_STATEMENT_NOT_FINAL = "OWNER_STATEMENT_NOT_FINAL";

    /** The owner statement has no owners, so there is no letter. */
    public static final String OWNER_STATEMENT_EMPTY = "OWNER_STATEMENT_EMPTY";

    /** A property belongs to another DATEV client already (requirement 024). */
    public static final String DATEV_PROPERTY_TAKEN = "DATEV_PROPERTY_TAKEN";

    /** Accounts are missing in the DATEV account mapping; the preview lists them. */
    public static final String DATEV_MAPPING_MISSING = "DATEV_MAPPING_MISSING";

    /** The bulk run is not in a status that allows this, e.g. starting a run that is already running. */
    public static final String BULK_RUN_STATUS = "BULK_RUN_STATUS";

    private ProblemCodes() {
    }

    /** The portal invitation or access code is unknown, expired, used or withdrawn. */
    public static final String PORTAL_ACCESS_INVALID = "PORTAL_ACCESS_INVALID";

    /** Staff logins cannot use the portal, and portal logins cannot join an organization as staff (ADR-019). */
    public static final String PORTAL_LOGIN_IS_STAFF = "PORTAL_LOGIN_IS_STAFF";

    /** The login already belongs to another contact's portal account. */
    public static final String PORTAL_LOGIN_TAKEN = "PORTAL_LOGIN_TAKEN";

    /** Too many wrong access codes; the login has to wait (requirement 027). */
    public static final String PORTAL_TOO_MANY_ATTEMPTS = "PORTAL_TOO_MANY_ATTEMPTS";

    /** A portal limit was reached, e.g. damage reports per day or photos per report (requirement 027). */
    public static final String PORTAL_LIMIT = "PORTAL_LIMIT";

    /** The portal account is already deactivated. */
    public static final String PORTAL_ACCOUNT_INACTIVE = "PORTAL_ACCOUNT_INACTIVE";

    /** The contact is neither tenant nor owner, so the portal would show nothing (requirement 027). */
    public static final String PORTAL_NO_RELATION = "PORTAL_NO_RELATION";

    /** The property already has a WEG community. */
    public static final String COMMUNITY_EXISTS = "COMMUNITY_EXISTS";

    /** The co-ownership shares of the units do not add up to the total of the declaration of division. */
    public static final String SHARES_INCOMPLETE = "SHARES_INCOMPLETE";

    /** A unit with a co-ownership share has no owner, so no house money can be charged. */
    public static final String UNIT_WITHOUT_OWNER = "UNIT_WITHOUT_OWNER";

    /** Only draft budgets can be changed, activated or deleted. */
    public static final String BUDGET_NOT_DRAFT = "BUDGET_NOT_DRAFT";

    /** The community already has a draft annual statement for the year. */
    public static final String COMMUNITY_STATEMENT_EXISTS = "COMMUNITY_STATEMENT_EXISTS";

    /** Only draft annual statements can be calculated, deleted or finalized. */
    public static final String COMMUNITY_STATEMENT_NOT_DRAFT = "COMMUNITY_STATEMENT_NOT_DRAFT";

    /** The annual statement has errors (e.g. a bank difference) or was not calculated, so it cannot be finalized. */
    public static final String COMMUNITY_STATEMENT_HAS_ERRORS = "COMMUNITY_STATEMENT_HAS_ERRORS";

    /** The meeting is held or cancelled and cannot be changed (requirement 031). */
    public static final String MEETING_CLOSED = "MEETING_CLOSED";

    /** A resolution item has no or invalid votes, so the meeting cannot be closed. */
    public static final String MEETING_VOTES_INVALID = "MEETING_VOTES_INVALID";

    /** The resolution was rejected, has nothing to apply or was applied already. */
    public static final String RESOLUTION_NOT_APPLICABLE = "RESOLUTION_NOT_APPLICABLE";

    /** The written resolution is closed. */
    public static final String WRITTEN_RESOLUTION_CLOSED = "WRITTEN_RESOLUTION_CLOSED";

    /** The subsidy binding has not ended yet or its end was confirmed already (requirement 048). */
    public static final String SUBSIDY_END_NOT_PENDING = "SUBSIDY_END_NOT_PENDING";

    /** The request type cannot be used by this requester or for this object (requirement 059, decision 168). */
    public static final String REQUEST_TYPE_NOT_AVAILABLE = "REQUEST_TYPE_NOT_AVAILABLE";

    /** The lease already has an open request of this type (decision 172). */
    public static final String REQUEST_ALREADY_OPEN = "REQUEST_ALREADY_OPEN";

    /** A reading request can be reminded once, after its deadline, while it is open (decision 183). */
    public static final String READING_REMINDER_NOT_POSSIBLE = "READING_REMINDER_NOT_POSSIBLE";

    /** Only shipped process templates can be reset, and they cannot be deleted (requirement 062). */
    public static final String PROCESS_TEMPLATE_NOT_SHIPPED = "PROCESS_TEMPLATE_NOT_SHIPPED";

    /** A process runs with the template, so it cannot be deleted. */
    public static final String PROCESS_TEMPLATE_IN_USE = "PROCESS_TEMPLATE_IN_USE";

    /** The process with this template already runs on the object (requirement 062). */
    public static final String PROCESS_ALREADY_RUNNING = "PROCESS_ALREADY_RUNNING";

    /** The step or process is already finished (requirement 062). */
    public static final String PROCESS_STEP_CLOSED = "PROCESS_STEP_CLOSED";

    /** The template is for another kind of object (requirement 062). */
    public static final String PROCESS_OBJECT_MISMATCH = "PROCESS_OBJECT_MISMATCH";

    /** A step after the first one of the change of owner is done, or the new unit account has bookings (063). */
    public static final String SALE_NOT_UNDOABLE = "SALE_NOT_UNDOABLE";

    /** A later sale of the unit or share exists (requirement 063). */
    public static final String LATER_SALE_EXISTS = "LATER_SALE_EXISTS";

    /** No lease of the sold units runs, so there is no tenant to write to (requirement 063). */
    public static final String NO_CURRENT_LEASE = "NO_CURRENT_LEASE";

    /** The sale was undone and cannot be changed any more (requirement 063). */
    public static final String SALE_CANCELLED = "SALE_CANCELLED";

    /** No owner is recorded for the dwelling, so the landlord confirmation cannot name the landlord. */
    public static final String NO_OWNER = "NO_OWNER";

    /** The co-resident has moved out already (requirement 061). */
    public static final String OCCUPANT_MOVED_OUT = "OCCUPANT_MOVED_OUT";

    /** The request is decided or withdrawn and cannot be changed any more (decision 169). */
    public static final String REQUEST_CLOSED = "REQUEST_CLOSED";

    /** The legal rules of the function are not implemented for the property's jurisdiction (requirement 064). */
    public static final String LEGAL_AREA_NOT_COVERED = "LEGAL_AREA_NOT_COVERED";

    /** Required data of the lease contract is missing (requirement 065); the detail names the gaps. */
    public static final String LEASE_CONTRACT_INCOMPLETE = "LEASE_CONTRACT_INCOMPLETE";

    /** The lease contract is signed; changes need an addendum (decision 217). */
    public static final String LEASE_CONTRACT_SIGNED = "LEASE_CONTRACT_SIGNED";

    /** A deposit settlement is offered only after the end of the lease or the move-out (requirement 072). */
    public static final String DEPOSIT_SETTLEMENT_NOT_DUE = "DEPOSIT_SETTLEMENT_NOT_DUE";

    /** The deposit settlement is final; it cannot be changed any more (requirement 072). */
    public static final String DEPOSIT_SETTLEMENT_FINAL = "DEPOSIT_SETTLEMENT_FINAL";

    /** The deposit settlement holds no retention to release, or it was released already (requirement 072). */
    public static final String DEPOSIT_NO_RETENTION = "DEPOSIT_NO_RETENTION";
    /** Only the newest version of house rules can be deleted (requirement 079). */
    public static final String HOUSE_RULES_NOT_NEWEST = "HOUSE_RULES_NOT_NEWEST";

    /** The dispatch was withdrawn; it cannot be withdrawn again (requirement 092). */
    public static final String DISPATCH_WITHDRAWN = "DISPATCH_WITHDRAWN";

    /** The current password is wrong (desktop app, requirement 100). */
    public static final String WRONG_PASSWORD = "WRONG_PASSWORD";

    /** Local users exist only in the desktop app (requirement 100, ADR-041). */
    public static final String LOCAL_LOGIN_ONLY = "LOCAL_LOGIN_ONLY";

    /** An export can only be imported into an organization without data (requirement 155, decision 408). */
    public static final String TRANSFER_NOT_EMPTY = "TRANSFER_NOT_EMPTY";

    /** The uploaded file is not an OpenTenancy export (requirement 155). */
    public static final String TRANSFER_INVALID = "TRANSFER_INVALID";

    /** The export was written by a newer version of OpenTenancy (requirement 155). */
    public static final String TRANSFER_FORMAT = "TRANSFER_FORMAT";

    /** The export is encrypted and its password is missing or wrong (requirement 206). */
    public static final String TRANSFER_PASSWORD = "TRANSFER_PASSWORD";

    /** The folder of the automatic export is not set, missing or not writable (requirement 206). */
    public static final String EXPORT_FOLDER_UNAVAILABLE = "EXPORT_FOLDER_UNAVAILABLE";

    /** Without APP_SECRET_KEY the password of the automatic export cannot be stored (requirement 206). */
    public static final String EXPORT_NO_SECRET_KEY = "EXPORT_NO_SECRET_KEY";

    /**
     * The address of a server (Paperless-ngx, mailbox, metering company) points into the installation's own network
     * (requirement 188, decision 548).
     */
    public static final String ADDRESS_NOT_ALLOWED = "ADDRESS_NOT_ALLOWED";

    /** The mailbox server refused the user name or password (requirement 158). */
    public static final String MAIL_AUTHENTICATION = "MAIL_AUTHENTICATION";

    /** The mailbox server cannot be reached (host, port, encryption; requirement 158). */
    public static final String MAIL_CONNECTION = "MAIL_CONNECTION";

    /** The folder or message no longer exists in the mailbox (requirement 158). */
    public static final String MAIL_NOT_FOUND = "MAIL_NOT_FOUND";

    /** The mailbox server answered with an error (requirement 158). */
    public static final String MAIL_ERROR = "MAIL_ERROR";

    /**
     * The mailbox server knows neither MOVE nor UIDPLUS, so a message cannot be moved without touching others
     * (requirement 218).
     */
    public static final String MAIL_MOVE_UNSUPPORTED = "MAIL_MOVE_UNSUPPORTED";

    /** The email to forward is no longer in its folder (requirement 218): 404. */
    public static final String MAIL_MESSAGE_GONE = "MAIL_MESSAGE_GONE";

    /** The installation has no APP_SECRET_KEY, so no mailbox password can be stored (requirement 158). */
    public static final String MAILBOX_NO_KEY = "MAILBOX_NO_KEY";

    /**
     * Servers or ports of a mailbox changed without a new password: the stored one goes only to the servers it was
     * entered for (finding 5.4 of the open-source audit).
     */
    public static final String MAILBOX_PASSWORD_REQUIRED = "MAILBOX_PASSWORD_REQUIRED";

    /** Paperless-ngx refused the API token (requirement 163). */
    public static final String PAPERLESS_AUTHENTICATION = "PAPERLESS_AUTHENTICATION";

    /** Paperless-ngx cannot be reached (address, TLS, timeout; requirement 163). */
    public static final String PAPERLESS_CONNECTION = "PAPERLESS_CONNECTION";

    /** The address is not a Paperless-ngx 3.x (no or an old API version; requirement 163). */
    public static final String PAPERLESS_VERSION = "PAPERLESS_VERSION";

    /** The document no longer exists in Paperless-ngx (requirement 164). */
    public static final String PAPERLESS_NOT_FOUND = "PAPERLESS_NOT_FOUND";

    /** Paperless-ngx answered with an error (requirement 163). */
    public static final String PAPERLESS_ERROR = "PAPERLESS_ERROR";

    /** The organization has no Paperless-ngx connection (requirement 164). */
    public static final String PAPERLESS_NOT_CONNECTED = "PAPERLESS_NOT_CONNECTED";

    /** A stored password or token cannot be read: APP_SECRET_KEY is missing or changed (requirement 211). */
    public static final String SECRET_UNREADABLE = "SECRET_UNREADABLE";

    /** The installation has no APP_SECRET_KEY, so no API token can be stored (requirement 163). */
    public static final String PAPERLESS_NO_KEY = "PAPERLESS_NO_KEY";

    /** The Paperless-ngx document was filed before; filing it again needs a confirmation (requirement 164). */
    public static final String PAPERLESS_ALREADY_FILED = "PAPERLESS_ALREADY_FILED";

    /** A document with the same file is stored already; filing it needs a confirmation (requirement 164). */
    public static final String PAPERLESS_SAME_CONTENT = "PAPERLESS_SAME_CONTENT";

    /** The contact is the service provider of a service contract and stays a service provider (requirement 174). */
    public static final String CONTACT_IS_CONTRACTOR = "CONTACT_IS_CONTRACTOR";

    /** A service contract with bills cannot be deleted; end it instead (requirement 174). */
    public static final String CONTRACT_HAS_BILLS = "CONTRACT_HAS_BILLS";

    /** Keys of this key type are issued; they must be returned first (requirement 176). */
    public static final String KEYS_ISSUED = "KEYS_ISSUED";

    /** The key is not in the status the action needs (in stock, issued, lost; requirement 176). */
    public static final String KEY_NOT_AVAILABLE = "KEY_NOT_AVAILABLE";

    /** The appointment is cancelled and cannot be changed (requirement 177). */
    public static final String APPOINTMENT_CANCELLED = "APPOINTMENT_CANCELLED";

    /** The offered time slot is no longer available (requirement 177). */
    public static final String SLOT_TAKEN = "SLOT_TAKEN";

    /** A circular reaches nobody: no tenants on the date and no stairwell notice (requirement 178). */
    public static final String NO_RECIPIENTS = "NO_RECIPIENTS";

    /** The property has a site inspection in progress; continue it instead of starting another (requirement 179). */
    public static final String SITE_INSPECTION_RUNNING = "SITE_INSPECTION_RUNNING";

    /** The site inspection belongs to another device; take it over first (requirement 179, decision 495). */
    public static final String SITE_INSPECTION_OTHER_DEVICE = "SITE_INSPECTION_OTHER_DEVICE";

    /** The site inspection is completed or cancelled and cannot be changed (requirement 179). */
    public static final String SITE_INSPECTION_CLOSED = "SITE_INSPECTION_CLOSED";

    /** A listing needs a unit that is vacant or whose lease has an end date (requirement 180). */
    public static final String UNIT_NOT_AVAILABLE = "UNIT_NOT_AVAILABLE";

    /** The listing is let or withdrawn and cannot be changed (requirement 180). */
    public static final String LISTING_CLOSED = "LISTING_CLOSED";

    /** The applicant has not reached the stage the action needs, e.g. the viewing (requirement 180). */
    public static final String APPLICANT_STAGE = "APPLICANT_STAGE";

    /** The viewing slot is full or no longer offered (requirement 180). */
    public static final String VIEWING_FULL = "VIEWING_FULL";

    /** Too many requests from this address or to this listing; try again later (requirement 180). */
    public static final String TOO_MANY_REQUESTS = "TOO_MANY_REQUESTS";

    /** The debtor already has an active or pending SEPA mandate (requirement 181). */
    public static final String MANDATE_EXISTS = "MANDATE_EXISTS";

    /** A direct debit run needs the creditor identifier of the organization or account (requirement 181). */
    public static final String CREDITOR_ID_MISSING = "CREDITOR_ID_MISSING";

    /** The file of the direct debit run was created already; its lines are fixed (requirement 181). */
    public static final String RUN_NOT_DRAFT = "RUN_NOT_DRAFT";

    /** The web service of the metering company could not be reached or answered with an error (requirement 183). */
    public static final String METERING_CONNECTION = "METERING_CONNECTION";

    /** The metering company refused the user, password or client credentials (requirement 183). */
    public static final String METERING_AUTHENTICATION = "METERING_AUTHENTICATION";

    /** The access has no web service; its data come as files (requirement 183). */
    public static final String METERING_FILE_ONLY = "METERING_FILE_ONLY";

    /** The billing unit is not assigned to a property yet (requirement 183). */
    public static final String METERING_NOT_MAPPED = "METERING_NOT_MAPPED";

    /** Secrets cannot be stored: the installation has no secret key (requirement 183). */
    public static final String METERING_NO_SECRET_KEY = "METERING_NO_SECRET_KEY";

    /** The ticket has no contractor ordered or no link yet (requirement 184). */
    public static final String CONTRACTOR_MISSING = "CONTRACTOR_MISSING";

    /** The order of the link is declined or its ticket closed: no more actions (requirement 184). */
    public static final String CONTRACTOR_ORDER_CLOSED = "CONTRACTOR_ORDER_CLOSED";

    /** The confirmation link was answered, withdrawn, expired or its document changed (requirement 185). */
    public static final String CONFIRMATION_CLOSED = "CONFIRMATION_CLOSED";
}
