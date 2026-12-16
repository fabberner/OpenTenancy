package org.opentenancy.tenancy;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.LongFunction;

import org.opentenancy.documents.DocumentArchive.Attachment;
import org.opentenancy.shared.address.Address;
import org.opentenancy.shared.language.DocumentLanguage;
import org.opentenancy.shared.pdf.Thumbnails;
import org.opentenancy.templates.DocumentTemplates;
import org.opentenancy.templates.DocumentType;
import org.opentenancy.templates.LetterFrames;
import org.opentenancy.tenancy.HandoverProtocol.Condition;
import org.opentenancy.tenancy.HandoverProtocol.HandoverKey;
import org.opentenancy.tenancy.HandoverProtocol.Item;
import org.opentenancy.tenancy.HandoverProtocol.Kind;
import org.opentenancy.tenancy.HandoverProtocol.MeterEntry;
import org.opentenancy.tenancy.HandoverProtocol.Participant;
import org.opentenancy.tenancy.HandoverProtocol.Room;
import org.opentenancy.tenancy.HandoverRepository.Place;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Component;

/**
 * The PDF of a completed handover protocol (requirement 020): rooms with photos as thumbnails, meter readings, keys
 * and the signatures. Images are embedded; nothing is loaded from outside (ADR-005).
 */
@Component
class HandoverPdf {

    /** Width of the embedded photo thumbnails in pixels. */
    static final int THUMBNAIL_WIDTH = 480;
    private static final Map<String, String> UNITS = Map.of("M3", "m³", "KWH", "kWh");

    private static final List<String> TEXT_KEYS = List.of("date", "lease", "place", "units", "landlord",
            "participants", "rooms", "area", "condition", "note", "meters", "meter", "type", "meterPlace", "reading",
            "keys", "count", "noKeys", "forwarding", "remarks", "signatures", "signedOnPaper");

    private final DocumentTemplates templates;
    private final LetterFrames frames;
    private final MessageSource messages;

    HandoverPdf(DocumentTemplates templates, LetterFrames frames, MessageSource messages) {
        this.templates = templates;
        this.frames = frames;
        this.messages = messages;
    }

    byte[] render(HandoverProtocol protocol, Place place, String organization, LongFunction<Attachment> photos) {
        return templates.render(DocumentType.HANDOVER_PROTOCOL, variables(protocol, place, organization, photos),
                DocumentLanguage.locale(),
                frames.document(List.of(), DocumentLanguage.locale()));
    }

    String html(HandoverProtocol protocol, Place place, String organization, LongFunction<Attachment> photos) {
        return templates.html(DocumentType.HANDOVER_PROTOCOL, variables(protocol, place, organization, photos),
                DocumentLanguage.locale());
    }

    private Map<String, Object> variables(HandoverProtocol p, Place place, String organization,
            LongFunction<Attachment> photos) {
        Map<String, Object> v = new HashMap<>();
        v.put("title", text("title." + p.kind().name()));
        Map<String, String> texts = new HashMap<>();
        TEXT_KEYS.forEach(key -> texts.put(key, text("text." + key)));
        // "text.keys" names the keys of the map in a template, not the heading (found by requirement 217, L38).
        texts.put("keysTitle", text("text.keys"));
        v.put("text", texts);
        v.put("date", DocumentLanguage.format().dates().format(p.date()));
        v.put("reference", p.leaseReference() == null ? "–" : p.leaseReference());
        v.put("place", place.propertyName() + ", " + place.street() + " " + place.houseNumber() + ", "
                + place.zipCode() + " " + place.city());
        v.put("units", String.join(", ", place.units()));
        v.put("organization", organization);
        List<Map<String, Object>> participants = new ArrayList<>();
        for (Participant participant : p.participants()) {
            Map<String, Object> row = new HashMap<>();
            row.put("name", participant.name());
            row.put("role", text("role." + participant.role().name()));
            row.put("signature", participant.signature() == null ? null
                    : "data:image/png;base64," + Base64.getEncoder().encodeToString(participant.signature()));
            participants.add(row);
        }
        v.put("participants", participants);
        List<Map<String, Object>> rooms = new ArrayList<>();
        for (Room room : p.rooms()) {
            List<Map<String, Object>> items = new ArrayList<>();
            for (Item item : room.items()) {
                Map<String, Object> row = new HashMap<>();
                row.put("name", item.name());
                row.put("condition", text("condition." + item.condition().name()));
                row.put("defect", item.condition() == Condition.DEFECT);
                row.put("note", item.note());
                row.put("photos", item.photoIds().stream().map(id -> thumbnail(photos.apply(id)))
                        .filter(Objects::nonNull).toList());
                items.add(row);
            }
            rooms.add(Map.of("name", room.name(), "items", items));
        }
        v.put("rooms", rooms);
        List<Map<String, Object>> meters = new ArrayList<>();
        for (MeterEntry meter : p.meters()) {
            Map<String, Object> row = new HashMap<>();
            row.put("officialId", meter.officialId());
            row.put("type", messages.getMessage("handover.meter." + meter.type(), null, meter.type(),
                    DocumentLanguage.locale()));
            row.put("place", meter.place());
            row.put("value", meter.value() != null
                    ? number(meter.value()) + " " + unit(meter.measurementUnit())
                    : text("notReadable", meter.notReadableNote()));
            meters.add(row);
        }
        v.put("meters", meters);
        List<Map<String, Object>> keys = new ArrayList<>();
        for (HandoverKey key : p.keys()) {
            Map<String, Object> row = new HashMap<>();
            row.put("type", text("key." + key.type().name()));
            row.put("count", String.valueOf(key.count()));
            row.put("note", key.note());
            keys.add(row);
        }
        v.put("keys", keys);
        Address a = p.forwardingAddress();
        v.put("forwarding", a == null ? null : a.street() + " " + a.houseNumber()
                + (a.addressSupplement() == null ? "" : ", " + a.addressSupplement()) + ", " + a.zipCode() + " "
                + a.city() + (Address.GERMANY.equals(a.countryCode()) ? "" : ", " + a.countryCode()));
        v.put("remarks", p.remarks());
        v.put("signedOnPaper", p.signedOnPaper());
        return v;
    }

    static String date(java.time.LocalDate date) {
        return DocumentLanguage.format().dates().format(date);
    }

    /** A JPEG thumbnail as data URI; null for files that are no readable image. */
    static String thumbnail(Attachment photo) {
        return photo == null ? null : Thumbnails.dataUri(photo.content(), photo.mimeType(), THUMBNAIL_WIDTH);
    }

    /** The title of a protocol kind, also for documents and emails. */
    String documentTitle(Kind kind) {
        return text("documentTitle." + kind.name());
    }

    /** The accompanying text of the protocol email. */
    String emailText(Kind kind, java.time.LocalDate date) {
        return text("email.text", documentTitle(kind), date(date));
    }

    private String text(String key, Object... args) {
        return messages.getMessage("handover." + key, args, DocumentLanguage.locale());
    }

    private String unit(String measurementUnit) {
        return "UNITS".equals(measurementUnit) ? text("unit.UNITS") : UNITS.getOrDefault(measurementUnit, "");
    }

    private static String number(BigDecimal value) {
        NumberFormat format = NumberFormat.getNumberInstance(DocumentLanguage.locale());
        format.setMaximumFractionDigits(3);
        return format.format(value);
    }
}
