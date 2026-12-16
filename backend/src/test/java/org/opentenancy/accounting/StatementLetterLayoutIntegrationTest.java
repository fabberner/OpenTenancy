package org.opentenancy.accounting;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.accounting.ManagedBankAccountRepository.ManagedBankAccount;
import org.opentenancy.accounting.StatementRepository.LetterContact;
import org.opentenancy.accounting.StatementRepository.LetterContext;
import org.opentenancy.accounting.StatementRepository.LineRow;
import org.opentenancy.accounting.StatementRepository.StatementRow;
import org.opentenancy.property.MeterConsumptionQuery.MeterPeriod;
import org.opentenancy.property.MeterType;
import org.opentenancy.shared.language.DocumentLanguage;
import org.opentenancy.shared.language.Language;
import org.opentenancy.shared.tenant.TenantContext;
import org.opentenancy.tenancy.LeasePayer;
import org.opentenancy.tenancy.PrepaymentAdjustment.Prepayments;
import org.opentenancy.templates.DocumentType;
import org.opentenancy.templates.GoldenText;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * The statement letter of requirement 075 with the layout example of the mock-up (decision 244): an apartment of
 * 72 of 420 m², two of 14 persons, all year 2026, letter of 14.02.2027. Each line is rounded on its own (requirement
 * 074), so water 1,825.00 × 730 ÷ 5,110 = 260.71 and sewage 208.57 make the position "Wasser und Abwasser" 469.28 €
 * (the mock-up showed 469.29 €, calculated as one line). Operating costs 1,949.68 € + heating 1,487.00 € = 3,436.68 €,
 * less prepayments 12 × 270.00 € = 3,240.00 €: additional payment 196.68 €. Heating: 393.12 + 798.30 + 110.88 + 223.30
 * = 1,525.60 € less the landlord's CO₂ share 38.60 € = 1,487.00 €. § 35a: cleaning 360.00 + garden 115.20 = 475.20 €;
 * heating 31.13 + chimney 24.60 + smoke detectors 12.60 = 68.33 €.
 */
@IntegrationTest
class StatementLetterLayoutIntegrationTest {

    private static final LocalDate FROM = LocalDate.of(2026, 1, 1);
    private static final LocalDate TO = LocalDate.of(2026, 12, 31);
    private static final LocalDate LETTER = LocalDate.of(2027, 2, 14);

    /** The PDF of the last render, for the golden texts. */
    private byte[] lastPdf;

    @Autowired
    private StatementLetters letters;

    @Autowired
    private TestDatabase database;

    private long tenant;
    private final Map<Long, String> names = new LinkedHashMap<>();
    private final Map<Long, String> codes = new LinkedHashMap<>();

    @BeforeEach
    void setUp() {
        // The name is the letterhead of the help pictures; organization names need not be unique.
        tenant = database.createOrganization("Hausverwaltung Beispiel GmbH");
        type(1, "BETRKV_01_PUBLIC_CHARGES", "Grundsteuer");
        type(2, "BETRKV_02_WATER_SUPPLY", "Wasserversorgung");
        type(3, "BETRKV_03_SEWAGE", "Entwässerung");
        type(8, "BETRKV_08_STREET_CLEANING_WASTE", "Müll und Straßenreinigung");
        type(9, "BETRKV_09_BUILDING_CLEANING", "Hausreinigung");
        type(10, "BETRKV_10_GARDEN", "Gartenpflege");
        type(11, "BETRKV_11_LIGHTING", "Allgemeinstrom");
        type(12, "BETRKV_12_CHIMNEY", "Schornsteinfeger");
        type(13, "BETRKV_13_INSURANCE", "Versicherungen");
        type(4, "BETRKV_04_HEATING", "Heizung");
        type(20, "SMOKE_DETECTOR_MAINTENANCE", "Rauchwarnmelder (Wartung)");
    }

