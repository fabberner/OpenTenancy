package org.opentenancy.accounting;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiFunction;

import org.opentenancy.accounting.ManagedBankAccountRepository.ManagedBankAccount;
import org.opentenancy.accounting.StatementRepository.LetterContact;
import org.opentenancy.accounting.StatementRepository.LineRow;
import org.opentenancy.accounting.StatementRepository.StatementRow;
import org.opentenancy.property.MeterConsumptionQuery.MeterPeriod;
import org.opentenancy.shared.language.LetterFormat;
import org.opentenancy.tenancy.LeasePayer;
import org.opentenancy.tenancy.PrepaymentAdjustment.Prepayments;

/**
 * The computed content of the statement letter (requirement 075, decision 244): the result first, one row per
 * statement position with the calculation and the previous year, the heating page, the § 35a page and the
 * explanations. Pure: everything comes in as {@link Input}, the texts through {@code text}; the template only shows
 * the values (ADR-027).
 */
final class StatementLetterData {

    static final int PAYMENT_DAYS = StatementSendingService.PAYMENT_DAYS;
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    /** § 35a (2) EStG: household services; the other labour costs are craftsmen's services (§ 35a (3)). */
    private static final Set<String> HOUSEHOLD_SERVICES = Set.of("BETRKV_08_STREET_CLEANING_WASTE",
            "BETRKV_09_BUILDING_CLEANING", "BETRKV_10_GARDEN", "BETRKV_14_CARETAKER", "BETRKV_16_LAUNDRY");

    private StatementLetterData() {
    }

    /**
     * Everything the letter is computed from. {@code previous}/{@code previousLines}: the statement of the year before
     * (null/empty without one); {@code heatingCosts}: the bills of the heating cost types in the run (name → amount);
     * {@code germany}: German legal references (§ 35a, HeizkostenV, objection deadline).
     */
    record Input(StatementRow statement, List<LineRow> lines, Map<Long, String> costTypeNames,
            Map<Long, String> costTypeCodes, StatementRow previous, List<LineRow> previousLines, LocalDate runFrom,
            LocalDate runTo, LocalDate date, LeasePayer lease, ManagedBankAccount account, String propertyAddress,
            String organization, HeatingCostCalculator.Steps heating, Map<String, BigDecimal> heatingCosts,
            List<MeterPeriod> meters, Prepayments currentPrepayments, LetterContact contact, boolean germany,
            boolean portal, BigDecimal markChangePercent) {

        Input {
            lines = List.copyOf(lines);
            previousLines = previousLines == null ? List.of() : List.copyOf(previousLines);
            meters = meters == null ? List.of() : List.copyOf(meters);
            // In the order given: Map.copyOf would shuffle the cost rows from run to run (requirement 217, L38).
            heatingCosts = heatingCosts == null ? Map.of()
                    : Collections.unmodifiableMap(new LinkedHashMap<>(heatingCosts));
        }
    }

    /** The variables of the new layout, merged into the letter's variables. */
    static Map<String, Object> build(Input in, LetterFormat format, BiFunction<String, Object[], String> text) {
        Builder b = new Builder(in, format, text);
        return b.build();
    }

    /** One statement position of the letter: its lines and the previous year's amount. */
    private record Position(String name, List<LineRow> lines) {

        BigDecimal amount() {
            return lines.stream().map(LineRow::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        }

        boolean operating() {
            return lines.stream().noneMatch(l -> l.key() == AllocationKey.HEATING_COSTS
                    || l.key() == AllocationKey.DIRECT);
        }
    }

    private static final class Builder {

        private final Input in;
        private final LetterFormat format;
        private final BiFunction<String, Object[], String> text;
        private final long periodDays;
        private final boolean german;

        Builder(Input in, LetterFormat format, BiFunction<String, Object[], String> text) {
            this.in = in;
            this.format = format;
            this.text = text;
            this.periodDays = PeriodShare.days(in.runFrom(), in.runTo());
            this.german = "de".equals(format.language().locale().getLanguage());
        }

