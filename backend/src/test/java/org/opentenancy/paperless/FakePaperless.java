package org.opentenancy.paperless;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * A Paperless-ngx 3.x for tests (ADR-050): the endpoints OpenTenancy uses, in memory, with a fixed token. Records the
 * requests it served, so tests can check what was written.
 */
final class FakePaperless implements AutoCloseable {

    static final String TOKEN = "paperless-test-token";

    record Doc(long id, String title, String created, String added, Long correspondent, Long documentType,
            List<Long> tags, Map<Long, Object> customFields, String originalFileName, boolean archived,
            byte[] content) {
    }

    private final HttpServer server;
    private final ObjectMapper json = new ObjectMapper();
    private final AtomicLong ids = new AtomicLong(100);
    final Map<Long, String> tags = new LinkedHashMap<>();
    final Map<Long, String> correspondents = new LinkedHashMap<>();
    final Map<Long, String> documentTypes = new LinkedHashMap<>();
    final Map<Long, String[]> customFields = new LinkedHashMap<>();
    final Map<Long, Doc> documents = new LinkedHashMap<>();
    final List<String> requests = new CopyOnWriteArrayList<>();
    /** Files sent with post_document (requirement 169), in order. */
    final List<Upload> uploads = new CopyOnWriteArrayList<>();
    /** Consumption tasks: ID → [status, document ID or null, result]. */
    final Map<String, Object[]> tasks = new LinkedHashMap<>();
    /** When false, uploads stay PENDING until the test finishes them. */
    volatile boolean consumeAtOnce = true;
    volatile int apiVersion = 10;

    /** A file sent to Paperless: the form fields and the file. */
    record Upload(String fileName, String contentType, byte[] content, Map<String, List<String>> fields) {

        String field(String name) {
            List<String> values = fields.get(name);
            return values == null || values.isEmpty() ? null : values.getFirst();
        }

        List<Long> tags() {
            return fields.getOrDefault("tags", List.of()).stream().map(Long::valueOf).toList();
        }
    }