    @Test
    void theLayoutExampleShowsTheResultFirstAndOnePagePerPart() throws IOException {
        String text = render(input(statement("3436.68", "3240.00", "543.53", "287.00"), lines(true), previous(),
                true, true), Language.DE, true);

        // Four pages, A4 portrait, nothing cut.
        assertThat(text).contains("Seite 4 von 4")
                // Page 1: result, due date (14.02.2027 + 30 days), payment details and the new prepayment.
                .contains("Ihre Nebenkostenabrechnung 2026", "Nachzahlung 196,68 €",
                        "bitte bis zum 16.03.2027 überweisen", "Ihre Kosten 2026 3.436,68 €",
                        "Vorjahr 2025 (Kosten) 3.301,20 €",
                        "Ihre Kosten waren um 4,1 % höher als im Vorjahr, vor allem bei der Position „Heizung und Warmwasser“.",
                        "IBAN DE12 3704 0044 0532 0130 00", "Verwendungszweck NK 2026 M-000014",
                        "Ihre neue Vorauszahlung ab 01.04.2027", "Monatlich 270,00 € 287,00 €",
                        "Inhalt: 1 Ergebnis · 2 Betriebskosten · 3 Heizung und Warmwasser · 4 Steuerbescheinigung")
                // Page 2: one row per position with the calculation and the previous year.
                .contains("Wasser und Abwasser", "Wasserversorgung 1.825,00 € + Entwässerung 1.460,00 €",
                        "3.285,00 € 5.110 Pers.-Tage 730 Pers.-Tage 469,28 € 451,80 €", "+ 3,9 %",
                        "Grundsteuer", "1.890,00 € 420,00 m² 72,00 m² 324,00 € 324,00 €", "Betriebskosten gesamt",
                        "1.949,68 €", "Nach Wohnfläche: Ihre Wohnung hat 72,00 m² von 420,00 m² im Haus.",
                        "Nach Personen: 2 Personen × 365 Tage = 730 Personentage, im Haus zusammen 5.110.",
                        "Mietzeit im Abrechnungszeitraum 01.01.2026 – 31.12.2026 (365 Tage)")
                // Page 3: heating and hot water with the formulas.
                .contains("30 % nach Wohnfläche, 70 % nach Ihrem gemessenen Verbrauch.",
                        "Gesamt 9.800,00 €", "davon Warmwasser (22 %, nach § 9 HeizkostenV) 2.156,00 €",
                        "30 % Fläche: 2.293,20 € ÷ 420,00 m² × 72,00 m² 393,12 €",
                        "70 % Verbrauch: 5.350,80 € ÷ 12.400 Einh. × 1.850 Einh. 798,30 €",
                        "abzüglich CO2-Anteil des Vermieters − 38,60 €", "Ihre Heiz- und Warmwasserkosten 1.487,00 €",
                        "Warmwasserzähler Bad 112,3 m³ 126,8 m³ 14,5 m³", "§ 12 HeizkostenV")
                // Page 4: § 35a in two groups, the explanations with the objection deadline.
                .contains("Haushaltsnahe Dienstleistungen (§ 35a Abs. 2 EStG)", "Summe 475,20 €",
                        "Handwerkerleistungen (§ 35a Abs. 3 EStG)", "Summe 68,33 €", "bis zum 29.02.2028 erheben",
                        "Frau Lehmann · abrechnung@example.org · oder über das Mieterportal");
        // Requirement 217, L38: the whole text stays as it is.
        GoldenText.assertMatches(DocumentType.UTILITY_STATEMENT, "de", lastPdf, Map.of());
    }

