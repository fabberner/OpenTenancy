package org.opentenancy.documents;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Stores file contents as files below one folder (desktop app, requirement 100, ADR-041). The keys are those of the
 * S3 storage ({@code <organization>/<random UUID>[suffix]}), so file names never contain names of persons. A file is
 * written to a temporary name first and then moved, so a crash never leaves half a document.
 */
class FileSystemDocumentStorage implements DocumentStorage {

    /** Keys as {@link DocumentService} creates them; everything else (e.g. "..") is refused. */
    private static final Pattern KEY = Pattern.compile("\\d+/[A-Za-z0-9][A-Za-z0-9._-]*");

    private final Path root;

    FileSystemDocumentStorage(Path root) {
        this.root = root.toAbsolutePath().normalize();
        try {
            Files.createDirectories(this.root);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not create the document folder", e);
        }
    }

    @Override
    public void put(String key, InputStream content, long length, String contentType) {
        Path target = path(key);
        try {
            Files.createDirectories(target.getParent());
            Path temporary = Files.createTempFile(target.getParent(), ".upload-", ".tmp");
            try {
                long copied = Files.copy(content, temporary, StandardCopyOption.REPLACE_EXISTING);
                if (copied != length) {
                    throw new IOException("Expected " + length + " bytes, got " + copied);
                }
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } finally {
                Files.deleteIfExists(temporary);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Could not store a document", e);
        }
    }

    @Override
    public InputStream get(String key) {
        return find(key).orElseThrow(() -> new UncheckedIOException(new NoSuchFileException("document")));
    }

    @Override
    public Optional<InputStream> find(String key) {
        try {
            return Optional.of(Files.newInputStream(path(key)));
        } catch (NoSuchFileException _) {
            return Optional.empty();
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read a document", e);
        }
    }

    @Override
    public void delete(String key) {
        try {
            Files.deleteIfExists(path(key));
        } catch (IOException e) {
            throw new UncheckedIOException("Could not delete a document", e);
        }
    }

    private Path path(String key) {
        if (key == null || !KEY.matcher(key).matches()) {
            throw new IllegalArgumentException("Invalid document key");
        }
        Path path = root.resolve(key).normalize();
        if (!path.startsWith(root)) {
            throw new IllegalArgumentException("Invalid document key");
        }
        return path;
    }
}
