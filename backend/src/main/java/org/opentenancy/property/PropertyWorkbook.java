package org.opentenancy.property;

import static org.opentenancy.jooq.Tables.BUILDING;
import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.opentenancy.jooq.Tables.UNIT;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import org.opentenancy.property.MeterRepository.MeterData;
import org.opentenancy.property.MeterRepository.ReadingData;
import org.opentenancy.property.PropertyImportService.Check;
import org.opentenancy.property.PropertyImportService.CheckedRow;
import org.opentenancy.property.PropertyImportService.Result;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.time.BusinessDays;
import org.jooq.DSLContext;
import org.springframework.stereotype.Component;

/**
 * The property module's part of the property workbook (requirement 156): the units sheet through the property import
 * (requirement 096) with the columns of its template, and the owners and meters of a property.
 */
@Component
public class PropertyWorkbook {

    /** The result of the units sheet: what was created and the rows with problems. */
    public record Units(int properties, int buildings, int units, int existing, List<UnitProblem> problems) {
    }

    /** A row of the units sheet that cannot be imported, with its field and code. */
    public record UnitProblem(int row, String field, String code) {
    }

    private final PropertyImportService imports;
    private final OwnershipService ownerships;
    private final MeterService meters;
    private final DSLContext dsl;

    PropertyWorkbook(PropertyImportService imports, OwnershipService ownerships, MeterService meters,
            DSLContext dsl) {
        this.imports = imports;
        this.ownerships = ownerships;
        this.meters = meters;
        this.dsl = dsl;
    }

    /** Imports the first sheet (the units) with the columns found by their titles. */
    public Units importUnits(byte[] workbook) {
        Map<PropertyImportField, Integer> mapping = new EnumMap<>(imports.columns(workbook).proposal());
        Check check = imports.check(workbook, mapping);
        List<UnitProblem> problems = check.rows().stream().filter(r -> !r.errors().isEmpty())
                .flatMap((CheckedRow r) -> r.errors().stream()
                        .map(e -> new UnitProblem(r.row(), e.field().header(Locale.ENGLISH), e.code())))
                .toList();
        Result result = imports.importProperties(workbook, mapping);
        return new Units(result.properties(), result.buildings(), result.units(), check.existing(), problems);
    }

    /** The units sheet of the template: the columns of the property import and two example units. */
    public static org.opentenancy.shared.importing.ImportTable unitTemplate(Locale locale, boolean german) {
        List<String> headers = java.util.Arrays.stream(PropertyImportField.values()).map(f -> f.header(locale))
                .toList();
        return new org.opentenancy.shared.importing.ImportTable(headers, List.of(
                example(german, "WE 01", german ? "Wohnung" : "Apartment", "72,5"),
                example(german, "WE 02", german ? "Wohnung" : "Apartment", "64")));
    }

    private static List<String> example(boolean german, String unit, String type, String area) {
        Map<PropertyImportField, String> values = new EnumMap<>(PropertyImportField.class);
        values.put(PropertyImportField.PROPERTY_NAME, german ? "Musterhaus" : "Sample house");
        values.put(PropertyImportField.STREET, german ? "Musterstraße" : "Sample street");
        values.put(PropertyImportField.HOUSE_NUMBER, "1");
        values.put(PropertyImportField.ZIP_CODE, "10115");
        values.put(PropertyImportField.CITY, "Berlin");
        values.put(PropertyImportField.UNIT_NAME, unit);
        values.put(PropertyImportField.UNIT_TYPE, type);
        values.put(PropertyImportField.AREA, german ? area : area.replace(',', '.'));
        return java.util.Arrays.stream(PropertyImportField.values()).map(f -> values.getOrDefault(f, "")).toList();
    }

    public Optional<Long> propertyId(String name) {
        return dsl.select(PROPERTY.ID).from(PROPERTY).where(PROPERTY.NAME.equalIgnoreCase(trim(name)))
                .orderBy(PROPERTY.ID).limit(1).fetchOptional(PROPERTY.ID);
    }

    public Optional<Long> unitId(long propertyId, String name) {
        return dsl.select(UNIT.ID).from(UNIT).join(BUILDING).on(BUILDING.ID.eq(UNIT.BUILDING_ID))
                .where(BUILDING.PROPERTY_ID.eq(propertyId), UNIT.NAME.equalIgnoreCase(trim(name)))
                .orderBy(UNIT.ID).limit(1).fetchOptional(UNIT.ID);
    }

    /** An ownership of the whole property ({@code unitId} null) or of a unit; the share as "1/2", default 1/1. */
    public long ownership(long propertyId, Long unitId, long contactId, String share, LocalDate validFrom) {
        int[] fraction = fraction(share);
        return ownerships.create(propertyId, new OwnershipData(unitId, contactId, fraction[0], fraction[1],
                validFrom, null)).id();
    }

    /** A meter of a unit, or of the property's first building; with its last reading when given. */
    public long meter(long propertyId, Long unitId, String number, String type, BigDecimal reading,
            LocalDate readingDate) {
        MeterType meterType = meterType(type);
        Long buildingId = unitId != null ? null : dsl.select(BUILDING.ID).from(BUILDING)
                .where(BUILDING.PROPERTY_ID.eq(propertyId)).orderBy(BUILDING.ID).limit(1).fetchOne(BUILDING.ID);
        MeterRepository.MeterView meter = meters.create(propertyId, new MeterData(buildingId, unitId, trim(number),
                meterType, unitOf(meterType), null, null, false));
        if (reading != null) {
            meters.createReading(meter.id(), new ReadingData(readingDate != null ? readingDate : BusinessDays.today(),
                    reading, null, ReadingReason.REGULAR, null));
        }
        return meter.id();
    }

    /** Meter types in German or English, as in the selection of the form. */
    static MeterType meterType(String value) {
        String v = value == null ? "" : value.strip().toLowerCase(Locale.ROOT).replaceAll("[\\s_-]", "");
        return switch (v) {
            case "wasser", "water" -> MeterType.WATER;
            case "kaltwasser", "coldwater" -> MeterType.COLD_WATER;
            case "warmwasser", "hotwater" -> MeterType.HOT_WATER;
            case "strom", "electricity" -> MeterType.ELECTRICITY;
            case "gas" -> MeterType.GAS;
            case "wärme", "waerme", "heizung", "wärmemengenzähler", "heating", "heat" -> MeterType.HEATING;
            case "heizkostenverteiler", "hkv", "heatcostallocator" -> MeterType.HEAT_COST_ALLOCATOR;
            default -> throw new FieldValidationException("type", "MeterType");
        };
    }

    private static MeasurementUnit unitOf(MeterType type) {
        return switch (type) {
            case WATER, COLD_WATER, HOT_WATER, GAS -> MeasurementUnit.M3;
            case ELECTRICITY, HEATING -> MeasurementUnit.KWH;
            case HEAT_COST_ALLOCATOR -> MeasurementUnit.UNITS;
        };
    }

    static int[] fraction(String share) {
        String value = share == null ? "" : share.strip();
        if (value.isEmpty()) {
            return new int[] {1, 1};
        }
        String[] parts = value.split("/", 2);
        try {
            return parts.length == 2 ? new int[] {Integer.parseInt(parts[0].strip()), Integer.parseInt(
                    parts[1].strip())} : new int[] {Integer.parseInt(value), 1};
        } catch (NumberFormatException _) {
            throw new FieldValidationException("share", "Share");
        }
    }

    private static String trim(String value) {
        return value == null ? "" : value.strip();
    }
}