        Map<String, Object> build() {
            Map<String, Object> v = new LinkedHashMap<>();
            List<Position> positions = positions(in.lines());
            Map<String, BigDecimal> previous = previousAmounts();
            String year = String.valueOf(in.runFrom().getYear());
            v.put("heading", t("layout.title", year));
            v.put("property", in.propertyAddress());
            v.put("result", result());
            v.put("summary", summary(year));
            v.put("greeting", t("layout.greeting", year));
            v.put("change", change(positions, previous));
            v.put("payment", payment(year));
            v.put("newPrepayment", newPrepayment());
            List<Map<String, Object>> rows = rows(positions, previous);
            v.put("rows", rows);
            v.put("operatingTotal", money(sum(positions.stream().filter(Position::operating).toList())));
            v.put("operatingHouseTotal", money(positions.stream().filter(Position::operating)
                    .flatMap(p -> p.lines().stream()).map(LineRow::totalAmount).reduce(BigDecimal.ZERO,
                            BigDecimal::add)));
            v.put("operatingPrevious", in.previous() == null ? null : money(positions.stream()
                    .filter(Position::operating).map(p -> previous.getOrDefault(p.name(), BigDecimal.ZERO))
                    .reduce(BigDecimal.ZERO, BigDecimal::add)));
            v.put("hasPrevious", in.previous() != null);
            v.put("keys", keySentences());
            v.put("yourData", yourData());
            Map<String, Object> heatingPage = heatingPage(positions);
            v.put("heatingPage", heatingPage);
            Map<String, Object> taxPage = taxPage();
            v.put("taxPage", taxPage);
            v.put("goodToKnow", goodToKnow());
            v.put("contact", contact());
            v.put("contents", contents(heatingPage != null, taxPage != null));
            return v;
        }

        // Page 1

        private Map<String, Object> result() {
            BigDecimal balance = in.statement().balance();
            Map<String, Object> result = new LinkedHashMap<>();
            LocalDate due = in.date().plusDays(PAYMENT_DAYS);
            if (balance.signum() > 0) {
                result.put("style", "additional");
                result.put("label", t("additional"));
                result.put("instruction", t("layout.payBy", format.date(due)));
            } else if (balance.signum() < 0) {
                result.put("style", "credit");
                result.put("label", t("credit"));
                String iban = in.lease().tenantIbans().stream().filter(Objects::nonNull).findFirst().orElse(null);
                result.put("instruction", iban == null ? t("layout.askForAccount")
                        : t("layout.creditTransfer", format.date(due), iban(iban)));
            } else {
                result.put("style", "zero");
                result.put("label", t("layout.balanced"));
                result.put("instruction", null);
            }
            result.put("amount", balance.signum() == 0 ? null : money(balance.abs()));
            return result;
        }

        /** The labels beside the result; the amounts are the variables totalCosts, prepayments and balance. */
        private Map<String, String> summary(String year) {
            Map<String, String> summary = new LinkedHashMap<>();
            BigDecimal balance = in.statement().balance();
            summary.put("costs", t("layout.yourCosts", year));
            summary.put("prepayments", t("layout.yourPrepayments"));
            summary.put("result", balance.signum() > 0 ? t("additional") : balance.signum() < 0 ? t("credit")
                    : t("layout.balancedShort"));
            summary.put("previous", in.previous() == null ? null
                    : t("layout.previousCosts", String.valueOf(in.runFrom().getYear() - 1)));
            summary.put("previousCosts", in.previous() == null ? null : money(in.previous().totalCosts()));
            return summary;
        }

