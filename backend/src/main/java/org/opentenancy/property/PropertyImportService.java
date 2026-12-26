package org.opentenancy.property;

import static org.opentenancy.jooq.Tables.BUILDING;
import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.opentenancy.jooq.Tables.UNIT;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import org.opentenancy.property.PropertyApi.BuildingRequest;
import org.opentenancy.property.PropertyApi.PropertyRequest;
import org.opentenancy.property.PropertyImportField.Level;
import org.opentenancy.property.UnitApi.UnitRequest;
import org.opentenancy.shared.address.Address;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.importing.ImportTable;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import org.jooq.DSLContext;
import org.opentenancy.shared.text.Decimals;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Import of properties, buildings and units from one CSV or Excel file, one row per unit (requirement 096,
 * decisions 271, 282-284). Existing properties (same name, or same street, house number and postcode), buildings
 * (same name in the property) and units (same name in the building) are never changed; new buildings and units are
 * added to existing properties. The rows are checked with the validation of the forms; the import is one
 * transaction. The file is not stored, and nothing of it is logged.
 */
@Service
@Transactional
class PropertyImportService {

    private static final LocalDate EXCEL_EPOCH = LocalDate.of(1899, 12, 30);
    private static final List<DateTimeFormatter> DATE_FORMATS = List.of(DateTimeFormatter.ISO_LOCAL_DATE,
            DateTimeFormatter.ofPattern("d.M.uuuu"), DateTimeFormatter.ofPattern("d/M/uuuu"));
    private static final Set<String> YES = Set.of("yes", "ja", "x", "1", "true", "wahr", "y", "j");
    private static final Set<String> NO = Set.of("no", "nein", "0", "false", "falsch", "n");
    /** Unit types also as German or English text. */
    private static final Map<String, UnitType> TYPES = Map.ofEntries(
            Map.entry("wohnung", UnitType.APARTMENT), Map.entry("apartment", UnitType.APARTMENT),
            Map.entry("flat", UnitType.APARTMENT), Map.entry("gewerbe", UnitType.COMMERCIAL),
            Map.entry("gewerbeeinheit", UnitType.COMMERCIAL), Map.entry("commercial", UnitType.COMMERCIAL),
            Map.entry("laden", UnitType.COMMERCIAL), Map.entry("büro", UnitType.COMMERCIAL),
            Map.entry("stellplatz", UnitType.PARKING_SPACE), Map.entry("parkingspace", UnitType.PARKING_SPACE),
            Map.entry("parkplatz", UnitType.PARKING_SPACE), Map.entry("garage", UnitType.GARAGE),
            Map.entry("keller", UnitType.CELLAR), Map.entry("cellar", UnitType.CELLAR),
            Map.entry("sonstiges", UnitType.OTHER), Map.entry("other", UnitType.OTHER));

    private final PropertyService properties;
    private final BuildingRepository buildings;
    private final UnitService units;
    private final Validator validator;
    private final DSLContext dsl;

    PropertyImportService(PropertyService properties, BuildingRepository buildings, UnitService units,
            Validator validator, DSLContext dsl) {
        this.properties = properties;
        this.buildings = buildings;
        this.units = units;
        this.validator = validator;
        this.dsl = dsl;
    }

    @Schema(name = "PropertyImportColumns")
    record Columns(
            @Schema(requiredMode = RequiredMode.REQUIRED) List<String> headers,
            @Schema(requiredMode = RequiredMode.REQUIRED) Map<PropertyImportField, Integer> proposal,
            @Schema(requiredMode = RequiredMode.REQUIRED) int rowCount) {
    }

    @Schema(name = "PropertyImportRowStatus")
    enum RowStatus {
        NEW,
        EXISTING,
        INVALID
    }

    /** A problem of a row: the column and the code of the rule; {@code row} names the row it differs from. */
    @Schema(name = "PropertyImportRowError")
    record RowError(
            @Schema(requiredMode = RequiredMode.REQUIRED) PropertyImportField field,
            @Schema(requiredMode = RequiredMode.REQUIRED) String code,
            Integer row) {
    }

    /**
     * One row: its number in the file (the header is row 1), property, building and unit, the status, and what
     * the import creates for it. The values are returned for invalid rows only, for the download of the errors.
     */
    @Schema(name = "PropertyImportRow")
    record CheckedRow(
            @Schema(requiredMode = RequiredMode.REQUIRED) int row,
            String property,
            String building,
            String unit,
            @Schema(requiredMode = RequiredMode.REQUIRED) RowStatus status,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean newProperty,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean newBuilding,
            @Schema(description = "The existing property is archived") boolean archived,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<RowError> errors,
            List<String> values) {
    }

