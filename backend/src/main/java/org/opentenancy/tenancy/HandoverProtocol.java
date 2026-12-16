package org.opentenancy.tenancy;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.opentenancy.shared.address.Address;

/**
 * A handover protocol at move-in or move-out (requirement 020, decisions 65-67) with all its parts. Personal data
 * (names, remarks, notes, signatures, the forwarding address); never logged.
 */
record HandoverProtocol(long id, long leaseId, String leaseReference, long propertyId, boolean propertyArchived,
        Kind kind, LocalDate date, Status status, String remarks, Address forwardingAddress, boolean signedOnPaper,
        Long documentId, Instant completedAt, List<Participant> participants, List<Room> rooms,
        List<MeterEntry> meters, List<HandoverKey> keys, int version) {

    enum Kind {
        MOVE_IN,
        MOVE_OUT
    }

    enum Status {
        DRAFT,
        COMPLETED
    }

    enum Role {
        TENANT,
        LANDLORD,
        WITNESS
    }

    enum Condition {
        OK,
        DEFECT,
        NOT_CHECKED
    }

    enum KeyType {
        HOUSE_DOOR,
        APARTMENT,
        MAILBOX,
        CELLAR,
        GARAGE,
        OTHER
    }

    /** A participant; the signature is a PNG until the PDF is written. */
    record Participant(Long contactId, String name, Role role, byte[] signature, Instant signedAt) {

        @Override
        public String toString() {
            return "Participant[role=" + role + ", redacted]";
        }
    }

    record Room(String name, List<Item> items) {
    }

    /** An item of a room; {@code id} is set for stored items (move-out defects become tickets). */
    record Item(Long id, String name, Condition condition, String note, List<Long> photoIds, Long ticketId) {

        @Override
        public String toString() {
            return "Item[id=" + id + ", condition=" + condition + ", redacted]";
        }
    }

    /** A meter of the lease with the protocol's reading, or a note why it could not be read. */
    record MeterEntry(long meterId, String officialId, String type, String measurementUnit, String place,
            LocalDate lastReadingDate, BigDecimal lastReadingValue, BigDecimal value, String notReadableNote,
            Long meterReadingId) {
    }

    record HandoverKey(KeyType type, int count, String note) {
    }

    @Override
    public String toString() {
        return "HandoverProtocol[id=" + id + ", kind=" + kind + ", status=" + status + ", redacted]";
    }
}
