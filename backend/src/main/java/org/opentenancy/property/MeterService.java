package org.opentenancy.property;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.opentenancy.documents.DocumentArchive;
import org.opentenancy.documents.DocumentCategory;
import org.opentenancy.property.MeterRepository.MeterData;
import org.opentenancy.property.MeterRepository.MeterView;
import org.opentenancy.property.MeterRepository.ReadingData;
import org.opentenancy.property.MeterRepository.ReadingView;
import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.ProblemCodes;
import org.springframework.core.io.InputStreamSource;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Meters of buildings and units and their readings (requirement 013). */
@Service
@Transactional
class MeterService {

    private final MeterRepository meters;
    private final DocumentArchive documents;

    MeterService(MeterRepository meters, DocumentArchive documents) {
        this.meters = meters;
        this.documents = documents;
    }

    /** Replacement of a meter: final reading of the old one, the new one with its start reading. */
    record Replacement(LocalDate date, BigDecimal finalValue, String officialId, BigDecimal startValue,
            LocalDate calibratedUntil) {
    }

    /** Move-in or move-out readings of the meters of a lease. */
    record LeaseReadings(LocalDate readingDate, ReadingReason reason, String reader, Map<Long, BigDecimal> values) {

        @Override
        public String toString() {
            return "LeaseReadings[readingDate=" + readingDate + ", reason=" + reason + ", redacted]";
        }
    }

    // Meters

    @Transactional(readOnly = true)
    List<MeterView> list(long propertyId) {
        meters.propertyArchived(propertyId).orElseThrow(MeterService::notFound);
        return meters.meters(propertyId);
    }

    MeterView create(long propertyId, MeterData data) {
        requireChangeable(propertyId);
        validatePlace(propertyId, data);
        return meters.find(meters.insert(data)).orElseThrow();
    }

    MeterView update(long propertyId, long meterId, int version, MeterData data) {
        requireChangeable(propertyId);
        find(propertyId, meterId);
        validatePlace(propertyId, data);
        if (!meters.update(meterId, version, data)) {
            throw new ConcurrentModificationException();
        }
        return meters.find(meterId).orElseThrow();
    }

    /** Only meters without readings can be deleted; others are replaced. */
    void delete(long propertyId, long meterId, int version) {
        requireChangeable(propertyId);
        find(propertyId, meterId);
        if (!meters.readings(meterId).isEmpty() || meters.replacedBySomething(meterId)) {
            throw new ConflictException(ProblemCodes.METER_HAS_READINGS,
                    "A meter with readings cannot be deleted. Replace it instead.");
        }
        if (!meters.delete(meterId, version)) {
            throw new ConcurrentModificationException();
        }
    }

    MeterView replace(long propertyId, long meterId, int version, Replacement replacement) {
        requireChangeable(propertyId);
        MeterView old = find(propertyId, meterId);
        if (old.removedDate() != null) {
            throw new ConflictException(ProblemCodes.METER_REMOVED, "The meter has already been replaced.");
        }
        if (old.version() != version) {
            throw new ConcurrentModificationException();
        }
        createReading(old, new ReadingData(replacement.date(), replacement.finalValue(), null,
                ReadingReason.METER_REPLACEMENT, null));
        long newId = meters.insert(new MeterData(old.buildingId(), old.unitId(), replacement.officialId(), old.type(),
                old.measurementUnit(), replacement.date(), replacement.calibratedUntil(), old.readByService()));
        meters.insertReading(newId, new ReadingData(replacement.date(), replacement.startValue(), null,
                ReadingReason.METER_REPLACEMENT, null));
        if (!meters.markReplaced(meterId, version, newId, replacement.date())) {
            throw new ConcurrentModificationException();
        }
        return meters.find(newId).orElseThrow();
    }

    // Readings

    @Transactional(readOnly = true)
    List<ReadingView> readings(long meterId) {
        meters.find(meterId).orElseThrow(MeterService::notFound);
        return meters.readings(meterId);
    }

    /** The plausibility of a value on a day against the readings before it (requirement 220); nothing is stored. */
    @Transactional(readOnly = true)
    ReadingPlausibility.Check checkReading(long meterId, LocalDate date, BigDecimal value) {
        MeterView meter = meters.find(meterId).orElseThrow(MeterService::notFound);
        List<ReadingPlausibility.Reading> stored = meters.readings(meterId).stream()
                .map(r -> new ReadingPlausibility.Reading(r.readingDate(), r.value())).toList();
        return ReadingPlausibility.checkOn(stored, date, value, meter.measurementUnit());
    }

    ReadingView createReading(long meterId, ReadingData data) {
        MeterView meter = meters.find(meterId).orElseThrow(MeterService::notFound);
        requireChangeable(meter.propertyId());
        return createReading(meter, data);
    }

    ReadingView updateReading(long meterId, long readingId, int version, ReadingData data) {
        MeterView meter = meters.find(meterId).orElseThrow(MeterService::notFound);
        requireChangeable(meter.propertyId());
        meters.findReading(meterId, readingId).orElseThrow(MeterService::notFound);
        validateReading(meter, data, readingId);
        try {
            if (!meters.updateReading(readingId, version, data)) {
                throw new ConcurrentModificationException();
            }
        } catch (DuplicateKeyException _) {
            throw new FieldValidationException("readingDate", "Unique");
        }
        return meters.findReading(meterId, readingId).orElseThrow();
    }

