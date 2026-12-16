package org.opentenancy.shared.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;

import org.opentenancy.TestJwtConfiguration;
import org.opentenancy.TestcontainersConfiguration;
import org.opentenancy.shared.logging.PersonalDataLogGuard;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

/**
 * The client address behind the reverse proxies (requirement 188, ADR-059), through real HTTP: Tomcat takes it from
 * {@code X-Forwarded-For}, so the rate limits of the public pages count per client and not for everybody behind the
 * proxy. The test client connects from 127.0.0.1, a trusted proxy.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"app.bulk.delay=PT24H", "app.transfer.delay=PT24H", "app.secret-key=test-only"})
@Import({TestcontainersConfiguration.class, TestJwtConfiguration.class})
@Tag("integration")
@ExtendWith(PersonalDataLogGuard.class)
class ClientAddressIntegrationTest {

    private static final String ENQUIRY = """
            {"firstName":"Ada","lastName":"Lovelace","email":"ada@example.com","consent":true}""";

    private final HttpClient http = HttpClient.newHttpClient();

    @LocalServerPort
    private int port;

    @Test
    void ratelimitsCountPerClientBehindTheProxy() throws Exception {
        List<Integer> first = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            first.add(apply("198.51.100.7, 172.18.0.9"));
        }
        // Five enquiries per address and hour (PublicListingService.PER_ADDRESS); the sixth is refused.
        assertThat(first).containsExactly(202, 202, 202, 202, 202, 429);
        // Another client behind the same proxy is not affected.
        assertThat(apply("203.0.113.20, 172.18.0.9")).isEqualTo(202);
    }

    @Test
    void anAddressTheClientAddsOnTheLeftDoesNotCount() throws Exception {
        for (int i = 0; i < 5; i++) {
            assertThat(apply("192.0.2." + i + ", 198.51.100.33")).isEqualTo(202);
        }
        // The rightmost untrusted address is the client, whatever it put in front of it.
        assertThat(apply("192.0.2.99, 198.51.100.33")).isEqualTo(429);
    }

    private int apply(String forwardedFor) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(
                        URI.create("http://127.0.0.1:" + port + "/api/v1/public/listings/unknown-token/applications"))
                .header("Content-Type", "application/json")
                .header("X-Forwarded-For", forwardedFor)
                .POST(HttpRequest.BodyPublishers.ofString(ENQUIRY))
                .build();
        return http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
    }
}
