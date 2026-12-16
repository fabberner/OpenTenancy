package org.opentenancy.documents;

import static org.opentenancy.jooq.Tables.PICTURE_GROUP;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.opentenancy.documents.DocumentService.Content;
import org.opentenancy.documents.PictureGroupRepository.Group;
import org.opentenancy.documents.PortalDocuments.SharedContent;
import org.jooq.Condition;
import org.jooq.impl.DSL;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Picture groups in the owner portal (requirement 095, decisions 270 and 281): groups shown to owners, of the
 * properties and units the portal user currently owns. A group of a property is seen by the owners of the property
 * and of all its units, a group of a unit by the owners of the unit and of the whole property. Tenants see none.
 */
@Component
@Transactional(readOnly = true)
public class PortalPictureGroups {

    private final PictureGroupRepository groups;
    private final DocumentService documents;

    PortalPictureGroups(PictureGroupRepository groups, DocumentService documents) {
        this.groups = groups;
        this.documents = documents;
    }

    /** A current ownership: the whole property ({@code unitId} null) or one unit. */
    public record Owned(long propertyId, Long unitId) {
    }

    public record PortalGroupPicture(long documentId, String caption, String phase) {

        @Override
        public String toString() {
            return "PortalGroupPicture[id=" + documentId + ", redacted]";
        }
    }

    public record PortalGroup(long id, long propertyId, String propertyName, Long unitId, String unitName,
            String title, LocalDate dateFrom, LocalDate dateTo, String description,
            List<PortalGroupPicture> pictures) {

        @Override
        public String toString() {
            return "PortalGroup[id=" + id + ", redacted]";
        }
    }

    public List<PortalGroup> visibleTo(List<Owned> owned) {
        if (owned.isEmpty()) {
            return List.of();
        }
        return groups.portalVisible(condition(owned)).stream().map(this::toPortal).toList();
    }

    /** A picture (or its thumbnail) of a group shown to the owner; otherwise not found. */
    public SharedContent picture(long groupId, long documentId, List<Owned> owned) {
        requireVisible(groupId, documentId, owned);
        Content content = documents.content(documentId, false);
        Document d = content.document();
        return new SharedContent(d.fileName(), d.mimeType(), d.sizeBytes(), content.stream());
    }

    public byte[] thumbnail(long groupId, long documentId, List<Owned> owned) {
        requireVisible(groupId, documentId, owned);
        return documents.thumbnail(documentId, false);
    }

    private void requireVisible(long groupId, long documentId, List<Owned> owned) {
        boolean visible = !owned.isEmpty() && groups.portalVisible(condition(owned).and(PICTURE_GROUP.ID.eq(groupId)))
                .stream().findAny().isPresent();
        if (!visible || !groups.pictureInGroup(groupId, documentId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }

    private static Condition condition(List<Owned> owned) {
        List<Condition> conditions = new ArrayList<>();
        for (Owned o : owned) {
            Condition c = PICTURE_GROUP.PROPERTY_ID.eq(o.propertyId());
            if (o.unitId() != null) {
                c = c.and(PICTURE_GROUP.UNIT_ID.isNull().or(PICTURE_GROUP.UNIT_ID.eq(o.unitId())));
            }
            conditions.add(c);
        }
        return DSL.or(conditions);
    }

    private PortalGroup toPortal(Group g) {
        var d = g.data();
        return new PortalGroup(g.id(), g.propertyId(), g.propertyName(), g.unitId(), g.unitName(), d.title(),
                d.dateFrom(), d.dateTo(), d.description(), groups.pictures(g.id()).stream()
                        .map(p -> new PortalGroupPicture(p.documentId(), p.caption(), p.phase())).toList());
    }
}
