package com.traceback.demoshop.logging;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class TracebackLogClientTest {

  private static TracebackLogEntry sampleEntry() {
    return new TracebackLogEntry(
        OffsetDateTime.now(ZoneOffset.UTC),
        "demo-shop",
        "INFO",
        "Listed product catalog count=5",
        200,
        5L,
        "trace-123",
        "1.0.0");
  }

  @Test
  void sendsBatchWithApiKeyHeaderAndReturnsTrueOn202() throws Exception {
    AtomicReference<String> receivedApiKey = new AtomicReference<>();
    AtomicReference<String> receivedBody = new AtomicReference<>();

    HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext(
        "/api/v1/logs",
        exchange -> {
          receivedApiKey.set(exchange.getRequestHeaders().getFirst("X-API-Key"));
          receivedBody.set(
              new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
          byte[] resp = "{\"accepted\":1}".getBytes(StandardCharsets.UTF_8);
          exchange.getResponseHeaders().add("Content-Type", "application/json");
          exchange.sendResponseHeaders(202, resp.length);
          exchange.getResponseBody().write(resp);
          exchange.close();
        });
    server.start();

    try {
      String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/api/v1/logs";
      TracebackLogClient client = new TracebackLogClient(url, "demo-secret-key", 1000, 1000);

      boolean sent = client.sendBatch(List.of(sampleEntry()));

      assertThat(sent).isTrue();
      assertThat(receivedApiKey.get()).isEqualTo("demo-secret-key");
      assertThat(receivedBody.get()).contains("\"logs\"").contains("demo-shop").contains("trace-123");
    } finally {
      server.stop(0);
    }
  }

  @Test
  void returnsFalseGracefullyWhenApiKeyMissingOrServerUnreachable() {
    TracebackLogClient missingKeyClient =
        new TracebackLogClient("http://127.0.0.1:1/api/v1/logs", "", 500, 500);
    assertThat(missingKeyClient.sendBatch(List.of(sampleEntry()))).isFalse();

    TracebackLogClient unreachableClient =
        new TracebackLogClient("http://127.0.0.1:1/api/v1/logs", "demo-secret-key", 500, 500);
    assertThat(unreachableClient.sendBatch(List.of(sampleEntry()))).isFalse();
  }

  @Test
  void returnsFalseGracefullyOnServerError() throws Exception {
    HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext(
        "/api/v1/logs",
        exchange -> {
          exchange.sendResponseHeaders(500, -1);
          exchange.close();
        });
    server.start();

    try {
      String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/api/v1/logs";
      TracebackLogClient client = new TracebackLogClient(url, "demo-secret-key", 1000, 1000);

      assertThat(client.sendBatch(List.of(sampleEntry()))).isFalse();
    } finally {
      server.stop(0);
    }
  }
}