        /** The total change against the previous year and the position with the largest change in euros. */
        private String change(List<Position> positions, Map<String, BigDecimal> previous) {
            if (in.previous() == null || in.previous().totalCosts().signum() == 0) {
                return null;
            }
            BigDecimal now = in.statement().totalCosts();
            BigDecimal before = in.previous().totalCosts();
            int direction = now.compareTo(before);
            if (direction == 0) {
                return t("layout.changeNone");
            }
            BigDecimal percent = now.subtract(before).abs().multiply(HUNDRED).divide(before, 1, RoundingMode.HALF_UP);
            Map<String, BigDecimal> current = new LinkedHashMap<>();
            positions.forEach(p -> current.put(p.name(), p.amount()));
            Set<String> names = new LinkedHashSet<>(current.keySet());
            names.addAll(previous.keySet());
            String largest = null;
            BigDecimal largestChange = BigDecimal.ZERO;
            for (String name : names) {
                BigDecimal diff = current.getOrDefault(name, BigDecimal.ZERO)
                        .subtract(previous.getOrDefault(name, BigDecimal.ZERO));
                if (diff.signum() == direction && diff.abs().compareTo(largestChange) > 0) {
                    largest = name;
                    largestChange = diff.abs();
                }
            }
            String sentence = t(direction > 0 ? "layout.changeUp" : "layout.changeDown", decimal(percent, 1));
            return largest == null ? sentence + "." : t("layout.changeBecause", sentence, largest);
        }

        private Map<String, Object> payment(String year) {
            if (in.statement().balance().signum() <= 0 || in.account() == null) {
                return null;
            }
            Map<String, Object> payment = new LinkedHashMap<>();
            payment.put("recipient", in.organization());
            payment.put("iban", iban(in.account().iban()));
            payment.put("reference", t("layout.reference", year, Objects.toString(in.lease().reference(), "")).strip());
            return payment;
        }

        private Map<String, Object> newPrepayment() {
            BigDecimal next = in.statement().acceptedPrepayment();
            if (next == null || in.currentPrepayments() == null) {
                return null;
            }
            Prepayments current = in.currentPrepayments();
            Prepayments split = org.opentenancy.tenancy.PrepaymentAdjustment.split(current, next);
            List<Map<String, String>> rows = new ArrayList<>();
            if (current.heating().signum() > 0) {
                rows.add(row3(t("layout.prepaymentOperating"), money(current.utility()), money(split.utility())));
                rows.add(row3(t("layout.prepaymentHeating"), money(current.heating()), money(split.heating())));
            }
            rows.add(row3(t("layout.prepaymentMonthly"), money(current.total()), money(next)));
            Map<String, Object> prepayment = new LinkedHashMap<>();
            prepayment.put("from", format.date(in.date().plusMonths(2).withDayOfMonth(1)));
            prepayment.put("rows", rows);
            prepayment.put("note", next.compareTo(in.statement().proposedPrepayment() == null ? next
                    : in.statement().proposedPrepayment()) == 0 ? t("layout.prepaymentNote", String.valueOf(
                            in.runFrom().getYear())) : null);
            return prepayment;
        }

        // Page 2

        private List<Map<String, Object>> rows(List<Position> positions, Map<String, BigDecimal> previous) {
            List<Map<String, Object>> rows = new ArrayList<>();
            for (Position p : positions) {
                BigDecimal before = previous.get(p.name());
                List<LineRow> lines = p.lines();
                LineRow first = lines.getFirst();
                boolean oneCalculation = lines.stream().allMatch(l -> l.key() == first.key() && l.percent() == null
                        && first.percent() == null && l.totalBasis().compareTo(first.totalBasis()) == 0
                        && l.basis().compareTo(first.basis()) == 0 && l.days() == first.days());
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("costType", p.name());
                row.put("operating", p.operating());
                row.put("total", money(lines.stream().map(LineRow::totalAmount).reduce(BigDecimal.ZERO,
                        BigDecimal::add)));
                row.put("amount", money(p.amount()));
                row.put("previous", in.previous() == null ? null : before == null ? "–" : money(before));
                row.put("change", changeMark(p.amount(), before));
                if (oneCalculation) {
                    row.put("key", keyWords(first));
                    row.put("basis", basisSentence(first));
                    row.put("houseShares", houseShares(first));
                    row.put("yourShares", yourShares(first));
                    row.put("detail", lines.size() > 1 ? detail(lines) : null);
                    row.put("style", "");
                    rows.add(row);
                } else {
                    row.put("key", "");
                    row.put("basis", "");
                    row.put("houseShares", "");
                    row.put("yourShares", "");
                    row.put("detail", null);
                    row.put("style", "position");
                    rows.add(row);
                    for (LineRow line : lines) {
                        Map<String, Object> sub = new LinkedHashMap<>();
                        String name = in.costTypeNames().get(line.costTypeId());
                        sub.put("costType", line.percent() == null ? name
                                : name + " – " + decimal(line.percent(), 0) + " %");
                        sub.put("operating", p.operating());
                        sub.put("total", money(line.totalAmount()));
                        sub.put("amount", money(line.amount()));
                        sub.put("previous", null);
                        sub.put("change", null);
                        sub.put("key", keyWords(line));
                        sub.put("basis", basisSentence(line));
                        sub.put("houseShares", houseShares(line));
                        sub.put("yourShares", yourShares(line));
                        sub.put("detail", null);
                        sub.put("style", "detail");
                        rows.add(sub);
                    }
                }
            }
            return rows;
        }

