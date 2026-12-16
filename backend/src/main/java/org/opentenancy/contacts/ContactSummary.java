package org.opentenancy.contacts;

import java.util.List;

/**
 * One row of the contact list; contains no sensitive fields. {@code pinnedNote}: subject and start of the note
 * pinned last, only for users with access to personal data (requirement 221).
 */
record ContactSummary(long id, ContactKind kind, String displayName, String email, String phone, String city,
        List<ContactType> types, int pinnedNotes, List<String> trades, String pinnedNote) {

    ContactSummary {
        types = List.copyOf(types);
        trades = trades == null ? List.of() : List.copyOf(trades);
    }

    ContactSummary(long id, ContactKind kind, String displayName, String email, String phone, String city) {
        this(id, kind, displayName, email, phone, city, List.of(), 0, List.of(), null);
    }

    @Override
    public String toString() {
        return "ContactSummary[id=" + id + ", kind=" + kind + ", redacted]";
    }
}
