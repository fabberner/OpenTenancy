package org.opentenancy.shared.importing;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Collections;

import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipFile;
import org.apache.commons.compress.utils.SeekableInMemoryByteChannel;

/**
 * Refuses Excel files that would need far more memory than their size suggests, before the reader opens them: the
 * reader unpacks texts completely and reserves room for every column up to the address of a cell.
 */
final class ExcelLimits {

    /** Unpacked size of all parts; a full import (5,000 rows) has a few megabytes. */
    static final int MAX_UNPACKED = 100 * 1024 * 1024;
    static final int MAX_ENTRIES = 1000;
    /** Columns of a sheet that are read; the imports have fewer than 100. */
    static final int MAX_COLUMNS = 500;

    private ExcelLimits() {
    }

    /** Throws an {@link IOException} if the file is too large when unpacked or has a cell too far to the right. */
    static void check(byte[] content) throws IOException {
        long left = MAX_UNPACKED;
        int entries = 0;
        // Opened like the Excel reader does, so that both see the same parts.
        try (ZipFile zip = ZipFile.builder().setSeekableByteChannel(new SeekableInMemoryByteChannel(content)).get()) {
            for (ZipArchiveEntry entry : Collections.list(zip.getEntries())) {
                byte[] part;
                try (InputStream in = zip.getInputStream(entry)) {
                    part = read(in, left);
                }
                left -= part.length;
                entries++;
                if (entries > MAX_ENTRIES) {
                    throw new IOException("Too many parts");
                }
                checkCells(part);
            }
        }
    }

    private static byte[] read(InputStream zip, long left) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[64 * 1024];
        for (int read = zip.read(buffer); read >= 0; read = zip.read(buffer)) {
            if (out.size() + (long) read > left) {
                throw new IOException("Unpacked too large");
            }
            out.write(buffer, 0, read);
        }
        return out.toByteArray();
    }

    /** The addresses of the cells ({@code <c r="AB12">}); a part that is no XML has none. */
    private static void checkCells(byte[] part) throws IOException {
        XMLInputFactory factory = XMLInputFactory.newDefaultFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        try {
            XMLStreamReader reader = factory.createXMLStreamReader(new ByteArrayInputStream(part));
            while (reader.hasNext()) {
                if (reader.next() == XMLStreamConstants.START_ELEMENT && "c".equals(reader.getLocalName())
                        && column(reader.getAttributeValue(null, "r")) > MAX_COLUMNS) {
                    throw new IOException("Too many columns");
                }
            }
        } catch (XMLStreamException _) {
            // Pictures and settings; the reader itself reports a damaged sheet.
        }
    }

    /** The column of a cell address, 1 for A; 0 without an address. */
    static int column(String address) {
        int column = 0;
        for (int i = 0; address != null && i < address.length() && column <= MAX_COLUMNS; i++) {
            char c = Character.toUpperCase(address.charAt(i));
            if (c < 'A' || c > 'Z') {
                break;
            }
            column = column * 26 + c - 'A' + 1;
        }
        return column;
    }
}