        private String detail(List<LineRow> lines) {
            List<String> parts = new ArrayList<>();
            for (LineRow line : lines) {
                parts.add(in.costTypeNames().get(line.costTypeId()) + " " + money(line.totalAmount()));
            }
            return String.join(" + ", parts);
        }

        private String changeMark(BigDecimal now, BigDecimal before) {
            if (before == null || before.signum() == 0) {
                return null;
            }
            BigDecimal percent = now.subtract(before).multiply(HUNDRED).divide(before, 1, RoundingMode.HALF_UP);
            if (percent.abs().compareTo(in.markChangePercent()) < 0) {
                return null;
            }
            return (percent.signum() > 0 ? "+ " : "− ") + decimal(percent.abs(), 1) + " %";
        }

        private String keyWords(LineRow line) {
            return t("layout.by." + line.key().name());
        }

        /** The old basis sentence, for changed templates of the old layout. */
        private String basisSentence(LineRow line) {
            return switch (line.key()) {
                case DIRECT -> t("basis.direct");
                case HEATING_COSTS -> t("basis.heating");
                case CONSUMPTION -> t("basis.consumption", decimal(line.basis(), 3), decimal(line.totalBasis(), 3));
                default -> t("basis.days", decimal(perDay(line.basis(), line.days()), 2) + " " + unit(line),
                        String.valueOf(line.days()), String.valueOf(periodDays),
                        decimal(perDay(line.totalBasis(), periodDays), 2) + " " + unit(line));
            };
        }

        private String houseShares(LineRow line) {
            return switch (line.key()) {
                case AREA, CO_OWNERSHIP_SHARE -> decimal(perDay(line.totalBasis(), periodDays), 2) + " " + unit(line);
                case UNITS -> decimal(perDay(line.totalBasis(), periodDays), 0) + " " + t("layout.unitsShort");
                case PERSONS -> decimal(line.totalBasis(), 0) + " " + t("layout.personDays");
                case CONSUMPTION -> decimal(line.totalBasis(), 3);
                default -> "";
            };
        }

        private String yourShares(LineRow line) {
            String days = line.days() < periodDays ? " · " + t("layout.days", String.valueOf(line.days())) : "";
            return switch (line.key()) {
                case AREA, CO_OWNERSHIP_SHARE -> decimal(perDay(line.basis(), line.days()), 2) + " " + unit(line)
                        + days;
                case UNITS -> decimal(perDay(line.basis(), line.days()), 0) + " " + t("layout.unitsShort") + days;
                case PERSONS -> decimal(line.basis(), 0) + " " + t("layout.personDays");
                case CONSUMPTION -> decimal(line.basis(), 3);
                default -> "";
            };
        }

        private String unit(LineRow line) {
            return t("unit." + line.key().name());
        }

