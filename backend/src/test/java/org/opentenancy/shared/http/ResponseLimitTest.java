package org.opentenancy.shared.http;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.zip.GZIPOutputStream;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** Answers of other servers are read up to a limit, counted after decompression. */
class ResponseLimitTest {

    private static final int LIMIT = 100_000;

    private HttpServer server;
    private volatile byte[] answer;
    private RestClient client;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            ByteArrayOutputStream packed = new ByteArrayOutputStream();
            try (GZIPOutputStream gzip = new GZIPOutputStream(packed)) {
                gzip.write(answer);
            }
            exchange.getResponseHeaders().add("Content-Encoding", "gzip");
            exchange.sendResponseHeaders(200, packed.size());
            exchange.getResponseBody().write(packed.toByteArray());
            exchange.close();
        });
        server.start();
        client = RestClient.builder().requestFactory(new JdkClientHttpRequestFactory())
                .baseUrl("http://127.0.0.1:" + server.getAddress().getPort())
                .requestInterceptor(new ResponseLimit(LIMIT)).build();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void readsAnAnswerUpToTheLimit() {
        answer = new byte[LIMIT];

        assertThat(client.get().uri("/").retrieve().body(byte[].class)).hasSize(LIMIT);
    }

    @Test
    void refusesALargerAnswer() {
        answer = new byte[LIMIT + 1];
        var request = client.get().uri("/").retrieve();

        assertThatThrownBy(() -> request.body(byte[].class)).isInstanceOf(RestClientException.class);
    }
}
