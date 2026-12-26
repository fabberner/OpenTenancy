package org.opentenancy.paperless;

import java.net.URI;
import java.net.URISyntaxException;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Supplier;

import org.opentenancy.paperless.PaperlessClient.Endpoint;
import org.opentenancy.paperless.PaperlessClient.ServerInfo;
import org.opentenancy.paperless.PaperlessConnectionRepository.Connection;
import org.opentenancy.paperless.PaperlessConnectionRepository.Settings;
import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.shared.crypto.SecretBox;
import org.opentenancy.shared.security.OutboundAddresses;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The optional Paperless-ngx connection of the organization (requirement 163, decisions 420–423): administrators
 * connect, check and remove it; the token is encrypted and never leaves this module.
 */
@Service
public class PaperlessConnectionService {

    /** What a check found: version, documents waiting in the inbox (null: no inbox tag) and tags still missing. */
    record CheckResult(int apiVersion, String serverVersion, Integer inboxDocuments, List<String> missingTags) {
    }

    private final PaperlessConnectionRepository connections;
    private final PaperlessClient client;
    private final SecretBox secrets;
    private final Clock clock;
    private final OutboundAddresses outbound;

    PaperlessConnectionService(PaperlessConnectionRepository connections, PaperlessClient client, SecretBox secrets,
            Clock clock, OutboundAddresses outbound) {
        this.connections = connections;
        this.client = client;
        this.secrets = secrets;
        this.clock = clock;
        this.outbound = outbound;
    }

    /** Whether the organization has a connection; decides whether anything of Paperless is shown (decision 420). */
    @Transactional(readOnly = true)
    public boolean connected() {
        return connections.exists();
    }

    @Transactional(readOnly = true)
    Optional<Connection> find() {
        return connections.find();
    }

    /**
     * Tries address and token before saving; with an empty token the stored one is used, but only for the address it
     * was entered for.
     */
    @Transactional(readOnly = true)
    CheckResult test(String baseUrl, String token, Settings settings) {
        String url = normalize(baseUrl);
        outbound.requireAllowed(URI.create(url).getHost());
        String usedToken = token == null || token.isBlank()
                ? connections.find().filter(c -> c.baseUrl().equalsIgnoreCase(url))
                        .map(c -> secrets.decrypt(c.tokenSecret())).orElse(null)
                : token.strip();
        if (usedToken == null) {
            throw new FieldValidationException("token", "NotBlank");
        }
        return run(() -> check(new Endpoint(url, usedToken), settings));
    }

    @Transactional
    Connection save(String baseUrl, String token, Settings settings, Integer version) {
        String url = normalize(baseUrl);
        outbound.requireAllowed(URI.create(url).getHost());
        Optional<Connection> existing = connections.find();
        String secret = token == null || token.isBlank() ? null : encrypt(token.strip());
        if (secret == null && existing.filter(c -> c.baseUrl().equalsIgnoreCase(url)).isEmpty()) {
            throw new FieldValidationException("token", "NotBlank");
        }
        if (existing.isEmpty()) {
            connections.insert(url, secret, settings);
        } else if (!connections.update(existing.get().id(), version == null ? -1 : version, url, secret,
                settings)) {
            throw new ConcurrentModificationException();
        }
        return connections.find().orElseThrow();
    }

    /** Checks the stored connection and records the result. */
    @Transactional
    CheckResult checkStored() {
        Connection connection = require();
        try {
            CheckResult result = check(endpoint(connection), connection.settings());
            connections.checked(connection.id(), clock.instant(), result.apiVersion(), result.serverVersion(), null);
            return result;
        } catch (PaperlessProblem e) {
            connections.checked(connection.id(), clock.instant(), null, null, e.kind().name());
            throw problem(e);
        }
    }

    @Transactional
    void delete(int version) {
        Connection connection = require();
        if (!connections.delete(connection.id(), version)) {
            throw new ConcurrentModificationException();
        }
    }

    /** The connection, or 409 PAPERLESS_NOT_CONNECTED. */
    Connection require() {
        return connections.find().orElseThrow(() -> new ConflictException(ProblemCodes.PAPERLESS_NOT_CONNECTED,
                "The organization has no Paperless-ngx connection."));
    }

    /** Address and decrypted token for the client. */
    Endpoint endpoint(Connection connection) {
        return new Endpoint(connection.baseUrl(), secrets.decrypt(connection.tokenSecret()));
    }

    private CheckResult check(Endpoint endpoint, Settings settings) {
        ServerInfo server = client.check(endpoint);
        List<String> missing = new ArrayList<>();
        Integer inbox = null;
        Optional<Long> inboxTag = client.tagId(endpoint, settings.inboxTag());
        if (inboxTag.isPresent()) {
            inbox = client.countTagged(endpoint, inboxTag.get());
        } else {
            missing.add(settings.inboxTag());
        }
        for (String tag : List.of(settings.filedTag(), settings.ignoredTag())) {
            if (client.tagId(endpoint, tag).isEmpty()) {
                missing.add(tag);
            }
        }
        return new CheckResult(server.apiVersion(), server.serverVersion(), inbox, missing);
    }

    private String encrypt(String token) {
        if (!secrets.available()) {
            throw new ConflictException(ProblemCodes.PAPERLESS_NO_KEY,
                    "The installation has no APP_SECRET_KEY; Paperless-ngx cannot be connected.");
        }
        return secrets.encrypt(token);
    }

    /** Only http(s) with a host; no query or fragment; without a trailing slash (ADR-050). */
    static String normalize(String baseUrl) {
        String value = baseUrl == null ? "" : baseUrl.strip();
        while (value.endsWith("/")) {
            value = value.substring(0, value.length() - 1);
        }
        try {
            URI uri = new URI(value);
            String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
            if (!(scheme.equals("http") || scheme.equals("https")) || uri.getHost() == null
                    || uri.getQuery() != null || uri.getFragment() != null || uri.getUserInfo() != null) {
                throw new FieldValidationException("baseUrl", "Url");
            }
        } catch (URISyntaxException _) {
            throw new FieldValidationException("baseUrl", "Url");
        }
        return value;
    }

    /** Runs a call to Paperless and translates its problems into problem codes. */
    static <T> T run(Supplier<T> work) {
        try {
            return work.get();
        } catch (PaperlessProblem e) {
            throw problem(e);
        }
    }

    static ConflictException problem(PaperlessProblem e) {
        String code = switch (e.kind()) {
            case AUTHENTICATION -> ProblemCodes.PAPERLESS_AUTHENTICATION;
            case CONNECTION -> ProblemCodes.PAPERLESS_CONNECTION;
            case VERSION -> ProblemCodes.PAPERLESS_VERSION;
            case NOT_FOUND -> ProblemCodes.PAPERLESS_NOT_FOUND;
            case OTHER -> ProblemCodes.PAPERLESS_ERROR;
        };
        return new ConflictException(code, "Paperless-ngx: " + e.kind().name().toLowerCase(Locale.ROOT));
    }
}
