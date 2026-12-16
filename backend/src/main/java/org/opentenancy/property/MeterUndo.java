package org.opentenancy.property;

import org.opentenancy.property.MeterRepository.MeterData;
import org.opentenancy.property.MeterRepository.MeterView;
import org.opentenancy.shared.audit.UndoTarget;
import org.opentenancy.shared.audit.UndoValues;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Undo of a change of a meter's data (requirement 132), through {@link MeterService#update}. Readings, replacement
 * and removal are not set back.
 */
@Component
class MeterUndo implements UndoTarget {

    private static final Set<String> COLUMNS = Set.of("building_id", "unit_id", "official_id", "type",
            "measurement_unit", "installation_date", "calibrated_until", "read_by_service");

    private final MeterService service;
    private final MeterRepository meters;

    MeterUndo(MeterService service, MeterRepository meters) {
        this.service = service;
        this.meters = meters;
    }

    @Override
    public String table() {
        return "meter";
    }

    @Override
    public Set<String> columns() {
        return COLUMNS;
    }

    @Override
    public void undo(long recordId, UndoValues v) {
        MeterView m = meters.find(recordId).orElseThrow(PropertyAccess::notFound);
        MeterData data = new MeterData(v.id("building_id", m.buildingId()), v.id("unit_id", m.unitId()),
                v.text("official_id", m.officialId()), v.enumValue("type", MeterType.class, m.type()),
                v.enumValue("measurement_unit", MeasurementUnit.class, m.measurementUnit()),
                v.date("installation_date", m.installationDate()), v.date("calibrated_until", m.calibratedUntil()),
                v.bool("read_by_service", m.readByService()));
        service.update(m.propertyId(), recordId, m.version(), data);
    }
}
