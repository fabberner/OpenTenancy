package org.opentenancy.property;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.opentenancy.property.MeterRepository.MeterView;
import org.opentenancy.property.MeterRepository.ReadingView;
import org.opentenancy.property.MeterService.LeaseReadings;
import org.springframework.stereotype.Component;

/**
 * The meters of a lease's units and their move-in and move-out readings, for handover protocols (requirement 020).
 * Readings follow the rules of requirement 013.
 */
@Component
public class LeaseMeterReadings {

    private final MeterService meters;
    private final MeterRepository repository;

    LeaseMeterReadings(MeterService meters, MeterRepository repository) {
        this.meters = meters;
        this.repository = repository;
    }

    /** A meter of the lease with its last reading. */
    public record LeaseMeter(long meterId, String officialId, String type, String measurementUnit, String place,
            LocalDate lastReadingDate, BigDecimal lastReadingValue) {
    }

    /** Meters in use in the lease's units. */
    public List<LeaseMeter> meters(long leaseId) {
        return repository.metersOfLease(leaseId).stream()
                .map(m -> new LeaseMeter(m.id(), m.officialId(), m.type().name(), m.measurementUnit().name(),
                        m.place(), m.lastReadingDate(), m.lastReadingValue()))
                .toList();
    }

    /** Per meter the validation code a reading would be rejected with (e.g. MonotonicReading). */
    public Map<Long, String> conflicts(long leaseId, LocalDate date, Map<Long, BigDecimal> values) {
        Map<Long, String> conflicts = new LinkedHashMap<>();
        for (MeterView meter : repository.metersOfLease(leaseId)) {
            BigDecimal value = values.get(meter.id());
            if (value != null) {
                Optional<String> conflict = meters.conflict(meter, date, value);
                conflict.ifPresent(code -> conflicts.put(meter.id(), code));
            }
        }
        return conflicts;
    }

    /** Records the readings as MOVE_IN or MOVE_OUT readings; returns the reading ID per meter. */
    public Map<Long, Long> record(long leaseId, LocalDate date, boolean moveIn, String reader,
            Map<Long, BigDecimal> values) {
        Map<Long, Long> ids = new LinkedHashMap<>();
        if (values.isEmpty()) {
            return ids;
        }
        List<ReadingView> readings = meters.recordLeaseReadings(leaseId, new LeaseReadings(date,
                moveIn ? ReadingReason.MOVE_IN : ReadingReason.MOVE_OUT, reader, values));
        readings.forEach(r -> ids.put(r.meterId(), r.id()));
        return ids;
    }
}