    @Schema(name = "PropertyImportCheck")
    record Check(
            @Schema(requiredMode = RequiredMode.REQUIRED) int newProperties,
            @Schema(requiredMode = RequiredMode.REQUIRED) int newBuildings,
            @Schema(requiredMode = RequiredMode.REQUIRED) int newUnits,
            @Schema(requiredMode = RequiredMode.REQUIRED) int existing,
            @Schema(requiredMode = RequiredMode.REQUIRED) int invalid,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<CheckedRow> rows) {
    }

    @Schema(name = "PropertyImportResult")
    record Result(
            @Schema(requiredMode = RequiredMode.REQUIRED) int properties,
            @Schema(requiredMode = RequiredMode.REQUIRED) int buildings,
            @Schema(requiredMode = RequiredMode.REQUIRED) int units,
            @Schema(requiredMode = RequiredMode.REQUIRED) int skipped,
            @Schema(requiredMode = RequiredMode.REQUIRED) int invalid) {
    }

    @Transactional(readOnly = true)
    Columns columns(byte[] file) {
        ImportTable table = ImportTable.read(file);
        Map<PropertyImportField, Integer> proposal = new EnumMap<>(PropertyImportField.class);
        for (int i = 0; i < table.headers().size(); i++) {
            for (PropertyImportField field : PropertyImportField.values()) {
                if (!proposal.containsKey(field) && field.matches(table.headers().get(i))) {
                    proposal.put(field, i);
                    break;
                }
            }
        }
        return new Columns(table.headers(), proposal, table.rows().size());
    }

    @Transactional(readOnly = true)
    Check check(byte[] file, Map<PropertyImportField, Integer> mapping) {
        Plan plan = plan(ImportTable.read(file), mapping);
        return plan.check();
    }

    /** Creates what the check shows as new, in one transaction; invalid rows are left out. */
    Result importProperties(byte[] file, Map<PropertyImportField, Integer> mapping) {
        Plan plan = plan(ImportTable.read(file), mapping);
        Map<String, Long> propertyIds = new HashMap<>();
        Map<String, Long> buildingIds = new HashMap<>();
        int createdProperties = 0;
        int createdBuildings = 0;
        int createdUnits = 0;
        for (Analyzed row : plan.rows()) {
            if (row.checked().status() != RowStatus.NEW) {
                continue;
            }
            Long propertyId = row.propertyId() != null ? row.propertyId() : propertyIds.get(row.propertyKey());
            if (propertyId == null) {
                PropertyRequest p = row.property();
                long id = properties.create(p.name(), p.address(), p.description(), p.cappingLimit(), null)
                        .property().id();
                propertyIds.put(row.propertyKey(), id);
                propertyId = id;
                createdProperties++;
                // The first building is created with the property; it takes the first building of the file.
                long first = buildings.findByProperty(id).getFirst().id();
                buildings.update(id, first, 0, row.building().toData());
                buildingIds.put(row.buildingKey(), first);
            }
            Long buildingId = row.buildingId() != null ? row.buildingId() : buildingIds.get(row.buildingKey());
            if (buildingId == null) {
                buildingId = properties.createBuilding(propertyId, row.building().toData()).id();
                buildingIds.put(row.buildingKey(), buildingId);
                createdBuildings++;
            }
            UnitRequest u = row.unit();
            units.create(propertyId, new UnitRequest(u.type(), u.name(), buildingId, u.floor(), u.areaSqm(),
                    u.numberOfRooms(), u.numberOfBathrooms(), u.numberOfBalconies(), u.numberOfFloors(),
                    u.hasGarden(), u.hasKitchenRoom(), u.hasBuiltInKitchen(), u.yearOfLastRenovation(),
                    u.subsidizedHousing(), u.subsidyBindingUntil(), u.description(), u.heatedAreaSqm(), null)
                    .toData());
            createdUnits++;
        }
        Check check = plan.check();
        // The first building of a new property is created with it.
        return new Result(createdProperties, createdBuildings + createdProperties, createdUnits, check.existing(),
                check.invalid());
    }

    // Analysis

    private record Existing(long id, String name, String street, String houseNumber, String zipCode,
            boolean archived) {
    }