        /** One sentence per key used, with the tenant's own numbers. */
        private List<String> keySentences() {
            Map<AllocationKey, LineRow> byKey = new LinkedHashMap<>();
            in.lines().forEach(l -> byKey.putIfAbsent(l.key(), l));
            List<String> sentences = new ArrayList<>();
            byKey.forEach((key, line) -> {
                String sentence = switch (key) {
                    case AREA -> t("layout.means.AREA", decimal(perDay(line.basis(), line.days()), 2),
                            decimal(perDay(line.totalBasis(), periodDays), 2));
                    case PERSONS -> t("layout.means.PERSONS", count(perDay(line.basis(), line.days())),
                            String.valueOf(line.days()), decimal(line.basis(), 0), decimal(line.totalBasis(), 0));
                    case UNITS -> t("layout.means.UNITS", decimal(perDay(line.totalBasis(), periodDays), 0));
                    case CO_OWNERSHIP_SHARE -> t("layout.means.CO_OWNERSHIP_SHARE",
                            decimal(perDay(line.basis(), line.days()), 2),
                            decimal(perDay(line.totalBasis(), periodDays), 2));
                    case CONSUMPTION -> t("layout.means.CONSUMPTION", decimal(line.basis(), 3),
                            decimal(line.totalBasis(), 3));
                    default -> null;
                };
                if (sentence != null) {
                    sentences.add(sentence);
                }
            });
            return sentences;
        }

        private List<Map<String, String>> yourData() {
            List<Map<String, String>> rows = new ArrayList<>();
            in.lines().stream().filter(l -> l.key() == AllocationKey.AREA && l.days() > 0).findFirst()
                    .ifPresent(l -> rows.add(pair(t("layout.area"), decimal(perDay(l.basis(), l.days()), 2) + " m²")));
            in.lines().stream().filter(l -> l.key() == AllocationKey.PERSONS && l.days() > 0).findFirst()
                    .ifPresent(l -> rows.add(pair(t("layout.persons"), count(perDay(l.basis(), l.days())))));
            long days = PeriodShare.days(in.statement().periodFrom(), in.statement().periodTo());
            rows.add(pair(t("layout.leasePeriod"), t("layout.periodDays", format.date(in.statement().periodFrom()),
                    format.date(in.statement().periodTo()), String.valueOf(days))));
            return rows;
        }

        // Page 3

