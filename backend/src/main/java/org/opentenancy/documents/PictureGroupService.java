package org.opentenancy.documents;

import static org.opentenancy.jooq.Tables.DOCUMENT;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

import org.opentenancy.documents.PictureGroupRepository.Group;
import org.opentenancy.documents.PictureGroupRepository.GroupData;
import org.opentenancy.documents.PictureGroupRepository.GroupPicture;
import org.opentenancy.documents.PictureGroupRepository.Phase;
import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.ProblemCodes;
import org.jooq.Record;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Picture groups (requirement 095, decision 270): a group belongs to a property or one of its units; a property group
 * takes pictures of the property and its units, a unit group only pictures of the unit. A picture is in at most one
 * group. Ticket and bills must belong to the same property.
 */
@Service
@Transactional
class PictureGroupService {

    static final int MAX_BILLS = 50;

    private final PictureGroupRepository groups;

    PictureGroupService(PictureGroupRepository groups) {
        this.groups = groups;
    }

    /** A picture to put into a group, with its phase (before, during, after or none). */
    record Assignment(long documentId, Phase phase) {
    }

    /** A group with its own pictures and the pictures of its ticket ("From the ticket", requirement 095). */
    record GroupDetails(Group group, List<GroupPicture> pictures, List<GroupPicture> ticketPictures) {
    }

    @Transactional(readOnly = true)
    List<GroupDetails> ofProperty(long propertyId, Long unitId) {
        groups.propertyArchived(propertyId).orElseThrow(PictureGroupService::notFound);
        return groups.ofProperty(propertyId, unitId).stream().map(this::details).toList();
    }

    @Transactional(readOnly = true)
    List<Group> ofTicket(long ticketId) {
        return groups.ofTicket(ticketId);
    }

    @Transactional(readOnly = true)
    List<Group> ofBill(long billId) {
        return groups.ofBill(billId);
    }

    @Transactional(readOnly = true)
    GroupDetails get(long id) {
        return details(groups.find(id).orElseThrow(PictureGroupService::notFound));
    }

    private GroupDetails details(Group group) {
        Long ticketId = group.data().ticketId();
        return new GroupDetails(group, groups.pictures(group.id()),
                ticketId == null ? List.of() : groups.ticketPictures(ticketId));
    }

    long create(long propertyId, GroupData data, List<Long> billIds) {
        requireChangeable(propertyId);
        GroupData checked = check(propertyId, data, billIds);
        long id = groups.insert(propertyId, checked);
        groups.replaceBills(id, distinct(billIds));
        return id;
    }

    void update(long id, int version, GroupData data, List<Long> billIds) {
        Group group = groups.find(id).orElseThrow(PictureGroupService::notFound);
        requireChangeable(group.propertyId());
        GroupData checked = check(group.propertyId(), data, billIds);
        if (checked.unitId() != null && !checked.unitId().equals(group.unitId())) {
            // A group moved to a unit keeps only pictures of that unit.
            for (GroupPicture picture : groups.pictures(id)) {
                List<Record> own = groups.ownPictures(group.propertyId(), List.of(picture.documentId()));
                if (own.isEmpty() || !checked.unitId().equals(own.getFirst().get(DOCUMENT.UNIT_ID))) {
                    groups.assign(picture.documentId(), null, null);
                }
            }
        }
        if (!groups.update(id, version, checked)) {
            throw new ConcurrentModificationException();
        }
        groups.replaceBills(id, distinct(billIds));
    }

    void delete(long id, int version) {
        Group group = groups.find(id).orElseThrow(PictureGroupService::notFound);
        requireChangeable(group.propertyId());
        if (!groups.delete(id, version)) {
            throw new ConcurrentModificationException();
        }
    }

    /** Puts the pictures into the group (moving them out of another group) with their phase. */
    void assign(long id, List<Assignment> assignments) {
        Group group = groups.find(id).orElseThrow(PictureGroupService::notFound);
        requireChangeable(group.propertyId());
        List<Long> ids = assignments.stream().map(Assignment::documentId).toList();
        List<Record> own = groups.ownPictures(group.propertyId(), ids);
        if (own.size() != new LinkedHashSet<>(ids).size()) {
            throw new FieldValidationException("pictures", "PictureOfProperty");
        }
        if (group.unitId() != null && own.stream().anyMatch(r -> !group.unitId().equals(r.get(DOCUMENT.UNIT_ID)))) {
            throw new FieldValidationException("pictures", "PictureOfUnit");
        }
        for (Assignment assignment : assignments) {
            groups.assign(assignment.documentId(), id, assignment.phase());
        }
    }

    /** Takes a picture out of its group. */
    void release(long documentId) {
        requireChangeable(groups.propertyOfPicture(documentId).orElseThrow(PictureGroupService::notFound));
        groups.assign(documentId, null, null);
    }

    private GroupData check(long propertyId, GroupData data, List<Long> billIds) {
        String title = data.title() == null ? "" : data.title().strip();
        if (title.isEmpty()) {
            throw new FieldValidationException("title", "NotBlank");
        }
        if (data.dateFrom() == null) {
            throw new FieldValidationException("dateFrom", "NotNull");
        }
        if (data.dateTo() != null && data.dateTo().isBefore(data.dateFrom())) {
            throw new FieldValidationException("dateTo", "PeriodOrder");
        }
        if (data.unitId() != null && !groups.unitOfProperty(data.unitId(), propertyId)) {
            throw new FieldValidationException("unitId", "UnitOfProperty");
        }
        if (data.ticketId() != null && !groups.ticketOfProperty(data.ticketId(), propertyId)) {
            throw new FieldValidationException("ticketId", "TicketOfProperty");
        }
        List<Long> bills = distinct(billIds);
        if (bills.size() > MAX_BILLS || !groups.billsOfProperty(bills, propertyId)) {
            throw new FieldValidationException("billIds", "BillOfProperty");
        }
        String description = data.description() == null || data.description().isBlank() ? null
                : data.description().strip();
        return new GroupData(data.unitId(), title, data.dateFrom(), data.dateTo(), description, data.ticketId(),
                data.portalVisible());
    }

    /** Groups of an archived property are read-only like the property (requirement 095). */
    private void requireChangeable(long propertyId) {
        if (groups.propertyArchived(propertyId).orElseThrow(PictureGroupService::notFound)) {
            throw new ConflictException(ProblemCodes.PROPERTY_ARCHIVED,
                    "The property is archived. Restore it before changing it.");
        }
    }

    private static List<Long> distinct(List<Long> ids) {
        return ids == null ? List.of() : new ArrayList<>(new LinkedHashSet<>(ids));
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