    private record Analyzed(CheckedRow checked, String propertyKey, Long propertyId, PropertyRequest property,
            String buildingKey, Long buildingId, BuildingRequest building, UnitRequest unit) {
    }

    private record Plan(List<Analyzed> rows) {

        Check check() {
            List<CheckedRow> checked = rows.stream().map(Analyzed::checked).toList();
            Set<String> newProperties = new HashSet<>();
            Set<String> newBuildings = new HashSet<>();
            int newUnits = 0;
            for (Analyzed row : rows) {
                if (row.checked().status() == RowStatus.NEW) {
                    newUnits++;
                    if (row.checked().newProperty()) {
                        newProperties.add(row.propertyKey());
                    }
                    if (row.checked().newBuilding()) {
                        newBuildings.add(row.buildingKey());
                    }
                }
            }
            return new Check(newProperties.size(), newBuildings.size(), newUnits,
                    count(checked, RowStatus.EXISTING), count(checked, RowStatus.INVALID), checked);
        }

        private static int count(List<CheckedRow> rows, RowStatus status) {
            return (int) rows.stream().filter(r -> r.status() == status).count();
        }
    }

    private Plan plan(ImportTable table, Map<PropertyImportField, Integer> mapping) {
        for (PropertyImportField required : PropertyImportField.REQUIRED) {
            if (!mapping.containsKey(required)) {
                throw new FieldValidationException("mapping", "ColumnRequired");
            }
        }
        if (mapping.values().stream().anyMatch(i -> i == null || i < 0 || i >= table.headers().size())) {
            throw new FieldValidationException("mapping", "UnknownColumn");
        }
        List<Existing> existing = existingProperties();
        Map<Long, Map<String, Long>> existingBuildings = new HashMap<>();
        Map<Long, Set<String>> existingUnits = new HashMap<>();
        /** Property key → row number and address of its first row in the file. */
        Map<String, Integer> firstRowOfProperty = new HashMap<>();
        Map<String, String> addressOfProperty = new HashMap<>();
        Map<String, Integer> unitRow = new LinkedHashMap<>();
        List<Analyzed> analyzed = new ArrayList<>();

        for (int i = 0; i < table.rows().size(); i++) {
            int rowNumber = i + 2;
            List<String> values = table.rows().get(i);
            Function<PropertyImportField, String> value = field -> {
                Integer column = mapping.get(field);
                return column == null || column >= values.size() ? null : ImportTable.value(values.get(column));
            };
            List<RowError> errors = new ArrayList<>();

            String propertyName = value.apply(PropertyImportField.PROPERTY_NAME);
            Address address = address(value.apply(PropertyImportField.STREET),
                    value.apply(PropertyImportField.HOUSE_NUMBER), value.apply(PropertyImportField.ZIP_CODE),
                    value.apply(PropertyImportField.CITY),
                    country(value.apply(PropertyImportField.COUNTRY), PropertyImportField.COUNTRY, errors));
            Existing match = match(existing, propertyName, address);
            String propertyKey = match != null ? "id:" + match.id() : "name:" + normalize(propertyName);

            PropertyRequest property = new PropertyRequest(propertyName,
                    address == null ? new Address(null, null, null, null, null, null) : address,
                    value.apply(PropertyImportField.PROPERTY_DESCRIPTION), null, null, null);
            if (match == null) {
                validate(property, Level.PROPERTY, errors);
                String addressKey = address == null ? "" : address.street() + "|" + address.houseNumber() + "|"
                        + address.zipCode() + "|" + address.city();
                Integer first = firstRowOfProperty.putIfAbsent(propertyKey, rowNumber);
                if (first == null) {
                    addressOfProperty.put(propertyKey, addressKey);
                } else if (!addressOfProperty.get(propertyKey).equals(addressKey)) {
                    errors.add(new RowError(PropertyImportField.STREET, "PropertyDiffers", first));
                }
            } else if (propertyName == null) {
                errors.add(new RowError(PropertyImportField.PROPERTY_NAME, "NotBlank", null));
            }

            String buildingName = value.apply(PropertyImportField.BUILDING_NAME);
            if (buildingName == null) {
                buildingName = match != null ? null : propertyName;
            }
            Address buildingAddress = address(value.apply(PropertyImportField.BUILDING_STREET),
                    value.apply(PropertyImportField.BUILDING_HOUSE_NUMBER),
                    value.apply(PropertyImportField.BUILDING_ZIP_CODE),
                    value.apply(PropertyImportField.BUILDING_CITY), address == null ? null : address.countryCode());
            Long buildingId = null;
            if (match != null) {
                Map<String, Long> named = existingBuildings.computeIfAbsent(match.id(), this::buildingsOf);
                if (buildingName == null) {
                    // Without a building column: the only building of the property, otherwise required.
                    if (named.size() == 1) {
                        buildingId = named.values().iterator().next();
                        buildingName = named.keySet().iterator().next();
                    } else {
                        errors.add(new RowError(PropertyImportField.BUILDING_NAME, "NotBlank", null));
                    }
                } else {
                    buildingId = named.get(normalize(buildingName));
                }
            }
            BuildingRequest building = new BuildingRequest(buildingName == null ? "" : buildingName,
                    buildingAddress, integer(value.apply(PropertyImportField.YEAR_OF_CONSTRUCTION),
                            PropertyImportField.YEAR_OF_CONSTRUCTION, errors),
                    yesNo(value.apply(PropertyImportField.HISTORIC_PRESERVATION),
                            PropertyImportField.HISTORIC_PRESERVATION, errors),
                    decimal(value.apply(PropertyImportField.RESIDENTIAL_AREA), PropertyImportField.RESIDENTIAL_AREA,
                            errors),
                    decimal(value.apply(PropertyImportField.COMMERCIAL_AREA), PropertyImportField.COMMERCIAL_AREA,
                            errors),
                    integer(value.apply(PropertyImportField.BUILDING_FLOORS), PropertyImportField.BUILDING_FLOORS,
                            errors),
                    null, null);
            if (buildingId == null && buildingName != null) {
                validate(building, Level.BUILDING, errors);
            }
            String buildingKey = propertyKey + "|" + normalize(buildingName);

            UnitType type = type(value.apply(PropertyImportField.UNIT_TYPE), errors);
            String unitName = value.apply(PropertyImportField.UNIT_NAME);
            UnitRequest unit = new UnitRequest(type, unitName, 1L, value.apply(PropertyImportField.FLOOR),
                    decimal(value.apply(PropertyImportField.AREA), PropertyImportField.AREA, errors),
                    decimal(value.apply(PropertyImportField.ROOMS), PropertyImportField.ROOMS, errors),
                    integer(value.apply(PropertyImportField.BATHROOMS), PropertyImportField.BATHROOMS, errors),
                    integer(value.apply(PropertyImportField.BALCONIES), PropertyImportField.BALCONIES, errors),
                    integer(value.apply(PropertyImportField.UNIT_FLOORS), PropertyImportField.UNIT_FLOORS, errors),
                    yesNo(value.apply(PropertyImportField.GARDEN), PropertyImportField.GARDEN, errors),
                    yesNo(value.apply(PropertyImportField.KITCHEN_ROOM), PropertyImportField.KITCHEN_ROOM, errors),
                    yesNo(value.apply(PropertyImportField.BUILT_IN_KITCHEN), PropertyImportField.BUILT_IN_KITCHEN,
                            errors),
                    integer(value.apply(PropertyImportField.YEAR_OF_LAST_RENOVATION),
                            PropertyImportField.YEAR_OF_LAST_RENOVATION, errors),
                    yesNo(value.apply(PropertyImportField.SUBSIDIZED_HOUSING), PropertyImportField.SUBSIDIZED_HOUSING,
                            errors),
                    date(value.apply(PropertyImportField.SUBSIDY_BINDING_UNTIL),
                            PropertyImportField.SUBSIDY_BINDING_UNTIL, errors),
                    value.apply(PropertyImportField.UNIT_DESCRIPTION),
                    decimal(value.apply(PropertyImportField.HEATED_AREA), PropertyImportField.HEATED_AREA, errors),
                    null);
            if (type != null) {
                validate(unit, Level.UNIT, errors);
            }

            boolean exists = false;
            if (buildingId != null && unitName != null) {
                exists = existingUnits.computeIfAbsent(buildingId, this::unitsOf).contains(normalize(unitName));
            }
            String unitKey = buildingKey + "|" + normalize(unitName);
            if (!exists && unitName != null) {
                Integer earlier = unitRow.putIfAbsent(unitKey, rowNumber);
                if (earlier != null) {
                    errors.add(new RowError(PropertyImportField.UNIT_NAME, "DuplicateUnit", earlier));
                }
            }
            if (!exists && match != null && match.archived() && errors.isEmpty()) {
                errors.add(new RowError(PropertyImportField.PROPERTY_NAME, "PropertyArchived", null));
            }

            RowStatus status = !errors.isEmpty() ? RowStatus.INVALID : exists ? RowStatus.EXISTING : RowStatus.NEW;
            CheckedRow checked = new CheckedRow(rowNumber, propertyName, buildingName, unitName, status,
                    status == RowStatus.NEW && match == null, status == RowStatus.NEW && buildingId == null,
                    match != null && match.archived(), errors, status == RowStatus.INVALID ? values : null);
            analyzed.add(new Analyzed(checked, propertyKey, match == null ? null : match.id(), property, buildingKey,
                    buildingId, building, unit));
        }
        return new Plan(analyzed);
    }