        private Map<String, Object> heatingPage(List<Position> positions) {
            LineRow heating = in.lines().stream().filter(l -> l.key() == AllocationKey.HEATING_COSTS
                    && l.heating() != null).findFirst().orElse(null);
            BigDecimal direct = in.lines().stream().filter(l -> l.key() == AllocationKey.DIRECT)
                    .map(LineRow::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
            boolean hasDirect = in.lines().stream().anyMatch(l -> l.key() == AllocationKey.DIRECT);
            if ((heating == null || in.heating() == null) && !hasDirect) {
                return null;
            }
            Map<String, Object> page = new LinkedHashMap<>();
            page.put("direct", hasDirect ? t("layout.heating.direct", money(direct)) : null);
            page.put("calculation", heating != null && in.heating() != null ? calculation(heating) : null);
            page.put("total", money(positions.stream().filter(p -> !p.operating()).map(Position::amount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add)));
            return page;
        }

        private Map<String, Object> calculation(LineRow line) {
            HeatingCostCalculator.Steps s = in.heating();
            StatementCalculator.HeatingDetails d = line.heating();
            Map<String, Object> c = new LinkedHashMap<>();
            BigDecimal heatingAreaPart = s.heatingAreaRate().multiply(s.heatedArea()).setScale(2, RoundingMode.HALF_UP);
            BigDecimal heatingAreaPercent = percentOf(heatingAreaPart, s.heatingCosts());
            c.put("intro", s.heatingByAreaOnly() ? t("layout.heating.introArea")
                    : t("layout.heating.intro", decimal(heatingAreaPercent, 0),
                            decimal(HUNDRED.subtract(heatingAreaPercent), 0)));
            List<Map<String, String>> costs = new ArrayList<>();
            BigDecimal listed = BigDecimal.ZERO;
            for (Map.Entry<String, BigDecimal> e : in.heatingCosts().entrySet()) {
                costs.add(pair(e.getKey(), money(e.getValue())));
                listed = listed.add(e.getValue());
            }
            BigDecimal stock = s.totalCosts().subtract(listed);
            if (!costs.isEmpty() && stock.abs().compareTo(new BigDecimal("0.005")) > 0) {
                costs.add(pair(t("layout.heating.stock"), money(stock)));
            }
            if (s.fuelEnergyKwh() != null && s.fuelEnergyKwh().signum() > 0) {
                costs.add(pair(t("layout.heating.energy"), decimal(s.fuelEnergyKwh(), 0) + " kWh"));
            }
            c.put("costs", costs);
            c.put("systemTotal", money(s.totalCosts()));
            c.put("hotWaterShare", t(in.germany() ? "layout.heating.hotWaterShareDe" : "layout.heating.hotWaterShare",
                    decimal(s.hotWaterShare().multiply(HUNDRED), 0)));
            c.put("hotWaterCosts", money(s.hotWaterCosts()));
            c.put("heatingCosts", money(s.heatingCosts()));
            c.put("heating", box(s.heatingCosts(), s.heatingAreaRate(), s.heatedArea(), d.area(),
                    s.heatingConsumptionRate(), s.heatingUnits(), d.heatingUnits(), d.heatingArea(),
                    d.heatingConsumption(), s.heatingByAreaOnly(), t("layout.heating.unitsShort"),
                    t("layout.heating.heating")));
            c.put("hotWater", s.hotWaterCosts().signum() == 0 ? null : box(s.hotWaterCosts(), s.hotWaterAreaRate(),
                    s.heatedArea(), d.area(), s.hotWaterConsumptionRate(), s.hotWaterM3(), d.hotWaterM3(),
                    d.hotWaterArea(), d.hotWaterConsumption(), s.hotWaterByAreaOnly(), "m³",
                    t("layout.heating.hotWater")));
            BigDecimal heatingPart = d.heatingArea().add(d.heatingConsumption());
            BigDecimal hotWaterPart = d.hotWaterArea().add(d.hotWaterConsumption());
            c.put("co2", d.co2TenantPercent() == null || s.co2KgPerSqm() == null ? null
                    : t(in.germany() ? "layout.heating.co2De" : "layout.heating.co2", decimal(s.co2KgPerSqm(), 1),
                            String.valueOf(100 - d.co2TenantPercent()), money(d.co2Costs()),
                            money(d.co2LandlordShare())));
            List<Map<String, String>> sum = new ArrayList<>();
            sum.add(pair(t("layout.heating.heating"), money(heatingPart)));
            if (hotWaterPart.signum() != 0) {
                sum.add(pair(t("layout.heating.hotWater"), money(hotWaterPart)));
            }
            if (d.co2LandlordShare() != null && d.co2LandlordShare().signum() != 0) {
                sum.add(pair(t("layout.heating.co2Deduction"), "− " + money(d.co2LandlordShare())));
            }
            c.put("sum", sum);
            c.put("amount", money(line.amount()));
            c.put("meters", meters());
            c.put("section12", in.germany() ? t("layout.heating.section12") : null);
            return c;
        }

        /** A box of heating or hot water: area and consumption part as "costs ÷ total × yours". */
        @SuppressWarnings("java:S107") // The parts of one formula.
        private Map<String, Object> box(BigDecimal costs, BigDecimal areaRate, BigDecimal totalArea, BigDecimal area,
                BigDecimal consumptionRate, BigDecimal totalConsumption, BigDecimal consumption, BigDecimal areaShare,
                BigDecimal consumptionShare, boolean areaOnly, String consumptionUnit, String title) {
            List<Map<String, String>> rows = new ArrayList<>();
            BigDecimal areaPart = areaRate.multiply(totalArea).setScale(2, RoundingMode.HALF_UP);
            BigDecimal areaPercent = percentOf(areaPart, costs);
            rows.add(pair(t("layout.heating.areaRow", decimal(areaPercent, 0), money(areaPart),
                    decimal(totalArea, 2), decimal(area, 2)), money(areaShare)));
            if (!areaOnly && totalConsumption != null && consumption != null) {
                BigDecimal consumptionPart = consumptionRate.multiply(totalConsumption).setScale(2,
                        RoundingMode.HALF_UP);
                int decimals = "m³".equals(consumptionUnit) ? 1 : 0;
                rows.add(pair(t("layout.heating.consumptionRow", decimal(HUNDRED.subtract(areaPercent), 0),
                        money(consumptionPart), decimal(totalConsumption, decimals) + " " + consumptionUnit,
                        decimal(consumption, decimals) + " " + consumptionUnit), money(consumptionShare)));
            }
            Map<String, Object> box = new LinkedHashMap<>();
            box.put("title", title);
            box.put("rows", rows);
            box.put("total", money(areaShare.add(consumptionShare)));
            return box;
        }

        private List<Map<String, String>> meters() {
            List<Map<String, String>> rows = new ArrayList<>();
            for (MeterPeriod m : in.meters()) {
                Map<String, String> row = new LinkedHashMap<>();
                String unit = m.type() == org.opentenancy.property.MeterType.HOT_WATER ? " m³" : "";
                row.put("name", t("layout.meter." + m.type().name()) + (m.place() == null ? "" : " " + m.place()));
                row.put("start", m.start() == null ? "–" : decimal(m.start(), unit.isEmpty() ? 0 : 1) + unit);
                row.put("end", m.end() == null ? "–" : decimal(m.end(), unit.isEmpty() ? 0 : 1) + unit);
                row.put("consumption", m.consumption() == null ? "–"
                        : decimal(m.consumption(), unit.isEmpty() ? 0 : 1) + unit
                                + (m.estimated() ? " " + t("layout.estimated") : ""));
                rows.add(row);
            }
            return rows;
        }

        // Page 4

        private Map<String, Object> taxPage() {
            if (!in.germany() || in.statement().laborCost().signum() <= 0) {
                return null;
            }
            Map<String, BigDecimal> household = new LinkedHashMap<>();
            Map<String, BigDecimal> craftsmen = new LinkedHashMap<>();
            for (LineRow line : in.lines()) {
                if (line.laborCost() == null || line.laborCost().signum() == 0) {
                    continue;
                }
                String name = in.costTypeNames().get(line.costTypeId());
                (HOUSEHOLD_SERVICES.contains(in.costTypeCodes().get(line.costTypeId())) ? household : craftsmen)
                        .merge(name, line.laborCost(), BigDecimal::add);
            }
            Map<String, Object> page = new LinkedHashMap<>();
            page.put("intro", t("layout.tax.intro", String.valueOf(in.runFrom().getYear())));
            page.put("household", group(t("layout.tax.household"), household));
            page.put("craftsmen", group(t("layout.tax.craftsmen"), craftsmen));
            page.put("total", money(in.statement().laborCost()));
            return page;
        }

        private Map<String, Object> group(String title, Map<String, BigDecimal> amounts) {
            if (amounts.isEmpty()) {
                return null;
            }
            List<Map<String, String>> rows = new ArrayList<>();
            amounts.forEach((name, amount) -> rows.add(pair(name, money(amount))));
            Map<String, Object> group = new LinkedHashMap<>();
            group.put("title", title);
            group.put("rows", rows);
            group.put("sum", money(amounts.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add)));
            return group;
        }