    @Test
    void aCreditNamesTheTenantsIbanOrAsksForIt() throws IOException {
        String withIban = render(input(statement("3000.00", "3240.00", "0", null), lines(false), null, false,
                false), Language.DE);
        assertThat(withIban).contains("Guthaben 240,00 €",
                "wir überweisen bis zum 16.03.2027 auf Ihr Konto IBAN DE89 3704 0044 0532 0130 00")
                .doesNotContain("So zahlen Sie", "Vorjahr", "Ihre Kosten waren");
        String withoutIban = render(new StatementLetterData.Input(statement("3000.00", "3240.00", "0", null),
                lines(false), names, codes, null, List.of(), FROM, TO, LETTER, payer(List.of()), account(),
                "Lindenhof 12, Köln", "Hausverwaltung Beispiel GmbH", null, Map.of(), List.of(), prepayments(),
                contact(), true, false, BigDecimal.valueOf(3)), Language.DE);
        assertThat(withoutIban).contains("Bitte teilen Sie uns Ihre Bankverbindung mit");
        String zero = render(input(statement("3240.00", "3240.00", "0", null), lines(false), null, false, false),
                Language.DE);
        assertThat(zero).contains("Ausgeglichen – keine Zahlung nötig");
    }

    @Test
    void withoutHeatingAndOutsideGermanyThereIsNoHeatingOrTaxPage() throws IOException {
        String text = render(input(statement("1949.68", "1800.00", "543.53", null), lines(false), null, false,
                false), Language.DE);

        assertThat(text).contains("Inhalt: 1 Ergebnis · 2 Betriebskosten · 3 Erklärungen")
                .doesNotContain("§ 35a", "§ 556", "HeizkostenV", "Kosten der Heizanlage");
    }

    @Test
    void theEnglishLetterHasTheSameStructure() throws IOException {
        String text = render(input(statement("3436.68", "3240.00", "543.53", "287.00"), lines(true), previous(),
                true, true), Language.EN, true);

        assertThat(text).contains("Your utility statement 2026", "Additional payment €196.68")
                .contains("Water and sewage", "Your heating and hot water costs", "Household services",
                        "Good to know", "Contents: 1 Result · 2 Operating costs · 3 Heating and hot water");
        GoldenText.assertMatches(DocumentType.UTILITY_STATEMENT, "en", lastPdf, Map.of());
    }

    /** The costs of the heating system in a fixed order (Map.of has none; the golden texts need one). */
    private static Map<String, BigDecimal> heatingCosts() {
        Map<String, BigDecimal> costs = new LinkedHashMap<>();
        costs.put("Gas", new BigDecimal("8900.00"));
        costs.put("Wartung der Heizung", new BigDecimal("300.00"));
        costs.put("Strom der Heizungspumpe", new BigDecimal("180.00"));
        costs.put("Messdienst und Ablesung", new BigDecimal("420.00"));
        return costs;
    }

    private String render(StatementLetterData.Input data, Language language) throws IOException {
        return render(data, language, false);
    }

    private String render(StatementLetterData.Input data, Language language, boolean pictures) throws IOException {
        StatementLetters.Letter letter = new StatementLetters.Letter(data, Map.of(),
                new LetterContext("RESIDENTIAL", null, "Lindenhof", "12", "50823", "Köln",
                        "Hausverwaltung Beispiel GmbH"),
                data.statement().balance().signum() > 0 ? LETTER.plusDays(30) : null,
                data.germany() ? UtilityStatementLaw.GERMANY : UtilityStatementLaw.FRAMEWORK);
        byte[] pdf = TenantContext.callWithTenant(tenant,
                () -> DocumentLanguage.call(language, () -> letters.render(letter)));
        lastPdf = pdf;
        if (pictures) {
            images(pdf, language);
        }
        try (PDDocument document = Loader.loadPDF(pdf)) {
            return new PDFTextStripper().getText(document).replaceAll("[\\s\\u00A0\\u202F]+", " ");
        }
    }