    private <T> void validate(T request, Level level, List<RowError> errors) {
        for (ConstraintViolation<T> violation : validator.validate(request)) {
            PropertyImportField field = field(level, violation.getPropertyPath().toString());
            String code = violation.getConstraintDescriptor().getAnnotation().annotationType().getSimpleName();
            if (field != null && errors.stream().noneMatch(e -> e.field() == field)) {
                errors.add(new RowError(field, code, null));
            }
        }
    }

    /** The column of a validated property path. */
    private static PropertyImportField field(Level level, String path) {
        return switch (level) {
            case PROPERTY -> switch (path) {
                case "name" -> PropertyImportField.PROPERTY_NAME;
                case "address.street" -> PropertyImportField.STREET;
                case "address.houseNumber" -> PropertyImportField.HOUSE_NUMBER;
                case "address.zipCode", "address" -> PropertyImportField.ZIP_CODE;
                case "address.city" -> PropertyImportField.CITY;
                case "address.countryCode" -> PropertyImportField.COUNTRY;
                default -> PropertyImportField.PROPERTY_DESCRIPTION;
            };
            case BUILDING -> switch (path) {
                case "name" -> PropertyImportField.BUILDING_NAME;
                case "address.street" -> PropertyImportField.BUILDING_STREET;
                case "address.houseNumber" -> PropertyImportField.BUILDING_HOUSE_NUMBER;
                case "address.zipCode", "address" -> PropertyImportField.BUILDING_ZIP_CODE;
                case "address.city" -> PropertyImportField.BUILDING_CITY;
                case "yearOfConstruction" -> PropertyImportField.YEAR_OF_CONSTRUCTION;
                case "residentialAreaSqm" -> PropertyImportField.RESIDENTIAL_AREA;
                case "commercialAreaSqm" -> PropertyImportField.COMMERCIAL_AREA;
                case "numberOfFloors" -> PropertyImportField.BUILDING_FLOORS;
                default -> PropertyImportField.BUILDING_NAME;
            };
            case UNIT -> switch (path) {
                case "type" -> PropertyImportField.UNIT_TYPE;
                case "name" -> PropertyImportField.UNIT_NAME;
                case "floor" -> PropertyImportField.FLOOR;
                case "areaSqm" -> PropertyImportField.AREA;
                case "heatedAreaSqm" -> PropertyImportField.HEATED_AREA;
                case "numberOfRooms" -> PropertyImportField.ROOMS;
                case "numberOfBathrooms" -> PropertyImportField.BATHROOMS;
                case "numberOfBalconies" -> PropertyImportField.BALCONIES;
                case "numberOfFloors" -> PropertyImportField.UNIT_FLOORS;
                case "yearOfLastRenovation" -> PropertyImportField.YEAR_OF_LAST_RENOVATION;
                case "subsidyBindingUntil" -> PropertyImportField.SUBSIDY_BINDING_UNTIL;
                case "description" -> PropertyImportField.UNIT_DESCRIPTION;
                default -> PropertyImportField.AREA;
            };
        };
    }

