package org.opentenancy.metering;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.opentenancy.shared.http.ResponseLimit;
import org.opentenancy.shared.security.OutboundAddresses;
import org.opentenancy.shared.text.Decimals;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Client of the bved/ARGE HeiWaKo web service "consumption-data" 1.2.1 (requirement 183, decision 522, ADR-057):
 * HTTP Basic or OAuth 2.0 client credentials, no redirects, short timeouts. A 404 means "no data"; other errors become
 * a {@link MeteringProblem} without the response body.
 */
@Component
class BvedClient {

    /** The specification allows at most 100 billing units per page. */
    static final int PAGE_SIZE = 100;
    private static final int MAX_PAGES = 50;
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);
    private static final long MAX_RESPONSE_BYTES = 20L * 1024 * 1024;
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(60);
    /** A token is renewed this long before it expires. */
    private static final Duration TOKEN_MARGIN = Duration.ofSeconds(30);

    /** Where the web service runs and how to sign in; the secret is the decrypted password or client secret. */
    record Access(long serviceId, String baseUrl, AuthType authType, String username, String secret, String tokenUrl,
            String clientId) {

        @Override
        public String toString() {
            return "Access[serviceId=" + serviceId + ", redacted]";
        }
    }

    /** A billing unit with its service status ("ServiceConfigurationBillingUnit"). */
    record BillingUnit(String mscNumber, String pmNumber, boolean consumptionData, YearMonth serviceStart,
            YearMonth lastPeriod, List<String> remarkCodes) {
    }

    /** An available period and the time of its last update. */
    record Period(YearMonth period, Instant update) {
    }

    record Value(MeteredService service, UnitOfMeasure unitOfMeasure, BigDecimal amount, boolean converted,
            boolean estimated, boolean errors, List<String> remarkCodes) {
    }

    record Benchmark(MeteredService service, UnitOfMeasure unitOfMeasure, BigDecimal amount) {
    }

    record ResidentialUnit(String mscNumber, String pmNumber, List<Value> consumptions, List<Benchmark> benchmarks) {
    }

    record PeriodData(String mscNumber, String pmNumber, YearMonth period, List<ResidentialUnit> residentialUnits) {
    }

    private record Token(String value, Instant expires) {
    }

    private final RestClient http;
    private final ObjectMapper json;
    private final Clock clock;
    private final Map<Long, Token> tokens = new ConcurrentHashMap<>();

    private final OutboundAddresses outbound;

    BvedClient(ObjectMapper json, Clock clock, OutboundAddresses outbound) {
        this.json = json;
        this.clock = clock;
        this.outbound = outbound;
        HttpClient client = HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT)
                .followRedirects(HttpClient.Redirect.NEVER).build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(client);
        factory.setReadTimeout(READ_TIMEOUT);
        this.http = RestClient.builder().requestFactory(factory)
                .requestInterceptor(new ResponseLimit(MAX_RESPONSE_BYTES)).build();
    }

    /** The number of billing units ("Test connection", {@code GET /eedbillingunits/count}). */
    int count(Access access) {
        JsonNode body = get(access, "/eedbillingunits/count", null);
        return body == null ? 0 : body.path("count").asInt();
    }

    /** All billing units with their service status, page by page. */
    List<BillingUnit> billingUnits(Access access) {
        List<BillingUnit> units = new ArrayList<>();
        for (int page = 0; page < MAX_PAGES; page++) {
            int offset = page * PAGE_SIZE;
            JsonNode body = get(access, "/eedbillingunits",
                    b -> b.queryParam("limit", PAGE_SIZE).queryParam("offset", offset));
            if (body == null) {
                break;
            }
            JsonNode list = body.path("billingunits");
            for (JsonNode unit : list) {
                JsonNode reference = unit.path("reference");
                units.add(new BillingUnit(required(reference, "mscnumber"), text(reference, "pmnumber"),
                        unit.path("consumptiondata").asBoolean(false), period(text(unit, "servicestart")),
                        period(text(unit, "lastperiod")), strings(unit.path("remarkcodes"))));
            }
            if (list.size() < PAGE_SIZE) {
                break;
            }
        }
        return units;
    }

    /** The available periods of a billing unit. */
    List<Period> periods(Access access, String billingUnit) {
        JsonNode body = get(access, "/billingunits/" + encode(billingUnit) + "/consumptions/periods", null);
        if (body == null) {
            return List.of();
        }
        List<Period> periods = new ArrayList<>();
        for (JsonNode period : body.path("billingunit").path("periods")) {
            periods.add(new Period(requiredPeriod(text(period, "period")), instant(text(period, "update"))));
        }
        return periods;
    }

    /** The consumption of the residential units of a billing unit in one period; null if there are none. */
    PeriodData period(Access access, String billingUnit, YearMonth period) {
        JsonNode body = get(access, "/billingunits/" + encode(billingUnit) + "/consumptions/periods/" + period,
                null);
        if (body == null) {
            return null;
        }
        JsonNode unit = body.path("billingunit");
        List<ResidentialUnit> residential = new ArrayList<>();
        for (JsonNode r : unit.path("residentialunits")) {
            List<Value> values = new ArrayList<>();
            for (JsonNode c : r.path("consumptions")) {
                values.add(new Value(service(c), measure(c), decimal(c.path("amount")), c.path("converted").asBoolean(),
                        c.path("estimated").asBoolean(), c.path("errors").asBoolean(), strings(c.path("remarkcodes"))));
            }
            List<Benchmark> benchmarks = new ArrayList<>();
            for (JsonNode b : r.path("benchmarks")) {
                benchmarks.add(new Benchmark(service(b), measure(b), decimal(b.path("amount"))));
            }
            JsonNode reference = r.path("reference");
            residential.add(new ResidentialUnit(required(reference, "mscnumber"), text(reference, "pmnumber"),
                    values, benchmarks));
        }
        JsonNode reference = unit.path("reference");
        return new PeriodData(required(reference, "mscnumber"), text(reference, "pmnumber"),
                requiredPeriod(text(unit, "period")), residential);
    }

    /** An address saved before requirement 188, or one that resolves differently now (decision 548). */
    private void reachable(URI uri) {
        if (!outbound.allowed(uri.getHost())) {
            throw new MeteringProblem(MeteringProblem.Kind.UNREACHABLE);
        }
    }

    /** Forgets the token of an access, e.g. after its credentials changed. */
    void forget(long serviceId) {
        tokens.remove(serviceId);
    }

    private JsonNode get(Access access, String path,
            java.util.function.UnaryOperator<UriComponentsBuilder> query) {
        UriComponentsBuilder builder = UriComponentsBuilder.fromUriString(base(access.baseUrl()) + path);
        URI uri = (query == null ? builder : query.apply(builder)).build(true).toUri();
        reachable(uri);
        try {
            String body = http.get().uri(uri).accept(MediaType.APPLICATION_JSON)
                    .header(HttpHeaders.AUTHORIZATION, authorization(access))
                    .retrieve().body(String.class);
            return body == null || body.isBlank() ? null : json.readTree(body);
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().value() == 404) {
                return null;
            }
            if (e.getStatusCode().value() == 401) {
                tokens.remove(access.serviceId());
            }
            throw problem(e.getStatusCode().value());
        } catch (RestClientException | IllegalArgumentException _) {
            throw new MeteringProblem(MeteringProblem.Kind.UNREACHABLE);
        } catch (JacksonException _) {
            throw new MeteringProblem(MeteringProblem.Kind.INVALID_RESPONSE);
        }
    }

    private String authorization(Access access) {
        if (access.authType() == AuthType.BASIC) {
            String pair = (access.username() == null ? "" : access.username()) + ":"
                    + (access.secret() == null ? "" : access.secret());
            return "Basic " + Base64.getEncoder().encodeToString(pair.getBytes(StandardCharsets.UTF_8));
        }
        if (access.authType() == AuthType.OAUTH2) {
            return "Bearer " + token(access);
        }
        throw new MeteringProblem(MeteringProblem.Kind.NOT_SUPPORTED);
    }

    /** A client credentials token, cached until shortly before it expires. */
    private String token(Access access) {
        Token cached = tokens.get(access.serviceId());
        Instant now = clock.instant();
        if (cached != null && cached.expires().isAfter(now.plus(TOKEN_MARGIN))) {
            return cached.value();
        }
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "client_credentials");
        form.add("client_id", access.clientId());
        form.add("client_secret", access.secret());
        reachable(URI.create(access.tokenUrl()));
        try {
            String body = http.post().uri(URI.create(access.tokenUrl())).contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .accept(MediaType.APPLICATION_JSON).body(form).retrieve().body(String.class);
            JsonNode token = json.readTree(body == null ? "{}" : body);
            String value = text(token, "access_token");
            if (value == null) {
                throw new MeteringProblem(MeteringProblem.Kind.INVALID_RESPONSE);
            }
            long seconds = token.path("expires_in").asLong(300);
            tokens.put(access.serviceId(), new Token(value, now.plusSeconds(seconds)));
            return value;
        } catch (RestClientResponseException e) {
            int status = e.getStatusCode().value();
            throw status == 400 || status == 401 ? new MeteringProblem(MeteringProblem.Kind.UNAUTHORIZED)
                    : problem(status);
        } catch (RestClientException | IllegalArgumentException _) {
            throw new MeteringProblem(MeteringProblem.Kind.UNREACHABLE);
        } catch (JacksonException _) {
            throw new MeteringProblem(MeteringProblem.Kind.INVALID_RESPONSE);
        }
    }

    private static MeteringProblem problem(int status) {
        return new MeteringProblem(switch (status) {
            case 401 -> MeteringProblem.Kind.UNAUTHORIZED;
            case 403 -> MeteringProblem.Kind.FORBIDDEN;
            case 501 -> MeteringProblem.Kind.NOT_SUPPORTED;
            default -> MeteringProblem.Kind.SERVER_ERROR;
        });
    }

    private static String base(String url) {
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    private static String encode(String segment) {
        return UriComponentsBuilder.newInstance().pathSegment(segment).build().encode().toUriString().substring(1);
    }

    private static MeteredService service(JsonNode node) {
        try {
            return MeteredService.valueOf(node.path("service").asString(""));
        } catch (IllegalArgumentException _) {
            throw new MeteringProblem(MeteringProblem.Kind.INVALID_RESPONSE);
        }
    }

    private static UnitOfMeasure measure(JsonNode node) {
        try {
            return UnitOfMeasure.valueOf(node.path("unitofmeasure").asString(""));
        } catch (IllegalArgumentException _) {
            throw new MeteringProblem(MeteringProblem.Kind.INVALID_RESPONSE);
        }
    }

    private static BigDecimal decimal(JsonNode node) {
        return node.isNumber() && Decimals.inRange(node.decimalValue()) ? node.decimalValue() : null;
    }

    private static List<String> strings(JsonNode node) {
        List<String> values = new ArrayList<>();
        node.forEach(n -> {
            String value = n.asString("");
            if (!value.isBlank() && !values.contains(value)) {
                values.add(value.length() > 30 ? value.substring(0, 30) : value);
            }
        });
        return values;
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.path(field);
        return value.isMissingNode() || value.isNull() || value.asString("").isBlank() ? null
                : value.asString().strip();
    }

    private static String required(JsonNode node, String field) {
        String value = text(node, field);
        if (value == null) {
            throw new MeteringProblem(MeteringProblem.Kind.INVALID_RESPONSE);
        }
        return value;
    }

    private static YearMonth period(String value) {
        try {
            return value == null ? null : YearMonth.parse(value);
        } catch (DateTimeParseException _) {
            return null;
        }
    }

    private static YearMonth requiredPeriod(String value) {
        YearMonth period = period(value);
        if (period == null) {
            throw new MeteringProblem(MeteringProblem.Kind.INVALID_RESPONSE);
        }
        return period;
    }

    private static Instant instant(String value) {
        try {
            return value == null ? Instant.EPOCH : OffsetDateTime.parse(value).toInstant();
        } catch (DateTimeParseException _) {
            return Instant.EPOCH;
        }
    }
}