    /**
     * With {@code -DstatementLetterImages=<folder>} the pages of the layout example are written as PNG files
     * (the help pictures of requirement 075, {@code utility-statements-letter-<page>.png}).
     */
    private static void images(byte[] pdf, Language language) throws IOException {
        String folder = System.getProperty("statementLetterImages");
        if (folder == null) {
            return;
        }
        try (PDDocument document = Loader.loadPDF(pdf)) {
            org.apache.pdfbox.rendering.PDFRenderer renderer = new org.apache.pdfbox.rendering.PDFRenderer(document);
            for (int page = 0; page < document.getNumberOfPages(); page++) {
                java.awt.image.BufferedImage image = renderer.renderImageWithDPI(page, 110);
                java.io.File file = new java.io.File(folder + "/" + language.code(),
                        "utility-statements-letter-" + (page + 1) + ".png");
                file.getParentFile().mkdirs();
                javax.imageio.ImageIO.write(image, "png", file);
            }
        }
    }

    private StatementLetterData.Input input(StatementRow statement, List<LineRow> lines, StatementRow previous,
            boolean heating, boolean germany) {
        return new StatementLetterData.Input(statement, lines, names, codes, previous,
                previous == null ? List.of() : previousLines(), FROM, TO, LETTER,
                payer(List.of("DE89370400440532013000")), account(), "Lindenhof 12, Köln",
                "Hausverwaltung Beispiel GmbH", heating ? steps() : null,
                heating ? heatingCosts() : Map.of(),
                heating ? List.of(new MeterPeriod("Bad", MeterType.HOT_WATER, new BigDecimal("112.3"),
                        new BigDecimal("126.8"), new BigDecimal("14.5"), false)) : List.of(),
                prepayments(), contact(), germany, true, BigDecimal.valueOf(3));
    }

    private static StatementRow statement(String costs, String prepayments, String labor, String accepted) {
        BigDecimal total = new BigDecimal(costs);
        BigDecimal paid = new BigDecimal(prepayments);
        return new StatementRow(1, 1, 7L, FROM, TO, total, paid, total.subtract(paid), new BigDecimal(labor),
                accepted == null ? null : new BigDecimal(accepted), accepted == null ? null : new BigDecimal(accepted),
                true, "SENT", 1, LETTER, null, null, false, null, 0, null);
    }

    private static StatementRow previous() {
        return new StatementRow(2, 2, 7L, FROM.minusYears(1), TO.minusYears(1), new BigDecimal("3301.20"),
                new BigDecimal("3240.00"), new BigDecimal("61.20"), BigDecimal.ZERO, null, null, true, "SENT", 1,
                null, null, null, false, null, 0, null);
    }

    /** The lines of 2026; {@code heating}: with the HeizkostenV line, otherwise operating costs only. */
    private static List<LineRow> lines(boolean heating) {
        List<LineRow> lines = new ArrayList<>(List.of(
                area(1, "Grundsteuer", "1890.00", "324.00", "0"),
                persons(2, "Wasser und Abwasser", "1825.00", "260.71"),
                persons(3, "Wasser und Abwasser", "1460.00", "208.57"),
                persons(8, "Müll und Straßenreinigung", "1533.00", "219.00"),
                area(9, "Hausreinigung", "2100.00", "360.00", "360.00"),
                area(10, "Gartenpflege", "840.00", "144.00", "115.20"),
                area(11, "Allgemeinstrom", "504.00", "86.40", "0"),
                area(13, "Versicherungen", "1680.00", "288.00", "0"),
                units(12, "Schornsteinfeger", "246.00", "41.00", "24.60"),
                units(20, "Rauchwarnmelder (Wartung)", "108.00", "18.00", "12.60")));
        if (heating) {
            lines.add(new LineRow(11, 4, AllocationKey.HEATING_COSTS, null, null, new BigDecimal("9800.00"),
                    new BigDecimal("420"), new BigDecimal("72"), 365, new BigDecimal("1487.00"),
                    new BigDecimal("31.13"), new StatementCalculator.HeatingDetails(new BigDecimal("72"),
                            new BigDecimal("1850"), new BigDecimal("14.5"), new BigDecimal("798.30"),
                            new BigDecimal("393.12"), new BigDecimal("223.30"), new BigDecimal("110.88"),
                            new BigDecimal("1525.60"), new BigDecimal("96.51"), 60, new BigDecimal("38.60")),
                    "Heizung und Warmwasser", "Heating and hot water", 3, null));
        }
        return lines;
    }