    // Existing data

    private List<Existing> existingProperties() {
        return dsl.select(PROPERTY.ID, PROPERTY.NAME, PROPERTY.STREET, PROPERTY.HOUSE_NUMBER, PROPERTY.ZIP_CODE,
                        PROPERTY.ARCHIVED_AT)
                .from(PROPERTY)
                .fetch(r -> new Existing(r.value1(), r.value2(), r.value3(), r.value4(), r.value5(),
                        r.value6() != null));
    }

    /** Same name, or same street, house number and postcode (decision 284). */
    private static Existing match(List<Existing> existing, String name, Address address) {
        String key = normalize(name);
        for (Existing e : existing) {
            if (!key.isEmpty() && normalize(e.name()).equals(key)) {
                return e;
            }
        }
        if (address == null) {
            return null;
        }
        for (Existing e : existing) {
            if (normalize(e.street()).equals(normalize(address.street()))
                    && normalize(e.houseNumber()).equals(normalize(address.houseNumber()))
                    && normalize(e.zipCode()).equals(normalize(address.zipCode()))) {
                return e;
            }
        }
        return null;
    }

    private Map<String, Long> buildingsOf(long propertyId) {
        Map<String, Long> named = new LinkedHashMap<>();
        dsl.select(BUILDING.ID, BUILDING.NAME).from(BUILDING).where(BUILDING.PROPERTY_ID.eq(propertyId))
                .orderBy(BUILDING.ID).forEach(r -> named.put(normalize(r.value2()), r.value1()));
        return named;
    }

