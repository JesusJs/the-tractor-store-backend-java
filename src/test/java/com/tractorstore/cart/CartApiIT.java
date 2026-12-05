package com.tractorstore.cart;

import static org.assertj.core.api.Assertions.assertThat;

import com.tractorstore.TestcontainersConfiguration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.client.RestTestClient;

/** End to end: the cart of the real {@code ts_session} cookie on the real schema (P1). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@AutoConfigureRestTestClient
@ActiveProfiles("test")
class CartApiIT {

  private static final String CART = "/api/v1/cart";
  private static final String COOKIE =
      "ts_session=([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12});"
          + " Path=/; HttpOnly; SameSite=Lax";
  private static final String EMPTY =
      """
      { "items": [], "totalItems": 0, "subTotal": 0, "tax": 0, "total": 0 }
      """;
  private static final Instant T0 = Instant.parse("2026-12-04T10:00:00Z");

  @Autowired private RestTestClient client;
  @Autowired private JdbcTemplate jdbc;

  @AfterEach
  void cleanUp() {
    CartTestData.clean(jdbc);
  }

  @Test
  void withoutCookieReturnsTheEmptyCartAndIssuesTheSession() {
    List<String> setCookie =
        client
            .get()
            .uri(CART)
            .exchange()
            .expectStatus()
            .isOk()
            .expectBody()
            .json(EMPTY)
            .returnResult()
            .getResponseHeaders()
            .get(HttpHeaders.SET_COOKIE);

    // test profile: no Secure (only prod turns it on)
    assertThat(setCookie).singleElement().asString().matches(COOKIE).doesNotContain("Secure");
  }

  @Test
  void issuedCookieIsKeptOnTheNextRequest() {
    String session = issueSession();

    client
        .get()
        .uri(CART)
        .cookie("ts_session", session)
        .exchange()
        .expectStatus()
        .isOk()
        .expectHeader()
        .doesNotExist(HttpHeaders.SET_COOKIE);
  }

  @Test
  void invalidCookieIsReplaced() {
    String session =
        client
            .get()
            .uri(CART)
            .cookie("ts_session", "1-1-1-1-1")
            .exchange()
            .expectStatus()
            .isOk()
            .expectBody()
            .json(EMPTY)
            .returnResult()
            .getResponseHeaders()
            .getFirst(HttpHeaders.SET_COOKIE);

    assertThat(session).matches(COOKIE).doesNotContain("1-1-1-1-1");
  }

  @Test
  void savedCartIsReturnedInFirstAddedOrderWithTheRealVariantPriceAndTotals() {
    UUID session = UUID.randomUUID();
    CartTestData.seedLine(jdbc, session, "CL-01-GR", 2, T0);
    CartTestData.seedLine(jdbc, session, "AU-07-YE", 1, T0.plusSeconds(1));

    // subTotal = 5700 × 2 + 5000 × 1 = 16400; tax = 16400 × 0.21 = 3444; total = 19844
    client
        .get()
        .uri(CART)
        .cookie("ts_session", session.toString())
        .exchange()
        .expectStatus()
        .isOk()
        .expectHeader()
        .doesNotExist(HttpHeaders.SET_COOKIE)
        .expectBody()
        .json(
            """
            {
              "items": [
                { "productId": "CL-01", "variantId": "CL-01-GR", "price": 5700, "quantity": 2,
                  "image": "https://blueprint.the-tractor.store/cdn/img/product/400/CL-01-GR.webp" },
                { "productId": "AU-07", "variantId": "AU-07-YE", "price": 5000, "quantity": 1,
                  "image": "https://blueprint.the-tractor.store/cdn/img/product/400/AU-07-YE.webp" }
              ],
              "totalItems": 3,
              "subTotal": 16400.00,
              "tax": 3444.00,
              "total": 19844.00
            }
            """,
            JsonCompareMode.LENIENT)
        .jsonPath("$.items.length()")
        .isEqualTo(2)
        .jsonPath("$.items[0].productName")
        .isEqualTo("Heritage Workhorse")
        .jsonPath("$.items[1].productName")
        .isEqualTo("Verde Voyager");
  }

  @Test
  void anotherCookieSeesItsOwnEmptyCart() {
    UUID owner = UUID.randomUUID();
    CartTestData.seedLine(jdbc, owner, "CL-01-GR", 2, T0);

    client
        .get()
        .uri(CART)
        .cookie("ts_session", UUID.randomUUID().toString())
        .exchange()
        .expectStatus()
        .isOk()
        .expectBody()
        .json(EMPTY);
  }

  private String issueSession() {
    String setCookie =
        client
            .get()
            .uri(CART)
            .exchange()
            .returnResult()
            .getResponseHeaders()
            .getFirst(HttpHeaders.SET_COOKIE);
    assertThat(setCookie).matches(COOKIE);
    return setCookie.substring("ts_session=".length(), setCookie.indexOf(';'));
  }
}