        private List<Map<String, String>> goodToKnow() {
            List<Map<String, String>> items = new ArrayList<>();
            items.add(pair(t("layout.good.period"), t("layout.good.periodText")));
            items.add(pair(t("layout.good.prepayments"), t("layout.good.prepaymentsText")));
            items.add(pair(t("layout.good.inspection"), t("layout.good.inspectionText")));
            if (in.germany()) {
                // § 556 (3) BGB: until the end of the twelfth month after the letter reached the tenant.
                LocalDate objections = in.date().plusMonths(12).with(TemporalAdjusters.lastDayOfMonth());
                items.add(pair(t("layout.good.objections"), t("layout.good.objectionsText",
                        format.date(objections))));
            }
            return items;
        }

        private String contact() {
            LetterContact c = in.contact();
            List<String> parts = new ArrayList<>();
            if (c != null && c.name() != null) {
                parts.add(c.name());
            }
            String email = c == null ? null : c.email() != null ? c.email() : c.organizationEmail();
            if (email != null) {
                parts.add(email);
            }
            String who = parts.isEmpty() ? in.organization() : String.join(" · ", parts);
            return in.portal() ? t("layout.contactPortal", who) : t("layout.contact", who);
        }

        private String contents(boolean heatingPage, boolean taxPage) {
            List<String> parts = new ArrayList<>();
            parts.add(t("layout.contents.result"));
            parts.add(t("layout.contents.operating"));
            if (heatingPage) {
                parts.add(t("layout.contents.heating"));
            }
            parts.add(t(taxPage ? "layout.contents.tax" : "layout.contents.explanations"));
            List<String> numbered = new ArrayList<>();
            for (int i = 0; i < parts.size(); i++) {
                numbered.add((i + 1) + " " + parts.get(i));
            }
            return t("layout.contents", String.join(" · ", numbered));
        }

