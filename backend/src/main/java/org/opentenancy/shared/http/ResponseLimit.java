package org.opentenancy.shared.http;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpRequest;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;

/**
 * Ends reading the response of another server after a number of bytes, counted after decompression. The client then
 * reports a {@link org.springframework.web.client.RestClientException}, as for a broken connection.
 */
public record ResponseLimit(long maxBytes) implements ClientHttpRequestInterceptor {

    @Override
    public ClientHttpResponse intercept(HttpRequest request, byte[] body, ClientHttpRequestExecution execution)
            throws IOException {
        return new Limited(execution.execute(request, body), maxBytes);
    }

    /** The stream, failing with an {@link IOException} after {@code maxBytes}. */
    public static InputStream limit(InputStream in, long maxBytes) {
        return new LimitedStream(in, maxBytes);
    }

    private static final class Limited implements ClientHttpResponse {

        private final ClientHttpResponse response;
        private final long maxBytes;
        private InputStream limited;

        Limited(ClientHttpResponse response, long maxBytes) {
            this.response = response;
            this.maxBytes = maxBytes;
        }

        @Override
        public InputStream getBody() throws IOException {
            if (limited == null) {
                limited = limit(response.getBody(), maxBytes);
            }
            return limited;
        }

        @Override
        public HttpStatusCode getStatusCode() throws IOException {
            return response.getStatusCode();
        }

        @Override
        public String getStatusText() throws IOException {
            return response.getStatusText();
        }

        @Override
        public HttpHeaders getHeaders() {
            return response.getHeaders();
        }

        @Override
        public void close() {
            response.close();
        }
    }

    private static final class LimitedStream extends FilterInputStream {

        private long left;

        LimitedStream(InputStream in, long maxBytes) {
            super(in);
            this.left = maxBytes;
        }

        @Override
        public int read() throws IOException {
            int value = super.read();
            if (value >= 0) {
                count(1);
            }
            return value;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            int read = super.read(buffer, offset, length);
            if (read > 0) {
                count(read);
            }
            return read;
        }

        @Override
        public boolean markSupported() {
            return false;
        }

        private void count(int read) throws IOException {
            left -= read;
            if (left < 0) {
                throw new IOException("Response too large");
            }
        }
    }
}
