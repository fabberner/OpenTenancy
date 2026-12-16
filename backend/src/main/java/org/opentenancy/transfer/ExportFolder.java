package org.opentenancy.transfer;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * The folder of the automatic export (requirement 206, decision 585): set by the operator of the installation, never in
 * the application. A file appears under its name only once it is complete, so a program that synchronizes the folder
 * never picks up half an export.
 */
@Component
class ExportFolder {

    enum State {
        /** The installation has no folder. */
        NOT_SET,
        /** The folder does not exist, e.g. a drive that is not connected. */
        MISSING,
        NOT_WRITABLE,
        READY
    }

    /** Writes the export. */
    interface Content {
        void writeTo(OutputStream out) throws IOException;
    }

    private static final Logger LOG = LoggerFactory.getLogger(ExportFolder.class);
    private static final String PREFIX = "opentenancy-export-";
    private static final String ZIP = ".zip";
    private static final String PARTIAL = ".partial";
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd-HHmmss")
            .withZone(ZoneId.of("Europe/Berlin"));
    /** Files of an interrupted export are removed after this time. */
    private static final Duration ABANDONED = Duration.ofDays(1);

    private final Path directory;
    private final String label;

    ExportFolder(@Value("${app.export.directory:}") String directory, @Value("${app.export.label:}") String label) {
        this.directory = directory == null || directory.isBlank() ? null : Path.of(directory.strip());
        this.label = label == null || label.isBlank() ? null : label.strip();
    }

    State state() {
        if (directory == null) {
            return State.NOT_SET;
        }
        if (!Files.isDirectory(directory)) {
            return State.MISSING;
        }
        return Files.isWritable(directory) ? State.READY : State.NOT_WRITABLE;
    }

    /** The folder as the operator knows it; null without one. */
    String label() {
        return directory == null ? null : label;
    }

    /** Writes a new file named after the time and returns its name. */
    String write(Instant at, Content content) throws IOException {
        removeAbandoned(at);
        String name = freeName(at);
        Path partial = directory.resolve(name + PARTIAL);
        boolean complete = false;
        try {
            try (OutputStream out = Files.newOutputStream(partial, StandardOpenOption.CREATE_NEW,
                    StandardOpenOption.WRITE)) {
                content.writeTo(out);
            }
            move(partial, directory.resolve(name));
            complete = true;
            return name;
        } finally {
            if (!complete) {
                deleteQuietly(partial);
            }
        }
    }

    long size(String name) throws IOException {
        return Files.size(directory.resolve(name));
    }

    /** Deletes an earlier export; true when it is gone, also if somebody removed it before. */
    boolean delete(String name) {
        // Only a plain file name of an export: nothing outside the folder and no other file in it.
        if (!name.startsWith(PREFIX) || !name.endsWith(ZIP) || !Path.of(name).getFileName().toString().equals(name)) {
            return false;
        }
        return state() == State.READY && deleteQuietly(directory.resolve(name));
    }

    private String freeName(Instant at) {
        String base = PREFIX + TIME.format(at);
        String name = base + ZIP;
        for (int i = 2; Files.exists(directory.resolve(name)) || Files.exists(directory.resolve(name + PARTIAL)); i++) {
            name = base + "-" + i + ZIP;
        }
        return name;
    }

    private void removeAbandoned(Instant now) throws IOException {
        try (DirectoryStream<Path> files = Files.newDirectoryStream(directory, PREFIX + "*" + ZIP + PARTIAL)) {
            for (Path file : files) {
                if (Files.getLastModifiedTime(file).toInstant().isBefore(now.minus(ABANDONED))) {
                    deleteQuietly(file);
                }
            }
        }
    }

    private static void move(Path from, Path to) throws IOException {
        try {
            Files.move(from, to, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException _) {
            Files.move(from, to);
        }
    }

    private static boolean deleteQuietly(Path file) {
        try {
            Files.deleteIfExists(file);
            return true;
        } catch (IOException e) {
            LOG.warn("File of an automatic export not deleted: {}", e.getClass().getSimpleName());
            return false;
        }
    }
}
