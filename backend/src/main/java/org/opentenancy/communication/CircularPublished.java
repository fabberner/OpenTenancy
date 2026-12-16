package org.opentenancy.communication;

import java.util.Set;

/** A circular was put into the portal; the portal notifies these contacts (requirement 178). */
public record CircularPublished(long circularId, Set<Long> contactIds) {

    public CircularPublished {
        contactIds = Set.copyOf(contactIds);
    }
}
