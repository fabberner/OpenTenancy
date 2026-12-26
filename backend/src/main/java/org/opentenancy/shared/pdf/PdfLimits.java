package org.opentenancy.shared.pdf;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.zip.Inflater;
import java.util.zip.InflaterInputStream;

/**
 * Refuses PDFs whose compressed streams unpack to far more than documents need. PDFBox unpacks a stream completely in
 * memory, so a small file could otherwise use up the memory of the application. Every stream is unpacked once here,
 * piece by piece and without keeping it.
 */
public final class PdfLimits {

    /** A page scanned in colour at 600 dpi has about 105 MB. */
    static final long MAX_STREAM = 150L * 1024 * 1024;
    static final long MAX_TOTAL = 2048L * 1024 * 1024;
    /** Filters can be stacked; deeper stacks do not occur in documents. */
    private static final int MAX_LAYERS = 3;
    private static final byte[] STREAM = {'s', 't', 'r', 'e', 'a', 'm'};

    private PdfLimits() {
    }

    /** Thrown for a PDF that unpacks to too much. */
    public static final class TooLargeException extends IOException {

        TooLargeException() {
            super("The PDF unpacks to too much data");
        }
    }

    public static void check(byte[] pdf) throws TooLargeException {
        check(pdf, MAX_STREAM, MAX_TOTAL);
    }

    static void check(byte[] pdf, long maxStream, long maxTotal) throws TooLargeException {
        long total = 0;
        for (int at = next(pdf, 0); at >= 0; at = next(pdf, at)) {
            for (int layers = 1; layers <= MAX_LAYERS; layers++) {
                long size = unpacked(pdf, at, layers, maxStream);
                total += size;
                if (size > maxStream || total > maxTotal) {
                    throw new TooLargeException();
                }
                if (size == 0) {
                    break;
                }
            }
        }
    }

    /** The start of the data of the next stream from {@code from} on, or -1. */
    private static int next(byte[] pdf, int from) {
        for (int i = Math.max(from, 3); i + STREAM.length < pdf.length; i++) {
            if (pdf[i] == 's' && matches(pdf, i) && !(pdf[i - 1] == 'd' && pdf[i - 2] == 'n' && pdf[i - 3] == 'e')) {
                int data = i + STREAM.length;
                while (data < pdf.length && (pdf[data] == ' ' || pdf[data] == '\r' || pdf[data] == '\n')) {
                    data++;
                }
                return data;
            }
        }
        return -1;
    }

    private static boolean matches(byte[] pdf, int at) {
        for (int i = 1; i < STREAM.length; i++) {
            if (pdf[at + i] != STREAM[i]) {
                return false;
            }
        }
        return true;
    }

    /** Bytes after unpacking {@code layers} times, counted up to just above the limit; 0 if not packed that often. */
    private static long unpacked(byte[] pdf, int at, int layers, long limit) {
        Inflater[] inflaters = new Inflater[layers];
        InputStream in = new ByteArrayInputStream(pdf, at, pdf.length - at);
        for (int i = 0; i < layers; i++) {
            inflaters[i] = new Inflater();
            in = new InflaterInputStream(in, inflaters[i], 8192);
        }
        long size = 0;
        byte[] buffer = new byte[64 * 1024];
        try (InputStream data = in) {
            for (int read = data.read(buffer); read >= 0 && size <= limit; read = data.read(buffer)) {
                size += read;
            }
        } catch (IOException _) {
            // Not packed (this often), or damaged: what came out until then counts.
        } finally {
            for (Inflater inflater : inflaters) {
                inflater.end();
            }
        }
        return size;
    }
}
