package com.tractorstore.shared.infrastructure.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.tractorstore.TestcontainersConfiguration;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublisher;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Body limit and security headers against the real Tomcat (FR-015, FR-016, ADR 0012). Uses {@link
 * HttpClient} because it can send a body with {@code Content-Length} or chunked.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles({"test", "dev"})
class RequestLimitsIT {

  private static final int LIMIT = 65_536;
  private static final String ORDERS = "/api/v1/orders";
  private static final String CART_ITEMS = "/api/v1/cart/items";

  private final HttpClient http =
      HttpClient.newBuilder()
          .version(HttpClient.Version.HTTP_1_1)
          .connectTimeout(Duration.ofSeconds(5))
          .build();
  private final JsonMapper json = JsonMapper.builder().build();

  @LocalServerPort private int port;

  /**
   * Success, error, actuator and a CORS rejection (ADR 0012, review 006 #5). Also a 404 that Tomcat
   * sends to /error before any filter runs (ERROR dispatch). The header must come exactly once.
   */
  @ParameterizedTest
  @CsvSource({
    "/api/v1/catalog/stores, , 200",
    "/api/v1/catalog/products/XX-99, , 404",
    "/actuator/health/readiness, , 200",
    "/api/v1/catalog/stores, http://evil.example, 403",
    "/WEB-INF/web.xml, , 404"
  })
  void everyResponseCarriesNosniff(String path, String origin, int status) throws Exception {
    HttpRequest.Builder builder = request(path).GET();
    if (origin != null) {
      builder.header("Origin", origin);
    }
    HttpResponse<String> response = send(builder);

    assertThat(response.statusCode()).isEqualTo(status);
    assertThat(response.headers().allValues("X-Content-Type-Options")).containsExactly("nosniff");
  }

  /** The body reaches MVC whole: {@code {}} padded to the limit is a validation error, not 413. */
  @Test
  void bodyOfExactlyTheLimitWithContentLengthReachesValidation() throws Exception {
    HttpResponse<String> response = send(post(ORDERS, BodyPublishers.ofByteArray(body(LIMIT))));

    assertValidationError(response);
  }

  /** Same through the chunked branch, which re-serves the bytes it already read (AS3.2). */
  @Test
  void chunkedBodyOfExactlyTheLimitReachesValidation() throws Exception {
    byte[] bytes = body(LIMIT);
    HttpResponse<String> response =
        send(post(ORDERS, BodyPublishers.ofInputStream(() -> new ByteArrayInputStream(bytes))));

    assertValidationError(response);
  }

  @Test
  void bodyOverTheLimitWithContentLengthIsRejected() throws Exception {
    HttpResponse<String> response = send(post(ORDERS, BodyPublishers.ofByteArray(body(LIMIT + 1))));

    assertPayloadTooLarge(response);
  }

  /** The add-to-cart route documents 413 too (005, edge case of the 64 KB body). */
  @Test
  void bodyOverTheLimitOnTheCartRouteIsRejected() throws Exception {
    HttpResponse<String> response =
        send(post(CART_ITEMS, BodyPublishers.ofByteArray(body(LIMIT + 1))));

    assertPayloadTooLarge(response);
  }

  @Test
  void chunkedBodyOverTheLimitIsRejected() throws Exception {
    byte[] bytes = body(LIMIT + 1);
    HttpResponse<String> response =
        send(post(ORDERS, BodyPublishers.ofInputStream(() -> new ByteArrayInputStream(bytes))));

    assertPayloadTooLarge(response);
  }

  @Test
  void getWithLargeBodyIsRejected() throws Exception {
    HttpResponse<String> response =
        send(
            request("/api/v1/catalog/stores")
                .method("GET", BodyPublishers.ofByteArray(body(102_400))));

    assertPayloadTooLarge(response);
  }

  @Test
  void bodyLimitIsCheckedBeforeCors() throws Exception {
    HttpResponse<String> response =
        send(
            post(ORDERS, BodyPublishers.ofByteArray(body(102_400)))
                .header("Origin", "http://evil.example"));

    assertPayloadTooLarge(response);
  }

  @Test
  void validIncomingTraceIdIsKept() throws Exception {
    HttpResponse<String> response =
        send(
            post(ORDERS, BodyPublishers.ofByteArray(body(LIMIT + 1)))
                .header(TraceIdFilter.HEADER, "trace-413"));

    assertPayloadTooLarge(response);
    assertThat(response.headers().firstValue(TraceIdFilter.HEADER)).hasValue("trace-413");
    assertThat(json.readTree(response.body()).path("traceId").asString()).isEqualTo("trace-413");
  }

  private void assertValidationError(HttpResponse<String> response) {
    assertThat(response.statusCode()).isEqualTo(400);
    assertThat(json.readTree(response.body()).path("code").asString())
        .isEqualTo("VALIDATION_ERROR");
  }

  private void assertPayloadTooLarge(HttpResponse<String> response) {
    assertThat(response.statusCode()).isEqualTo(413);
    assertThat(response.headers().firstValue("X-Content-Type-Options")).hasValue("nosniff");
    assertThat(response.headers().firstValue("Content-Type"))
        .hasValueSatisfying(type -> assertThat(type).startsWith("application/json"));
    JsonNode error = json.readTree(response.body());
    assertThat(error.path("code").asString()).isEqualTo("PAYLOAD_TOO_LARGE");
    assertThat(error.path("message").asString()).isEqualTo("Payload too large");
    assertThat(error.has("details")).isFalse();
    assertThat(error.path("traceId").asString())
        .isEqualTo(response.headers().firstValue(TraceIdFilter.HEADER).orElseThrow());
  }

  /** {@code size} bytes ending in a JSON object, so that losing any trailing byte breaks it. */
  private static byte[] body(int size) {
    byte[] bytes = new byte[size];
    Arrays.fill(bytes, (byte) ' ');
    byte[] object = "{}".getBytes(StandardCharsets.UTF_8);
    System.arraycopy(object, 0, bytes, size - object.length, object.length);
    return bytes;
  }

  private HttpRequest.Builder request(String path) {
    return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
        .timeout(Duration.ofSeconds(10));
  }

  private HttpRequest.Builder post(String path, BodyPublisher body) {
    return request(path).header("Content-Type", "application/json").POST(body);
  }

  private HttpResponse<String> send(HttpRequest.Builder builder) throws Exception {
    return http.send(builder.build(), BodyHandlers.ofString());
  }
}
