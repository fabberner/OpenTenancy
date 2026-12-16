package org.opentenancy.metering;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/**
 * A stub of the bved/ARGE HeiWaKo web service "consumption-data" 1.2.1 for tests (requirement 183, ADR-057): one
 * billing unit with periods and data set by the test; HTTP Basic ("pm"/"Pw-4711!") or OAuth 2.0 client credentials
 * ("cid"/"cs" at {@code /token}).
 */
public final class BvedStub implements AutoCloseable {

    public static final String USER = "pm";
    public static final String PASSWORD = "Pw-4711!";
    public static final String CLIENT_ID = "cid";
    public static final String CLIENT_SECRET = "cs";
    private static final String TOKEN = "token-1";

    private final HttpServer server;
    /** "YYYY-MM" → JSON of the residential units of that period. */
    private final Map<String, String> periods = new LinkedHashMap<>();
    private final Map<String, String> updates = new LinkedHashMap<>();
    private final AtomicInteger tokenRequests = new AtomicInteger();
    private final AtomicInteger periodRequests = new AtomicInteger();
    private volatile String billingUnit = "4711";
    private volatile String pmNumber = "Lindenhof";

    public BvedStub() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", this::handle);
        server.start();
    }

    public String baseUrl() {
        return "http://127.0.0.1:" + server.getAddress().getPort() + "/eed";
    }

    public String tokenUrl() {
        return "http://127.0.0.1:" + server.getAddress().getPort() + "/token";
    }

    /** Sets the data of a period: the JSON array of residential units of the specification. */
    public BvedStub period(String period, String update, String residentialUnitsJson) {
        periods.put(period, residentialUnitsJson);
        updates.put(period, update);
        return this;
    }

    public BvedStub billingUnit(String msc, String pm) {
        billingUnit = msc;
        pmNumber = pm;
        return this;
    }

    public int tokenRequests() {
        return tokenRequests.get();
    }

    public int periodRequests() {
        return periodRequests.get();
    }

    private void handle(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        if (path.equals("/token")) {
            token(exchange);
            return;
        }
        if (!authorized(exchange.getRequestHeaders().getFirst("Authorization"))) {
            send(exchange, 401, "");
            return;
        }
        String prefix = "/eed";
        String api = path.startsWith(prefix) ? path.substring(prefix.length()) : path;
        if (api.equals("/eedbillingunits/count")) {
            send(exchange, 200, "{\"count\": 1}");
        } else if (api.equals("/eedbillingunits")) {
            String offset = query(exchange, "offset");
            if (offset != null && !offset.equals("0")) {
                send(exchange, 200, "{\"billingunits\": []}");
                return;
            }
            send(exchange, 200, """
                    {"billingunits": [{"reference": {"mscnumber": "%s", "pmnumber": "%s"}, "consumptiondata": true,
                     "servicestart": "2024-01", "lastperiod": null, "remarkcodes": []}]}
                    """.formatted(billingUnit, pmNumber));
        } else if (api.equals("/billingunits/" + billingUnit + "/consumptions/periods")) {
            StringBuilder list = new StringBuilder();
            updates.forEach((period, update) -> list.append(list.isEmpty() ? "" : ",")
                    .append("{\"period\": \"").append(period).append("\", \"update\": \"").append(update)
                    .append("\"}"));
            send(exchange, 200, """
                    {"billingunit": {"reference": {"mscnumber": "%s"}, "periods": [%s]}}
                    """.formatted(billingUnit, list));
        } else if (api.startsWith("/billingunits/" + billingUnit + "/consumptions/periods/")) {
            periodRequests.incrementAndGet();
            String period = api.substring(api.lastIndexOf('/') + 1);
            String units = periods.get(period);
            if (units == null) {
                send(exchange, 404, "");
                return;
            }
            send(exchange, 200, """
                    {"billingunit": {"reference": {"mscnumber": "%s", "pmnumber": "%s"}, "period": "%s",
                     "residentialunits": %s}}
                    """.formatted(billingUnit, pmNumber, period, units));
        } else {
            send(exchange, 404, "");
        }
    }

    private void token(HttpExchange exchange) throws IOException {
        tokenRequests.incrementAndGet();
        String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        Map<String, String> form = new LinkedHashMap<>();
        for (String pair : body.split("&")) {
            int eq = pair.indexOf('=');
            if (eq > 0) {
                form.put(pair.substring(0, eq), URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8));
            }
        }
        if (!"client_credentials".equals(form.get("grant_type")) || !CLIENT_ID.equals(form.get("client_id"))
                || !CLIENT_SECRET.equals(form.get("client_secret"))) {
            send(exchange, 401, "{\"error\": \"invalid_client\"}");
            return;
        }
        send(exchange, 200, "{\"access_token\": \"" + TOKEN + "\", \"token_type\": \"Bearer\", \"expires_in\": 3600}");
    }

    private static boolean authorized(String header) {
        if (header == null) {
            return false;
        }
        if (header.equals("Bearer " + TOKEN)) {
            return true;
        }
        String basic = "Basic " + Base64.getEncoder().encodeToString((USER + ":" + PASSWORD)
                .getBytes(StandardCharsets.UTF_8));
        return header.equals(basic);
    }

    private static String query(HttpExchange exchange, String name) {
        String query = exchange.getRequestURI().getQuery();
        if (query == null) {
            return null;
        }
        for (String pair : query.split("&")) {
            if (pair.startsWith(name + "=")) {
                return pair.substring(name.length() + 1);
            }
        }
        return null;
    }

    private static void send(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
        if (bytes.length > 0) {
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        }
        exchange.close();
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