    FakePaperless() {
        try {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        server.createContext("/", this::handle);
        server.start();
    }

    String url() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    long tag(String name) {
        long id = ids.incrementAndGet();
        tags.put(id, name);
        return id;
    }

    long correspondent(String name) {
        long id = ids.incrementAndGet();
        correspondents.put(id, name);
        return id;
    }

    long documentType(String name) {
        long id = ids.incrementAndGet();
        documentTypes.put(id, name);
        return id;
    }

    long customField(String name, String dataType) {
        long id = ids.incrementAndGet();
        customFields.put(id, new String[] {name, dataType});
        return id;
    }

    Doc document(String title, String created, Long correspondent, Long documentType, List<Long> tagIds,
            Map<Long, Object> fields, byte[] content) {
        long id = ids.incrementAndGet();
        Doc doc = new Doc(id, title, created, created + "T09:00:00Z", correspondent, documentType,
                new ArrayList<>(tagIds), new LinkedHashMap<>(fields), title + ".pdf", true, content);
        documents.put(id, doc);
        return doc;
    }

    Long tagId(String name) {
        return tags.entrySet().stream().filter(e -> e.getValue().equalsIgnoreCase(name)).map(Map.Entry::getKey)
                .findFirst().orElse(null);
    }

    @Override
    public void close() {
        server.stop(0);
    }

    private void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            String method = exchange.getRequestMethod();
            String path = exchange.getRequestURI().getPath();
            Map<String, String> query = query(exchange.getRequestURI().getRawQuery());
            requests.add(method + " " + path + (exchange.getRequestURI().getRawQuery() == null ? ""
                    : "?" + exchange.getRequestURI().getRawQuery()));
            if (!("Token " + TOKEN).equals(exchange.getRequestHeaders().getFirst("Authorization"))) {
                send(exchange, 401, "{\"detail\":\"Invalid token.\"}");
                return;
            }
            String accept = exchange.getRequestHeaders().getFirst("Accept");
            if (accept != null && accept.contains("version=") && apiVersion < 10) {
                send(exchange, 406, "{\"detail\":\"Invalid version in Accept header.\"}");
                return;
            }
            exchange.getResponseHeaders().add("X-Api-Version", String.valueOf(apiVersion));
            exchange.getResponseHeaders().add("X-Version", "3.5.1");
            route(exchange, method, path, query);
        }
    }

    private void route(HttpExchange exchange, String method, String path, Map<String, String> query)
            throws IOException {
        Matcher doc = Pattern.compile("/api/documents/(\\d+)/(download|thumb)?/?").matcher(path);
        if (path.equals("/api/ui_settings/")) {
            send(exchange, 200, "{\"user\":{\"id\":1}}");
        } else if (path.equals("/api/tags/") && method.equals("POST")) {
            JsonNode body = json.readTree(exchange.getRequestBody());
            long id = tag(body.path("name").asString());
            send(exchange, 201, json.writeValueAsString(Map.of("id", id, "name", tags.get(id))));
        } else if (path.equals("/api/tags/")) {
            send(exchange, 200, objects(tags, query.get("name__iexact")));
        } else if (path.equals("/api/correspondents/")) {
            send(exchange, 200, objects(correspondents, null));
        } else if (path.equals("/api/document_types/")) {
            send(exchange, 200, objects(documentTypes, null));
        } else if (path.equals("/api/custom_fields/")) {
            List<Map<String, Object>> results = new ArrayList<>();
            customFields.forEach((id, f) -> results.add(Map.of("id", id, "name", f[0], "data_type", f[1])));
            send(exchange, 200, page(results, results.size(), null));
        } else if (path.equals("/api/documents/post_document/") && method.equals("POST")) {
            send(exchange, 200, json.writeValueAsString(postDocument(exchange)));
        } else if (path.equals("/api/tasks/")) {
            Object[] task = tasks.get(query.get("task_id"));
            List<Map<String, Object>> found = new ArrayList<>();
            if (task != null) {
                Map<String, Object> t = new LinkedHashMap<>();
                t.put("task_id", query.get("task_id"));
                t.put("status", task[0]);
                t.put("related_document", task[1] == null ? null : String.valueOf(task[1]));
                t.put("result", task[2]);
                found.add(t);
            }
            send(exchange, 200, json.writeValueAsString(found));
        } else if (doc.matches() && doc.group(2) == null && method.equals("PATCH")) {
            Doc found = documents.get(Long.parseLong(doc.group(1)));
            JsonNode body = json.readTree(exchange.getRequestBody());
            found.customFields().clear();
            for (JsonNode field : body.path("custom_fields")) {
                found.customFields().put(field.path("field").asLong(), field.path("value").asString(null));
            }
            send(exchange, 200, json.writeValueAsString(toJson(found)));
        } else if (path.equals("/api/documents/bulk_edit/") && method.equals("POST")) {
            bulkEdit(json.readTree(exchange.getRequestBody()));
            send(exchange, 200, "{\"result\":\"OK\",\"task_id\":\"t-1\"}");
        } else if (path.equals("/api/documents/")) {
            listDocuments(exchange, query);
        } else if (doc.matches()) {
            Doc found = documents.get(Long.parseLong(doc.group(1)));
            if (found == null) {
                send(exchange, 404, "{\"detail\":\"No Document matches the given query.\"}");
            } else if ("download".equals(doc.group(2))) {
                exchange.getResponseHeaders().add("Content-Type", "application/pdf");
                exchange.getResponseHeaders().add("Content-Disposition",
                        "attachment; filename=\"" + found.originalFileName() + "\"");
                exchange.sendResponseHeaders(200, found.content().length);
                exchange.getResponseBody().write(found.content());
            } else if ("thumb".equals(doc.group(2))) {
                byte[] png = {(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10};
                exchange.getResponseHeaders().add("Content-Type", "image/png");
                exchange.sendResponseHeaders(200, png.length);
                exchange.getResponseBody().write(png);
            } else {
                send(exchange, 200, json.writeValueAsString(toJson(found)));
            }
        } else {
            send(exchange, 404, "{\"detail\":\"Not found.\"}");
        }
    }

    private void listDocuments(HttpExchange exchange, Map<String, String> query) throws IOException {
        List<Doc> matching = new ArrayList<>(documents.values());
        String tag = query.get("tags__id__all");
        if (tag != null) {
            long tagId = Long.parseLong(tag);
            matching.removeIf(d -> !d.tags().contains(tagId));
        }
        String title = query.get("title__icontains");
        if (title != null) {
            matching.removeIf(d -> !d.title().toLowerCase(Locale.ROOT).contains(title.toLowerCase(Locale.ROOT)));
        }
        String without = query.get("tags__id__none");
        if (without != null) {
            long tagId = Long.parseLong(without);
            matching.removeIf(d -> d.tags().contains(tagId));
        }
        String checksum = query.get("checksum__iexact");
        if (checksum != null) {
            matching.removeIf(d -> !md5(d.content()).equalsIgnoreCase(checksum));
        }
        String above = query.get("id__gt");
        if (above != null) {
            matching.removeIf(d -> d.id() <= Long.parseLong(above));
        }
        matching.sort(Comparator.comparing(Doc::id).reversed());
        int size = Integer.parseInt(query.getOrDefault("page_size", "25"));
        int pageNumber = Integer.parseInt(query.getOrDefault("page", "1"));
        int from = Math.min((pageNumber - 1) * size, matching.size());
        List<Map<String, Object>> results = matching.subList(from, Math.min(from + size, matching.size())).stream()
                .map(this::toJson).toList();
        boolean more = from + size < matching.size();
        send(exchange, 200, page(results, matching.size(), more ? url() + "/api/documents/?page=" + (pageNumber + 1)
                : null));
    }

    /** Consumes an upload: a new document, or a FAILURE task when a document with the same content exists. */
    private String postDocument(HttpExchange exchange) throws IOException {
        String type = exchange.getRequestHeaders().getFirst("Content-Type");
        String boundary = type.substring(type.indexOf("boundary=") + 9).replace("\"", "");
        String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.ISO_8859_1);
        Map<String, List<String>> fields = new LinkedHashMap<>();
        String fileName = null;
        String fileType = null;
        byte[] content = new byte[0];
        for (String part : body.split("--" + Pattern.quote(boundary))) {
            int split = part.indexOf("\r\n\r\n");
            if (split < 0) {
                continue;
            }
            String headers = part.substring(0, split);
            String value = part.substring(split + 4, part.length() - 2);
            Matcher name = Pattern.compile("name=\"([^\"]*)\"").matcher(headers);
            if (!name.find()) {
                continue;
            }
            Matcher file = Pattern.compile("filename=\"([^\"]*)\"").matcher(headers);
            if (file.find()) {
                fileName = file.group(1);
                Matcher contentType = Pattern.compile("(?i)Content-Type: *([^\r\n]+)").matcher(headers);
                fileType = contentType.find() ? contentType.group(1).strip() : null;
                content = value.getBytes(StandardCharsets.ISO_8859_1);
            } else {
                fields.computeIfAbsent(name.group(1), k -> new ArrayList<>())
                        .add(new String(value.getBytes(StandardCharsets.ISO_8859_1), StandardCharsets.UTF_8));
            }
        }
        Upload upload = new Upload(fileName, fileType, content, fields);
        uploads.add(upload);
        String taskId = "task-" + ids.incrementAndGet();
        byte[] file = content;
        Doc duplicate = documents.values().stream().filter(d -> md5(d.content()).equals(md5(file))).findFirst()
                .orElse(null);
        if (duplicate != null) {
            tasks.put(taskId, new Object[] {"FAILURE", null, "Not consuming " + fileName + ": It is a duplicate of "
                    + duplicate.title() + " (#" + duplicate.id() + ")."});
        } else if (consumeAtOnce) {
            tasks.put(taskId, new Object[] {"SUCCESS", consume(upload).id(), "Success."});
        } else {
            tasks.put(taskId, new Object[] {"PENDING", null, null});
        }
        return taskId;
    }

    /** The document an upload becomes. */
    Doc consume(Upload upload) {
        String correspondent = upload.field("correspondent");
        String documentType = upload.field("document_type");
        long id = ids.incrementAndGet();
        Doc doc = new Doc(id, upload.field("title"), upload.field("created"), upload.field("created") + "T10:00:00Z",
                correspondent == null ? null : Long.valueOf(correspondent),
                documentType == null ? null : Long.valueOf(documentType), new ArrayList<>(upload.tags()),
                new LinkedHashMap<>(), upload.fileName(), true, upload.content());
        documents.put(id, doc);
        return doc;
    }

    static String md5(byte[] content) {
        try {
            return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("MD5").digest(content));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private void bulkEdit(JsonNode body) {
        if (!"modify_tags".equals(body.path("method").asString())) {
            throw new IllegalArgumentException("unsupported");
        }
        for (JsonNode id : body.path("documents")) {
            Doc doc = documents.get(id.asLong());
            for (JsonNode remove : body.path("parameters").path("remove_tags")) {
                doc.tags().remove(Long.valueOf(remove.asLong()));
            }
            for (JsonNode add : body.path("parameters").path("add_tags")) {
                if (!doc.tags().contains(add.asLong())) {
                    doc.tags().add(add.asLong());
                }
            }
        }
    }

    private Map<String, Object> toJson(Doc d) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", d.id());
        m.put("title", d.title());
        m.put("created", d.created());
        m.put("added", d.added());
        m.put("correspondent", d.correspondent());
        m.put("document_type", d.documentType());
        m.put("tags", d.tags());
        List<Map<String, Object>> fields = new ArrayList<>();
        d.customFields().forEach((field, value) -> {
            Map<String, Object> f = new HashMap<>();
            f.put("field", field);
            f.put("value", value);
            fields.add(f);
        });
        m.put("custom_fields", fields);
        m.put("original_file_name", d.originalFileName());
        m.put("archived_file_name", d.archived() ? d.title() + ".pdf" : null);
        m.put("page_count", 1);
        m.put("mime_type", "application/pdf");
        m.put("notes", List.of());
        return m;
    }

    private String objects(Map<Long, String> objects, String nameFilter) {
        List<Map<String, Object>> results = new ArrayList<>();
        objects.forEach((id, name) -> {
            if (nameFilter == null || name.equalsIgnoreCase(nameFilter)) {
                results.add(Map.of("id", id, "name", name));
            }
        });
        return page(results, results.size(), null);
    }

    private String page(List<Map<String, Object>> results, int count, String next) {
        Map<String, Object> page = new LinkedHashMap<>();
        page.put("count", count);
        page.put("next", next);
        page.put("previous", null);
        page.put("results", results);
        return json.writeValueAsString(page);
    }

    private static Map<String, String> query(String raw) {
        Map<String, String> result = new HashMap<>();
        if (raw == null) {
            return result;
        }
        for (String pair : raw.split("&")) {
            int eq = pair.indexOf('=');
            String key = URLDecoder.decode(eq < 0 ? pair : pair.substring(0, eq), StandardCharsets.UTF_8);
            String value = eq < 0 ? "" : URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8);
            result.put(key, value);
        }
        return result;
    }

    private static void send(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
    }

    static byte[] pdf(String text) {
        try (InputStream in = FakePaperless.class.getResourceAsStream("/documents/sample.pdf")) {
            if (in != null) {
                return in.readAllBytes();
            }
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return ("%PDF-1.4\n% " + text + "\n%%EOF\n").getBytes(StandardCharsets.US_ASCII);
    }
}
