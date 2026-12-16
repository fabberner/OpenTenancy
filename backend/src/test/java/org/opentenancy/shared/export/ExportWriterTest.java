package org.opentenancy.shared.export;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

import org.dhatim.fastexcel.reader.CellType;
import org.dhatim.fastexcel.reader.ReadableWorkbook;
import org.dhatim.fastexcel.reader.Row;
import org.junit.jupiter.api.Test;

/** Excel and CSV files of exports (requirement 069). */
class ExportWriterTest {

    private static final ExportTable TABLE = ExportTable.builder("Mietenliste")
            .filter("Liegenschaft: Lindenhof")
            .column("Mietvertrag", ExportTable.Type.TEXT)
            .column("Kaltmiete", ExportTable.Type.AMOUNT)
            .column("Beginn", ExportTable.Type.DATE)
            .column("Quote", ExportTable.Type.PERCENT)
            .row("=HYPERLINK(\"x\")", new BigDecimal("1234.50"), LocalDate.parse("2026-12-03"), new BigDecimal("25.0"))
            .row("M-000002", new BigDecimal("-12.00"), null, null)
            .build();

    @Test
    void germanCsvWithDecimalCommaByteOrderMarkAndNoFormulas() {
        String csv = new String(ExportWriter.csv(TABLE, Locale.GERMAN), StandardCharsets.UTF_8);

        assertThat(csv).startsWith("﻿Mietvertrag;Kaltmiete;Beginn;Quote")
                .contains("'=HYPERLINK(\"\"x\"\")\";1234,50;03.12.2026;25")
                .contains("M-000002;-12,00;;");
    }

    @Test
    void englishCsvWithDecimalPoint() {
        String csv = new String(ExportWriter.csv(TABLE, Locale.ENGLISH), StandardCharsets.UTF_8);

        assertThat(csv).contains(";1234.50;03/12/2026;25");
    }

    @Test
    void excelWithTitleFiltersNumbersAndDates() throws IOException {
        byte[] excel = ExportWriter.excel(TABLE);

        try (ReadableWorkbook workbook = new ReadableWorkbook(new ByteArrayInputStream(excel));
                var rows = workbook.getFirstSheet().openStream()) {
            List<Row> all = rows.toList();
            assertThat(all.get(0).getCell(0).getText()).isEqualTo("Mietenliste");
            assertThat(all.get(1).getCell(0).getText()).isEqualTo("Liegenschaft: Lindenhof");
            Row header = all.get(2);
            assertThat(header.getCell(1).getText()).isEqualTo("Kaltmiete");
            Row first = all.get(3);
            // Text stays text, even when it looks like a formula.
            assertThat(first.getCell(0).getType()).isEqualTo(CellType.STRING);
            assertThat(first.getCell(0).getText()).isEqualTo("=HYPERLINK(\"x\")");
            assertThat(first.getCell(1).asNumber()).isEqualByComparingTo("1234.50");
            assertThat(first.getCell(2).asDate().toLocalDate()).isEqualTo(LocalDate.parse("2026-12-03"));
            // 25.0 % is stored as 0.25 with a percent format.
            assertThat(first.getCell(3).asNumber()).isEqualByComparingTo("0.250");
        }
    }

    @Test
    void sheetNamesFollowTheExcelRules() {
        assertThat(ExportWriter.sheetName("Soll und Ist: Mieten/Monat [2026]")).hasSizeLessThanOrEqualTo(31)
                .doesNotContain(":", "/", "[");
        assertThat(ExportWriter.sheetName(" ")).isEqualTo("Export");
    }
}
