package org.opentenancy.transfer;

import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

import net.lingala.zip4j.ZipFile;
import net.lingala.zip4j.exception.ZipException;
import net.lingala.zip4j.io.outputstream.ZipOutputStream;
import net.lingala.zip4j.model.FileHeader;
import net.lingala.zip4j.model.ZipParameters;
import net.lingala.zip4j.model.enums.AesKeyStrength;
import net.lingala.zip4j.model.enums.CompressionLevel;
import net.lingala.zip4j.model.enums.EncryptionMethod;

/**
 * An export protected with a password (ADR-063): a ZIP with AES-256 that holds the export as its only entry. The
 * encryption of ZIP files leaves the names of the entries readable, and the names of documents often name tenants;
 * the ZIP around them hides them.
 */
final class EncryptedZip {

    /** The only entry: the export itself. */
    static final String ENTRY = "opentenancy-export.zip";

    /** Writes the content of the entry. */
    interface Content {
        void writeTo(OutputStream out) throws IOException;
    }

    private EncryptedZip() {
    }

    static void write(OutputStream target, String password, Content content) throws IOException {
        try (ZipOutputStream zip = new ZipOutputStream(target, password.toCharArray())) {
            ZipParameters parameters = new ZipParameters();
            parameters.setFileNameInZip(ENTRY);
            parameters.setEncryptFiles(true);
            parameters.setEncryptionMethod(EncryptionMethod.AES);
            parameters.setAesKeyStrength(AesKeyStrength.KEY_STRENGTH_256);
            // The export is compressed already.
            parameters.setCompressionLevel(CompressionLevel.FASTEST);
            zip.putNextEntry(parameters);
            content.writeTo(new Uncloseable(zip));
            zip.closeEntry();
        }
    }

    /** Whether the file is an export protected with a password; false for every other file. */
    static boolean matches(Path file) {
        try (ZipFile zip = new ZipFile(file.toFile())) {
            return entry(zip).isPresent();
        } catch (IOException _) {
            return false;
        }
    }

    /** Writes the export inside to the target; false if the password is wrong. */
    static boolean decrypt(Path file, String password, Path target) throws IOException {
        try (ZipFile zip = new ZipFile(file.toFile(), password.toCharArray());
                InputStream in = zip.getInputStream(entry(zip).orElseThrow());
                OutputStream out = Files.newOutputStream(target)) {
            in.transferTo(out);
            return true;
        } catch (ZipException e) {
            if (e.getType() == ZipException.Type.WRONG_PASSWORD) {
                return false;
            }
            throw e;
        }
    }

    private static Optional<FileHeader> entry(ZipFile zip) throws ZipException {
        return Optional.ofNullable(zip.getFileHeader(ENTRY)).filter(FileHeader::isEncrypted);
    }

    /** The writer of the content closes its own stream, not the ZIP around it. */
    private static final class Uncloseable extends FilterOutputStream {

        Uncloseable(OutputStream out) {
            super(out);
        }

        @Override
        public void write(byte[] bytes, int offset, int length) throws IOException {
            out.write(bytes, offset, length);
        }

        @Override
        public void close() throws IOException {
            flush();
        }
    }
}