    private static List<LineRow> previousLines() {
        return List.of(area(1, "Grundsteuer", "1890.00", "324.00", "0"),
                persons(2, "Wasser und Abwasser", "1800.00", "257.14"),
                persons(3, "Wasser und Abwasser", "1362.60", "194.66"),
                persons(8, "Müll und Straßenreinigung", "1498.70", "214.10"),
                area(9, "Hausreinigung", "2030.00", "348.00", "348.00"),
                area(10, "Gartenpflege", "840.00", "144.00", "115.20"),
                area(11, "Allgemeinstrom", "532.00", "91.20", "0"),
                area(13, "Versicherungen", "1575.00", "270.00", "0"),
                units(12, "Schornsteinfeger", "246.00", "41.00", "24.60"),
                units(20, "Rauchwarnmelder (Wartung)", "108.00", "18.00", "12.60"),
                new LineRow(21, 4, AllocationKey.HEATING_COSTS, null, null, new BigDecimal("9200.00"),
                        new BigDecimal("420"), new BigDecimal("72"), 365, new BigDecimal("1399.10"), BigDecimal.ZERO,
                        null, "Heizung und Warmwasser", "Heating and hot water", 3, null));
    }

    private static LineRow area(long costType, String position, String total, String amount, String labor) {
        return line(costType, AllocationKey.AREA, position, total, "153300", "26280", amount, labor);
    }

    private static LineRow persons(long costType, String position, String total, String amount) {
        return line(costType, AllocationKey.PERSONS, position, total, "5110", "730", amount, "0");
    }

    private static LineRow units(long costType, String position, String total, String amount, String labor) {
        return line(costType, AllocationKey.UNITS, position, total, "2190", "365", amount, labor);
    }

    private static LineRow line(long costType, AllocationKey key, String position, String total, String totalBasis,
            String basis, String amount, String labor) {
        String english = "Wasser und Abwasser".equals(position) ? "Water and sewage" : position;
        return new LineRow(costType, costType, key, null, null, new BigDecimal(total), new BigDecimal(totalBasis),
                new BigDecimal(basis), 365, new BigDecimal(amount), new BigDecimal(labor), null, position, english,
                (int) costType, null);
    }

    /** 9,800.00 € system costs, 22 % hot water; heating 30 % by area, 70 % by consumption. */
    private static HeatingCostCalculator.Steps steps() {
        return new HeatingCostCalculator.Steps(new BigDecimal("9800.00"), new BigDecimal("52300"), null, false,
                new BigDecimal("0.22"), new BigDecimal("7644.00"), new BigDecimal("2156.00"), new BigDecimal("420"),
                new BigDecimal("12400"), new BigDecimal("98.0"), new BigDecimal("0.4315161290"), new BigDecimal("5.46"),
                new BigDecimal("15.4"), new BigDecimal("1.54"), false, false, new BigDecimal("25.0"), 60);
    }

    private static LeasePayer payer(List<String> ibans) {
        return new LeasePayer(7, "M-000014", 3, "Lindenhof", List.of("Wohnung 3"), List.of("Jonas Schulz"), ibans,
                new BigDecimal("950.00"));
    }

    private static ManagedBankAccount account() {
        return new ManagedBankAccount(1, "Mietkonto", "DE12370400440532013000", null, null, List.of(), 0);
    }

    private static Prepayments prepayments() {
        return new Prepayments(new BigDecimal("150.00"), new BigDecimal("120.00"));
    }

    private static LetterContact contact() {
        return new LetterContact("Frau Lehmann", "abrechnung@example.org", null);
    }

    private void type(long id, String code, String name) {
        names.put(id, name);
        codes.put(id, code);
    }
}