    void deleteReading(long meterId, long readingId, int version) {
        MeterView meter = meters.find(meterId).orElseThrow(MeterService::notFound);
        requireChangeable(meter.propertyId());
        meters.findReading(meterId, readingId).orElseThrow(MeterService::notFound);
        if (!meters.deleteReading(readingId, version)) {
            throw new ConcurrentModificationException();
        }
    }

    /** Stores a photo of the meter as picture of the property (of the unit for unit meters) and links it. */
    ReadingView attachPhoto(long meterId, long readingId, String fileName, long size, InputStreamSource content) {
        MeterView meter = meters.find(meterId).orElseThrow(MeterService::notFound);
        requireChangeable(meter.propertyId());
        meters.findReading(meterId, readingId).orElseThrow(MeterService::notFound);
        long documentId = documents.storeForProperty(meter.propertyId(), meter.unitId(), fileName, size, content,
                DocumentCategory.PICTURE);
        meters.setReadingDocument(readingId, documentId);
        return meters.findReading(meterId, readingId).orElseThrow();
    }

    // Leases

    @Transactional(readOnly = true)
    List<MeterView> metersOfLease(long leaseId) {
        requireLease(leaseId);
        return meters.metersOfLease(leaseId);
    }

    /** Records the readings of all given meters of the lease's units on one day (move-in or move-out). */
    List<ReadingView> recordLeaseReadings(long leaseId, LeaseReadings readings) {
        requireLease(leaseId);
        if (readings.reason() != ReadingReason.MOVE_IN && readings.reason() != ReadingReason.MOVE_OUT) {
            throw new FieldValidationException("reason", "MoveInOrOut");
        }
        Map<Long, MeterView> ofLease = meters.metersOfLease(leaseId).stream()
                .collect(Collectors.toMap(MeterView::id, m -> m));
        Set<Long> unknown = readings.values().keySet().stream().filter(id -> !ofLease.containsKey(id))
                .collect(Collectors.toSet());
        if (!unknown.isEmpty()) {
            throw new FieldValidationException("readings", "MeterOfLease");
        }
        return readings.values().entrySet().stream().map(e -> {
            MeterView meter = ofLease.get(e.getKey());
            requireChangeable(meter.propertyId());
            return createReading(meter, new ReadingData(readings.readingDate(), e.getValue(), readings.reader(),
                    readings.reason(), null));
        }).toList();
    }

    /**
     * Why a new reading of the meter on the day would be rejected (requirement 013), as validation code; empty if it
     * would be accepted. For checking handover protocols before completion.
     */
    Optional<String> conflict(MeterView meter, LocalDate date, BigDecimal value) {
        if (meters.readingOn(meter.id(), date)) {
            return Optional.of("Unique");
        }
        try {
            validateReading(meter, new ReadingData(date, value, null, ReadingReason.SPECIAL, "check"), null);
            return Optional.empty();
        } catch (FieldValidationException e) {
            return Optional.of(e.code());
        }
    }

    private ReadingView createReading(MeterView meter, ReadingData data) {
        validateReading(meter, data, null);
        long id;
        try {
            id = meters.insertReading(meter.id(), data);
        } catch (DuplicateKeyException _) {
            throw new FieldValidationException("readingDate", "Unique");
        }
        return meters.findReading(meter.id(), id).orElseThrow();
    }

    /** Within the meter's period of use; values never decrease over time; SPECIAL readings need a comment. */
    private void validateReading(MeterView meter, ReadingData data, Long readingId) {
        LocalDate date = data.readingDate();
        boolean beforeInstallation = meter.installationDate() != null && date.isBefore(meter.installationDate());
        boolean afterRemoval = meter.removedDate() != null && date.isAfter(meter.removedDate());
        if (beforeInstallation || afterRemoval) {
            throw new FieldValidationException("readingDate", "WithinMeterPeriod");
        }
        boolean belowPrevious = meters.valueBefore(meter.id(), date, readingId)
                .filter(previous -> data.value().compareTo(previous) < 0).isPresent();
        boolean aboveNext = meters.valueAfter(meter.id(), date, readingId)
                .filter(next -> data.value().compareTo(next) > 0).isPresent();
        if (belowPrevious || aboveNext) {
            throw new FieldValidationException("value", "MonotonicReading");
        }
        if (data.estimated() && data.estimateReason() == null) {
            throw new FieldValidationException("estimateReason", "NotBlank");
        }
        if (data.reason() == ReadingReason.SPECIAL && data.comment() == null) {
            throw new FieldValidationException("comment", "NotBlank");
        }
    }

    private void validatePlace(long propertyId, MeterData data) {
        if ((data.buildingId() == null) == (data.unitId() == null)) {
            throw new FieldValidationException("unitId", "OnePlace");
        }
        if (data.buildingId() != null && !meters.buildingOfProperty(data.buildingId(), propertyId)) {
            throw new FieldValidationException("buildingId", "UnitOfProperty");
        }
        if (data.unitId() != null && !meters.unitOfProperty(data.unitId(), propertyId)) {
            throw new FieldValidationException("unitId", "UnitOfProperty");
        }
    }

    private MeterView find(long propertyId, long meterId) {
        return meters.find(meterId).filter(m -> m.propertyId() == propertyId).orElseThrow(MeterService::notFound);
    }

    private void requireLease(long leaseId) {
        if (!meters.leaseExists(leaseId)) {
            throw notFound();
        }
    }

    private void requireChangeable(long propertyId) {
        if (meters.propertyArchived(propertyId).orElseThrow(MeterService::notFound)) {
            throw new ConflictException(ProblemCodes.PROPERTY_ARCHIVED, "Archived properties are read-only.");
        }
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
