package org.opentenancy.paperless;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.UnaryOperator;

import org.opentenancy.shared.http.ResponseLimit;
import org.opentenancy.shared.security.OutboundAddresses;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.http.client.MultipartBodyBuilder;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Talks to a Paperless-ngx 3.x over its REST API (requirement 163, ADR-050): API version 10 in the {@code Accept}
 * header, the token in {@code Authorization}, no redirects, short timeouts. Errors become a {@link PaperlessProblem}
 * without the response body, which could echo anything.
 */
@Component
class PaperlessClient {

    /** The API version requested; Paperless-ngx 3.x serves 9 and 10. */
    static final int API_VERSION = 10;
    /** The oldest API version accepted (Paperless-ngx 3.0 dropped everything below 9). */
    static final int MIN_API_VERSION = 9;

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);
    private static final long MAX_RESPONSE_BYTES = 50L * 1024 * 1024;
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(30);

    /** Where Paperless runs and how to sign in; the token is the decrypted API token. */
    record Endpoint(String baseUrl, String token) {

        @Override
        public String toString() {
            return "Endpoint[redacted]";
        }
    }

    /** What the connection check found. */
    record ServerInfo(int apiVersion, String serverVersion) {
    }

    private final RestClient http;
    private final ObjectMapper json;
    private final OutboundAddresses outbound;

    PaperlessClient(ObjectMapper json, OutboundAddresses outbound) {
        this.json = json;
        this.outbound = outbound;
        HttpClient client = HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT)
                .followRedirects(HttpClient.Redirect.NEVER).build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(client);
        factory.setReadTimeout(READ_TIMEOUT);
        this.http = RestClient.builder().requestFactory(factory)
                .requestInterceptor(new ResponseLimit(MAX_RESPONSE_BYTES)).build();
    }

    /** Signs in and reads the API version; refuses servers that are not Paperless-ngx 3.x. */
    ServerInfo check(Endpoint endpoint) {
        ResponseEntity<String> response = send(endpoint, HttpMethod.GET, "/api/ui_settings/", null, null,
                String.class);
        return serverInfo(response.getHeaders());
    }

    /** The ID of the tag with this name (case-insensitive), if Paperless has one. */
    Optional<Long> tagId(Endpoint endpoint, String name) {
        JsonNode page = getJson(endpoint, "/api/tags/", b -> b.queryParam("name__iexact", name));
        for (JsonNode tag : page.path("results")) {
            if (tag.path("name").asString("").equalsIgnoreCase(name)) {
                return Optional.of(tag.path("id").asLong());
            }
        }
        return Optional.empty();
    }

    /** Creates a tag and returns its ID. */
    long createTag(Endpoint endpoint, String name) {
        ObjectNode body = json.createObjectNode();
        body.put("name", name);
        body.put("matching_algorithm", 0);
        return parse(send(endpoint, HttpMethod.POST, "/api/tags/", null, body, String.class).getBody())
                .path("id").asLong();
    }

    /** The number of documents carrying the tag. */
    int countTagged(Endpoint endpoint, long tagId) {
        return countTagged(endpoint, tagId, null);
    }

    /** The number of documents carrying the tag but not {@code withoutTag} (optional). */
    int countTagged(Endpoint endpoint, long tagId, Long withoutTag) {
        JsonNode page = getJson(endpoint, "/api/documents/", b -> without(b.queryParam("tags__id__all", tagId)
                .queryParam("page_size", 1).queryParam("fields", "id"), withoutTag));
        return page.path("count").asInt();
    }

    /**
     * A page (from 1) of the documents with the tag and without {@code withoutTag} (optional), newest first; the
     * title filter is optional.
     */
    JsonNode taggedDocuments(Endpoint endpoint, long tagId, Long withoutTag, int page, int size, String title) {
        return getJson(endpoint, "/api/documents/", b -> {
            UriComponentsBuilder query = without(b.queryParam("tags__id__all", tagId).queryParam("page", page)
                    .queryParam("page_size", size).queryParam("ordering", "-id"), withoutTag);
            return title == null || title.isBlank() ? query : query.queryParam("title__icontains", title.strip());
        });
    }

    private static UriComponentsBuilder without(UriComponentsBuilder query, Long tag) {
        return tag == null ? query : query.queryParam("tags__id__none", tag);
    }

    /** One document with its metadata. */
    JsonNode document(Endpoint endpoint, long id) {
        return getJson(endpoint, "/api/documents/" + id + "/", null);
    }

    /** The names of tags, correspondents, document types or custom fields by ID (first 1000). */
    Map<Long, JsonNode> objects(Endpoint endpoint, String kind) {
        JsonNode page = getJson(endpoint, "/api/" + kind + "/", b -> b.queryParam("page_size", 1000));
        Map<Long, JsonNode> result = new LinkedHashMap<>();
        page.path("results").forEach(o -> result.put(o.path("id").asLong(), o));
        return result;
    }

    /** The file: the archived version (PDF/A with text) when Paperless made one, otherwise the original. */
    Download download(Endpoint endpoint, long id) {
        ResponseEntity<byte[]> response = send(endpoint, HttpMethod.GET, "/api/documents/" + id + "/download/", null,
                null, byte[].class);
        byte[] body = response.getBody() == null ? new byte[0] : response.getBody();
        MediaType type = response.getHeaders().getContentType();
        String name = response.getHeaders().getContentDisposition().getFilename();
        return new Download(name, type == null ? MediaType.APPLICATION_OCTET_STREAM_VALUE : type.toString(), body);
    }

    /** The small preview picture Paperless made. */
    Download thumbnail(Endpoint endpoint, long id) {
        ResponseEntity<byte[]> response = send(endpoint, HttpMethod.GET, "/api/documents/" + id + "/thumb/", null,
                null, byte[].class);
        MediaType type = response.getHeaders().getContentType();
        return new Download(null, type == null ? "image/webp" : type.toString(),
                response.getBody() == null ? new byte[0] : response.getBody());
    }

    /** Adds and removes tags of a document (bulk edit "modify_tags"; Paperless runs it right away or queued). */
    void modifyTags(Endpoint endpoint, long documentId, List<Long> add, List<Long> remove) {
        ObjectNode body = json.createObjectNode();
        body.putArray("documents").add(documentId);
        body.put("method", "modify_tags");
        ObjectNode parameters = body.putObject("parameters");
        add.forEach(parameters.putArray("add_tags")::add);
        remove.forEach(parameters.putArray("remove_tags")::add);
        send(endpoint, HttpMethod.POST, "/api/documents/bulk_edit/", null, body, String.class);
    }

    /** A file to upload with its metadata (requirement 169); names and titles can contain personal data. */
    record Upload(String fileName, String contentType, byte[] content, String title, LocalDate created,
            List<Long> tags, Long correspondent, Long documentType) {

        @Override
        public String toString() {
            return "Upload[size=" + content.length + ", redacted]";
        }
    }

    /** The state of a consumption task: PENDING, STARTED, SUCCESS or FAILURE, with the new document or the reason. */
    record Task(String status, Long documentId, String result) {

        boolean finished() {
            return "SUCCESS".equals(status) || "FAILURE".equals(status);
        }

        /** Paperless refuses a file it has already ("It is a duplicate of …"). */
        boolean duplicate() {
            return result != null && result.toLowerCase(Locale.ROOT).contains("duplicate");
        }
    }

    /** Hands a file to Paperless for consumption (post_document); returns the ID of the task. */
    String upload(Endpoint endpoint, Upload upload) {
        MultipartBodyBuilder parts = new MultipartBodyBuilder();
        parts.part("document", new ByteArrayResource(upload.content()) {
            @Override
            public String getFilename() {
                return upload.fileName();
            }
        }).contentType(MediaType.parseMediaType(upload.contentType()));
        parts.part("title", upload.title());
        if (upload.created() != null) {
            parts.part("created", upload.created().toString());
        }
        upload.tags().forEach(tag -> parts.part("tags", String.valueOf(tag)));
        if (upload.correspondent() != null) {
            parts.part("correspondent", String.valueOf(upload.correspondent()));
        }
        if (upload.documentType() != null) {
            parts.part("document_type", String.valueOf(upload.documentType()));
        }
        reachable(endpoint);
        try {
            String body = http.post().uri(URI.create(endpoint.baseUrl() + "/api/documents/post_document/"))
                    .header(HttpHeaders.ACCEPT, "application/json; version=" + API_VERSION)
                    .header(HttpHeaders.AUTHORIZATION, "Token " + endpoint.token())
                    .contentType(MediaType.MULTIPART_FORM_DATA)
                    .body(parts.build())
                    .retrieve().body(String.class);
            JsonNode task = parse(body);
            String id = task.isString() ? task.asString() : task.path("task_id").asString(null);
            if (id == null || id.isBlank()) {
                throw new PaperlessProblem(PaperlessProblem.Kind.OTHER);
            }
            return id;
        } catch (RestClientResponseException e) {
            throw new PaperlessProblem(kind(e.getStatusCode()));
        } catch (RestClientException | IllegalArgumentException _) {
            throw new PaperlessProblem(PaperlessProblem.Kind.CONNECTION);
        }
    }

    /** The state of a task; empty while Paperless does not know it (yet). */
    Optional<Task> task(Endpoint endpoint, String taskId) {
        JsonNode found = getJson(endpoint, "/api/tasks/", b -> b.queryParam("task_id", taskId));
        JsonNode task = found.isArray() ? found.path(0) : found.path("results").path(0);
        if (task.isMissingNode() || task.isNull()) {
            return Optional.empty();
        }
        String related = task.path("related_document").isNull() ? null
                : task.path("related_document").asString(null);
        Long documentId = related == null || related.isBlank() || !related.matches("\\d+") ? null
                : Long.valueOf(related);
        return Optional.of(new Task(task.path("status").asString(""), documentId,
                task.path("result").isNull() ? null : task.path("result").asString(null)));
    }

    /** The document whose original file has this MD5 checksum, if Paperless has one. */
    Optional<Long> documentByChecksum(Endpoint endpoint, String md5) {
        JsonNode page = getJson(endpoint, "/api/documents/", b -> b.queryParam("checksum__iexact", md5)
                .queryParam("page_size", 1).queryParam("fields", "id"));
        JsonNode first = page.path("results").path(0);
        return first.isMissingNode() ? Optional.empty() : Optional.of(first.path("id").asLong());
    }

    /** Sets values of custom fields of a document (field ID → value); other fields stay. */
    void setCustomFields(Endpoint endpoint, long documentId, Map<Long, String> values) {
        JsonNode document = document(endpoint, documentId);
        ObjectNode body = json.createObjectNode();
        var fields = body.putArray("custom_fields");
        Map<Long, String> merged = new LinkedHashMap<>();
        document.path("custom_fields").forEach(f -> merged.put(f.path("field").asLong(),
                f.path("value").isNull() ? null : f.path("value").asString(null)));
        merged.putAll(values);
        merged.forEach((field, value) -> {
            ObjectNode entry = fields.addObject();
            entry.put("field", field);
            entry.put("value", value);
        });
        send(endpoint, HttpMethod.PATCH, "/api/documents/" + documentId + "/", null, body, String.class);
    }

    /** A downloaded file; the name comes from Paperless and can contain personal data. */
    record Download(String fileName, String contentType, byte[] content) {

        @Override
        public String toString() {
            return "Download[size=" + content.length + ", redacted]";
        }
    }

    JsonNode getJson(Endpoint endpoint, String path, UnaryOperator<UriComponentsBuilder> query) {
        return parse(send(endpoint, HttpMethod.GET, path, query, null, String.class).getBody());
    }

    private JsonNode parse(String body) {
        try {
            return json.readTree(body == null ? "{}" : body);
        } catch (RuntimeException _) {
            throw new PaperlessProblem(PaperlessProblem.Kind.OTHER);
        }
    }

    private <T> ResponseEntity<T> send(Endpoint endpoint, HttpMethod method, String path,
            UnaryOperator<UriComponentsBuilder> query, Object body, Class<T> type) {
        reachable(endpoint);
        try {
            UriComponentsBuilder builder = UriComponentsBuilder.fromUriString(endpoint.baseUrl() + path);
            if (query != null) {
                builder = query.apply(builder);
            }
            URI uri = builder.encode().build().toUri();
            RestClient.RequestBodySpec request = http.method(method).uri(uri)
                    .header(HttpHeaders.ACCEPT, "application/json; version=" + API_VERSION)
                    .header(HttpHeaders.AUTHORIZATION, "Token " + endpoint.token());
            if (body != null) {
                request = request.contentType(MediaType.APPLICATION_JSON).body(json.writeValueAsString(body));
            }
            ResponseEntity<T> response = request.retrieve().toEntity(type);
            if (response.getStatusCode().is3xxRedirection()) {
                // A login page or another host: not the API.
                throw new PaperlessProblem(PaperlessProblem.Kind.VERSION);
            }
            serverInfo(response.getHeaders());
            return response;
        } catch (RestClientResponseException e) {
            throw new PaperlessProblem(kind(e.getStatusCode()));
        } catch (RestClientException | IllegalArgumentException _) {
            throw new PaperlessProblem(PaperlessProblem.Kind.CONNECTION);
        }
    }

    /** The address may have been saved before requirement 188 or resolve differently now (decision 548). */
    private void reachable(Endpoint endpoint) {
        if (!outbound.allowed(URI.create(endpoint.baseUrl()).getHost())) {
            throw new PaperlessProblem(PaperlessProblem.Kind.CONNECTION);
        }
    }

    private static PaperlessProblem.Kind kind(HttpStatusCode status) {
        if (status.value() == 401 || status.value() == 403) {
            return PaperlessProblem.Kind.AUTHENTICATION;
        }
        if (status.value() == 404) {
            return PaperlessProblem.Kind.NOT_FOUND;
        }
        if (status.value() == 406) {
            // Paperless refuses the requested API version: older than 3.x or newer without version 10.
            return PaperlessProblem.Kind.VERSION;
        }
        return PaperlessProblem.Kind.OTHER;
    }

    private static ServerInfo serverInfo(HttpHeaders headers) {
        String api = headers.getFirst("X-Api-Version");
        int version;
        try {
            version = api == null ? 0 : Integer.parseInt(api.strip());
        } catch (NumberFormatException _) {
            version = 0;
        }
        if (version < MIN_API_VERSION) {
            throw new PaperlessProblem(PaperlessProblem.Kind.VERSION);
        }
        String server = headers.getFirst("X-Version");
        return new ServerInfo(version, server == null ? null : server.strip());
    }
}
