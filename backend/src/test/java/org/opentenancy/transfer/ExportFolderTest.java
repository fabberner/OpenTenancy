package org.opentenancy.transfer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.opentenancy.transfer.ExportFolder.State;

/** The folder of the automatic export (requirement 206). */
class ExportFolderTest {

    private static final Instant AT = Instant.parse("2026-12-13T04:00:00Z");

    @TempDir
    private Path directory;

    @Test
    void theStateTellsWhatIsWrong() {
        assertThat(new ExportFolder("", "").state()).isEqualTo(State.NOT_SET);
        assertThat(new ExportFolder("", "").label()).isNull();
        assertThat(new ExportFolder(directory.resolve("gone").toString(), "/mnt/cloud").state())
                .isEqualTo(State.MISSING);
        assertThat(folder().state()).isEqualTo(State.READY);
        assertThat(folder().label()).isEqualTo("/mnt/cloud");
    }

    @Test
    void aFileAppearsOnlyWhenItIsComplete() throws IOException {
        String name = folder().write(AT, out -> {
            out.write(1);
            assertThat(directory.resolve("opentenancy-export-2026-12-13-050000.zip")).doesNotExist();
        });

        assertThat(name).isEqualTo("opentenancy-export-2026-12-13-050000.zip");
        assertThat(directory.resolve(name)).hasBinaryContent(new byte[] {1});
        assertThat(folder().size(name)).isEqualTo(1);
    }

    @Test
    void twoExportsInTheSameSecondKeepTheirFiles() throws IOException {
        assertThat(folder().write(AT, out -> out.write(1))).isNotEqualTo(folder().write(AT, out -> out.write(2)));
    }

    @Test
    void aFailedExportLeavesNothingBehind() throws IOException {
        ExportFolder folder = folder();

        assertThatThrownBy(() -> folder.write(AT, _ -> {
            throw new IOException("disk full");
        })).isInstanceOf(IOException.class);
        assertThat(directory).isEmptyDirectory();
    }

    @Test
    void filesOfAnInterruptedExportAreRemovedAfterADay() throws IOException {
        Path old = Files.createFile(directory.resolve("opentenancy-export-2026-12-01-050000.zip.partial"));
        Files.setLastModifiedTime(old, FileTime.from(AT.minus(Duration.ofDays(2))));
        Path running = Files.createFile(directory.resolve("opentenancy-export-2026-12-13-045900.zip.partial"));
        Files.setLastModifiedTime(running, FileTime.from(AT.minusSeconds(60)));

        folder().write(AT, out -> out.write(1));

        assertThat(old).doesNotExist();
        assertThat(running).exists();
    }

    @Test
    void onlyExportsInTheFolderAreDeleted() throws IOException {
        Path other = Files.createFile(directory.resolve("photos.zip"));
        String name = folder().write(AT, out -> out.write(1));

        assertThat(folder().delete("photos.zip")).isFalse();
        assertThat(folder().delete("opentenancy-export-/../photos.zip")).isFalse();
        assertThat(other).exists();
        assertThat(folder().delete(name)).isTrue();
        assertThat(directory.resolve(name)).doesNotExist();
        // Removed by somebody else before: gone as well.
        assertThat(folder().delete(name)).isTrue();
    }

    private ExportFolder folder() {
        return new ExportFolder(directory.toString(), "/mnt/cloud");
    }
}