        // Helpers

        /** The positions in their order; lines without a stored position each form one under their cost type. */
        private List<Position> positions(List<LineRow> lines) {
            Map<String, List<LineRow>> grouped = new LinkedHashMap<>();
            for (LineRow line : lines) {
                grouped.computeIfAbsent(positionName(line), k -> new ArrayList<>()).add(line);
            }
            List<Position> positions = new ArrayList<>();
            grouped.forEach((name, own) -> positions.add(new Position(name, own)));
            return positions;
        }

        private Map<String, BigDecimal> previousAmounts() {
            Map<String, BigDecimal> amounts = new LinkedHashMap<>();
            in.previousLines().forEach(l -> amounts.merge(positionName(l), l.amount(), BigDecimal::add));
            return amounts;
        }

        private String positionName(LineRow line) {
            String name = german ? line.positionNameDe() : line.positionNameEn();
            return name == null || name.isBlank() ? in.costTypeNames().get(line.costTypeId()) : name;
        }

        private BigDecimal sum(List<Position> positions) {
            return positions.stream().map(Position::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        }

        private static BigDecimal perDay(BigDecimal value, long days) {
            return days == 0 ? BigDecimal.ZERO : value.divide(BigDecimal.valueOf(days), 4, RoundingMode.HALF_UP);
        }

        private static BigDecimal percentOf(BigDecimal part, BigDecimal whole) {
            return whole.signum() == 0 ? BigDecimal.ZERO
                    : part.multiply(HUNDRED).divide(whole, 0, RoundingMode.HALF_UP);
        }

        private static String iban(String iban) {
            return iban.replaceAll("\\s", "").replaceAll("(.{4})", "$1 ").strip();
        }

        private String money(BigDecimal amount) {
            return format.money(amount);
        }

        /** A count such as persons: whole numbers without decimals, an average with one. */
        private String count(BigDecimal value) {
            BigDecimal rounded = value.setScale(1, RoundingMode.HALF_UP);
            return decimal(rounded, rounded.stripTrailingZeros().scale() <= 0 ? 0 : 1);
        }

        private String decimal(BigDecimal value, int decimals) {
            return format.decimal(value, decimals);
        }

        private String t(String key, Object... args) {
            return text.apply(key, args);
        }

        private static Map<String, String> pair(String label, String value) {
            Map<String, String> pair = new LinkedHashMap<>();
            pair.put("label", label);
            pair.put("value", value);
            return pair;
        }

        private static Map<String, String> row3(String label, String before, String after) {
            Map<String, String> row = new LinkedHashMap<>();
            row.put("label", label);
            row.put("before", before);
            row.put("after", after);
            return row;
        }
    }
}