    private Set<String> unitsOf(long buildingId) {
        Set<String> names = new HashSet<>();
        dsl.select(UNIT.NAME).from(UNIT).where(UNIT.BUILDING_ID.eq(buildingId))
                .forEach(r -> names.add(normalize(r.value1())));
        return names;
    }

    // Values

    private static Address address(String street, String houseNumber, String zipCode, String city, String country) {
        if (street == null && houseNumber == null && zipCode == null && city == null) {
            return null;
        }
        return new Address(street, houseNumber, null, zipCode, city, country);
    }

    private static String country(String value, PropertyImportField field, List<RowError> errors) {
        if (value == null) {
            return null;
        }
        String upper = value.toUpperCase(Locale.ROOT);
        if (upper.length() == 2 && Set.of(Locale.getISOCountries()).contains(upper)) {
            return upper;
        }
        String plain = normalize(value);
        for (String code : Locale.getISOCountries()) {
            for (Locale language : List.of(Locale.GERMAN, Locale.ENGLISH)) {
                if (normalize(Locale.of("", code).getDisplayCountry(language)).equals(plain)) {
                    return code;
                }
            }
        }
        errors.add(new RowError(field, "Unknown", null));
        return null;
    }

    private static UnitType type(String value, List<RowError> errors) {
        if (value == null) {
            errors.add(new RowError(PropertyImportField.UNIT_TYPE, "NotNull", null));
            return null;
        }
        String plain = normalize(value).replace("_", "");
        for (UnitType type : UnitType.values()) {
            if (type.name().replace("_", "").equalsIgnoreCase(plain)) {
                return type;
            }
        }
        UnitType type = TYPES.get(plain);
        if (type == null) {
            errors.add(new RowError(PropertyImportField.UNIT_TYPE, "Unknown", null));
        }
        return type;
    }

    /** "72,5", "72.5" and "1.234,5" (German thousands) are numbers. */
    static BigDecimal decimal(String value, PropertyImportField field, List<RowError> errors) {
        if (value == null) {
            return null;
        }
        String text = value.replace(" ", "").replace("m²", "").replace("qm", "");
        if (text.contains(",")) {
            text = text.replace(".", "").replace(',', '.');
        }
        try {
            return Decimals.parse(text);
        } catch (NumberFormatException _) {
            errors.add(new RowError(field, "Number", null));
            return null;
        }
    }

    private static Integer integer(String value, PropertyImportField field, List<RowError> errors) {
        BigDecimal number = decimal(value, field, errors);
        if (number == null) {
            return null;
        }
        try {
            return number.intValueExact();
        } catch (ArithmeticException _) {
            errors.add(new RowError(field, "Number", null));
            return null;
        }
    }

    private static Boolean yesNo(String value, PropertyImportField field, List<RowError> errors) {
        if (value == null) {
            return null;
        }
        String plain = value.strip().toLowerCase(Locale.ROOT);
        if (YES.contains(plain)) {
            return true;
        }
        if (NO.contains(plain)) {
            return false;
        }
        errors.add(new RowError(field, "YesNo", null));
        return null;
    }

    private static LocalDate date(String value, PropertyImportField field, List<RowError> errors) {
        if (value == null) {
            return null;
        }
        if (value.matches("\\d{5}")) {
            return EXCEL_EPOCH.plusDays(Long.parseLong(value));
        }
        for (DateTimeFormatter format : DATE_FORMATS) {
            try {
                return LocalDate.parse(value, format);
            } catch (DateTimeParseException _) {
                // Next format.
            }
        }
        errors.add(new RowError(field, "Date", null));
        return null;
    }

    private static String normalize(String value) {
        return value == null ? "" : value.strip().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }
}
