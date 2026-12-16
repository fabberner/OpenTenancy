package org.opentenancy.property;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Consumption of the meters of a unit for other modules, e.g. the utility statement (requirement 015): all meters of
 * the type in the unit, replaced ones included, interpolated by days where readings are missing (decision 39).
 */
@Component
public class MeterConsumptionQuery {

    private final MeterRepository meters;

    MeterConsumptionQuery(MeterRepository meters) {
        this.meters = meters;
    }

    @Transactional(readOnly = true)
    public Consumption.Result consumption(long unitId, MeterType type, LocalDate from, LocalDate to) {
        return Consumption.ofMeters(meters.consumptionData(unitId, type), from, to);
    }

    /** Consumption of one meter, e.g. the heat meter of the hot water preparation of a building (requirement 028). */
    @Transactional(readOnly = true)
    public Consumption.Result consumptionOfMeter(long meterId, LocalDate from, LocalDate to) {
        return Consumption.ofMeters(meters.consumptionDataOfMeter(meterId), from, to);
    }

    /**
     * A meter in the units of a lease with the readings at the start and the end of a period and the consumption in
     * it (the statement letter, requirement 075); values are null without readings.
     */
    public record MeterPeriod(String place, MeterType type, BigDecimal start, BigDecimal end, BigDecimal consumption,
            boolean estimated) {
    }

    /** The meters of the types in use in the units of the lease, with their period values. */
    @Transactional(readOnly = true)
    public List<MeterPeriod> ofLease(long leaseId, Set<MeterType> types, LocalDate from, LocalDate to) {
        List<MeterPeriod> result = new ArrayList<>();
        for (MeterRepository.MeterView meter : meters.metersOfLease(leaseId)) {
            if (!types.contains(meter.type())) {
                continue;
            }
            List<Consumption.MeterReadings> data = meters.consumptionDataOfMeter(meter.id());
            List<Consumption.Reading> readings = data.stream().flatMap(d -> d.readings().stream())
                    .sorted(Comparator.comparing(Consumption.Reading::date)).toList();
            Consumption.Result consumption = Consumption.ofMeters(data, from, to);
            result.add(new MeterPeriod(meter.place(), meter.type(), lastUntil(readings, from, true),
                    lastUntil(readings, to, false), consumption.value(), consumption.estimated()));
        }
        return result;
    }

    /** The last reading on or before the day; at the start the first reading after it if there is none before. */
    private static BigDecimal lastUntil(List<Consumption.Reading> readings, LocalDate day, boolean start) {
        BigDecimal value = readings.stream().filter(r -> !r.date().isAfter(day)).reduce((a, b) -> b)
                .map(Consumption.Reading::value).orElse(null);
        if (value == null && start) {
            value = readings.stream().findFirst().map(Consumption.Reading::value).orElse(null);
        }
        return value;
    }

    /** Whether the unit has meters of the type (with or without readings). */
    @Transactional(readOnly = true)
    public boolean hasMeter(long unitId, MeterType type) {
        return !meters.consumptionData(unitId, type).isEmpty();
    }

    /**
     * Whether readings of the unit's meters of the type from the day before {@code from} to {@code to} were estimated
     * by hand for a failed device (§ 9a HeizkostenV, requirement 028).
     */
    @Transactional(readOnly = true)
    public boolean estimated(long unitId, MeterType type, LocalDate from, LocalDate to) {
        return meters.estimatedReadings(unitId, type, from.minusDays(1), to);
    }
}
