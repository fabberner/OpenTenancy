package org.opentenancy.documents;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;

/**
 * The text recognition container (requirement 168, ADR-051): sends one file and gets its text. The container keeps
 * nothing; neither the file nor the text is logged here.
 */
@Component
class OcrClient {

    static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);
    /** A scan of 100 pages on a small machine; the container stops itself after the same time. */
    static final Duration READ_TIMEOUT = Duration.ofMinutes(11);

    /** The recognized text and the number of pages recognized. */
    record Result(String text, int pages) {

        @Override
        public String toString() {
            return "Result[pages=" + pages + ", redacted]";
        }
    }

    /** The container is not reachable or not ready: try again later without counting an attempt. */
    static final class Unavailable extends RuntimeException {

        Unavailable(Throwable cause) {
            super("OCR not reachable", cause);
        }
    }

    /** The container could not recognize this file (code of the container, e.g. ENCRYPTED, TIMEOUT). */
    static final class Failed extends RuntimeException {

        private final String code;

        Failed(String code) {
            super("OCR failed: " + code);
            this.code = code;
        }

        String code() {
            return code;
        }
    }

    private final String url;
    private final RestClient http;

    OcrClient(@Value("${app.ocr.url:}") String url) {
        this.url = url == null ? "" : StringUtils.trimTrailingCharacter(url.strip(), '/');
        HttpClient client = HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT)
                .followRedirects(HttpClient.Redirect.NEVER).build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(client);
        factory.setReadTimeout(READ_TIMEOUT);
        this.http = RestClient.builder().requestFactory(factory).build();
    }

    /** The address without slashes at its end; empty if none is set. */
    String url() {
        return url;
    }

    /** Whether this installation has text recognition (decision 446). */
    boolean available() {
        return !url.isEmpty();
    }

    Result recognize(byte[] content, String mimeType, int maxPages) {
        if (!available()) {
            throw new Unavailable(null);
        }
        try {
            JsonNode body = http.post().uri(URI.create(url + "/ocr?maxPages=" + maxPages))
                    .contentType(MediaType.parseMediaType(mimeType))
                    .body(content)
                    .retrieve()
                    .body(JsonNode.class);
            if (body == null) {
                throw new Failed("EMPTY_ANSWER");
            }
            return new Result(body.path("text").asString(""), body.path("pages").asInt(0));
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().value() == 503 || e.getStatusCode().value() == 502) {
                throw new Unavailable(e);
            }
            throw new Failed(code(e).orElse("HTTP_" + e.getStatusCode().value()));
        } catch (ResourceAccessException e) {
            throw new Unavailable(e);
        }
    }

    private static Optional<String> code(RestClientResponseException e) {
        try {
            JsonNode body = e.getResponseBodyAs(JsonNode.class);
            return body == null ? Optional.empty() : Optional.ofNullable(body.path("code").asString(null));
        } catch (RuntimeException _) {
            return Optional.empty();
        }
    }
}
