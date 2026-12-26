package org.opentenancy.shared.importing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.opentenancy.shared.api.FieldValidationException;
import org.junit.jupiter.api.Test;

/** Excel files that would need far more memory than their size suggests are refused before they are read. */
class ExcelLimitsTest {

    @Test
    void acceptsAWrittenTable() throws IOException {
        ImportTable table = new ImportTable(List.of("Name", "Area"), List.of(List.of("WE 01", "72.5")));
        byte[] file = table.toExcel("Units");

        assertThatCode(() -> ExcelLimits.check(file)).doesNotThrowAnyException();
        assertThat(ImportTable.read(file).rows()).containsExactly(List.of("WE 01", "72.5"));
    }

    @Test
    void refusesACellFarToTheRight() throws IOException {
        byte[] file = zip("<sheet><c r=\"ZZZZZZ1\"/></sheet>".getBytes(StandardCharsets.UTF_8));

        assertThatThrownBy(() -> ExcelLimits.check(file)).isInstanceOf(IOException.class);
        assertThatThrownBy(() -> ImportTable.read(file)).isInstanceOf(FieldValidationException.class);
    }

    @Test
    void refusesPartsThatUnpackToTooMuch() throws IOException {
        byte[] file = zip(new byte[ExcelLimits.MAX_UNPACKED + 1]);

        assertThat(file.length).isLessThan(1024 * 1024);
        assertThatThrownBy(() -> ExcelLimits.check(file)).isInstanceOf(IOException.class);
    }

    @Test
    void readsTheColumnOfAnAddress() {
        assertThat(ExcelLimits.column("A1")).isEqualTo(1);
        assertThat(ExcelLimits.column("AB12")).isEqualTo(28);
        assertThat(ExcelLimits.column(null)).isZero();
        assertThat(ExcelLimits.column("ZZZZZZZZZZZZZZ1")).isGreaterThan(ExcelLimits.MAX_COLUMNS);
    }

    private static byte[] zip(byte[] content) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            zip.putNextEntry(new ZipEntry("xl/worksheets/sheet1.xml"));
            zip.write(content);
            zip.closeEntry();
        }
        return out.toByteArray();
    }
}
