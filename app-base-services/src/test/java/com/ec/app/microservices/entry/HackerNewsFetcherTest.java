package com.ec.app.microservices.entry;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Timeout(10)
class HackerNewsFetcherTest {

    private static final String USER_AGENT = "TestAgent/1.0";
    private static final int TIMEOUT_MS = 300;

    private HttpServer server;
    private final AtomicReference<String> receivedUserAgent = new AtomicReference<>();

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        // Cached pool: the slow handler must not block the other requests.
        server.setExecutor(Executors.newCachedThreadPool());
        server.createContext("/ok", exchange -> {
            receivedUserAgent.set(exchange.getRequestHeaders().getFirst("User-Agent"));
            respond(exchange, 200, "<html>hello</html>");
        });
        server.createContext("/404", exchange -> respond(exchange, 404, "not found"));
        server.createContext("/500", exchange -> respond(exchange, 500, "boom"));
        server.createContext("/429", exchange -> respond(exchange, 429, "slow down"));
        server.createContext("/slow", exchange -> {
            try {
                Thread.sleep(TIMEOUT_MS * 5L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            respond(exchange, 200, "too late");
        });
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    private static void respond(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "text/html; charset=utf-8");
        try {
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
        } catch (IOException ignored) {
            // the client may have given up (timeout test)
        } finally {
            exchange.close();
        }
    }

    private HackerNewsFetcher fetcherFor(String path) {
        return new HackerNewsFetcher("http://127.0.0.1:" + server.getAddress().getPort() + path,
                USER_AGENT, TIMEOUT_MS);
    }

    @Test
    void returnsTheBodyOfA200Response() {
        assertThat(fetcherFor("/ok").fetch()).contains("hello");
    }

    @Test
    void sendsTheConfiguredUserAgent() {
        fetcherFor("/ok").fetch();

        assertThat(receivedUserAgent.get()).isEqualTo(USER_AGENT);
    }

    @Test
    void status404ThrowsSourceUnavailable() {
        assertThatThrownBy(() -> fetcherFor("/404").fetch()).isInstanceOf(SourceUnavailableException.class);
    }

    @Test
    void status500ThrowsSourceUnavailable() {
        assertThatThrownBy(() -> fetcherFor("/500").fetch()).isInstanceOf(SourceUnavailableException.class);
    }

    @Test
    void status429ThrowsSourceUnavailable() {
        assertThatThrownBy(() -> fetcherFor("/429").fetch()).isInstanceOf(SourceUnavailableException.class);
    }

    @Test
    void slowServerThrowsSourceUnavailable() {
        assertThatThrownBy(() -> fetcherFor("/slow").fetch()).isInstanceOf(SourceUnavailableException.class);
    }

    @Test
    void closedPortThrowsSourceUnavailable() {
        HackerNewsFetcher fetcher = fetcherFor("/ok");
        server.stop(0);

        assertThatThrownBy(fetcher::fetch).isInstanceOf(SourceUnavailableException.class);
    }

    @Test
    void thrownExceptionKeepsTheOriginalCause() {
        assertThatThrownBy(() -> fetcherFor("/500").fetch())
                .isInstanceOf(SourceUnavailableException.class)
                .hasCauseInstanceOf(IOException.class);
    }
}
