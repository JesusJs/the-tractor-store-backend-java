package com.tractorstore.cart;

import static com.tractorstore.cart.CartTestData.FIRST_SKU;
import static com.tractorstore.cart.CartTestData.SECOND_SKU;
import static com.tractorstore.cart.CartTestData.THIRD_SKU;
import static org.assertj.core.api.Assertions.assertThat;

import com.tractorstore.TestcontainersConfiguration;
import com.tractorstore.cart.CartTestData.SeededVariant;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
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
    SeededVariant first = CartTestData.variant(jdbc, FIRST_SKU);
    SeededVariant second = CartTestData.variant(jdbc, SECOND_SKU);
    CartTestData.seedLine(jdbc, session, FIRST_SKU, 2, T0);
    CartTestData.seedLine(jdbc, session, SECOND_SKU, 1, T0.plusSeconds(1));
    BigDecimal[] amounts =
        CartTestData.amounts(first.price().multiply(BigDecimal.TWO).add(second.price()));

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
                { "productId": "%s", "variantId": "%s", "price": %s, "quantity": 2, "image": "%s" },
                { "productId": "%s", "variantId": "%s", "price": %s, "quantity": 1, "image": "%s" }
              ],
              "totalItems": 3,
              "subTotal": %s,
              "tax": %s,
              "total": %s
            }
            """
                .formatted(
                    first.productId(),
                    first.sku(),
                    first.price().toPlainString(),
                    first.image(),
                    second.productId(),
                    second.sku(),
                    second.price().toPlainString(),
                    second.image(),
                    amounts[0].toPlainString(),
                    amounts[1].toPlainString(),
                    amounts[2].toPlainString()),
            JsonCompareMode.LENIENT)
        .jsonPath("$.items.length()")
        .isEqualTo(2)
        .jsonPath("$.items[0].productName")
        .isEqualTo(first.productName())
        .jsonPath("$.items[1].productName")
        .isEqualTo(second.productName());
  }

  @Test
  void anotherCookieSeesItsOwnEmptyCart() {
    UUID owner = UUID.randomUUID();
    CartTestData.seedLine(jdbc, owner, FIRST_SKU, 2, T0);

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

  @Test
  void anotherSessionCannotModifyTheCartOfTheOwner() {
    UUID owner = UUID.randomUUID();
    UUID intruder = UUID.randomUUID();
    CartTestData.seedLine(jdbc, owner, FIRST_SKU, 2, T0);
    CartTestData.seedLine(jdbc, owner, SECOND_SKU, 1, T0.plusSeconds(1));
    var before = CartTestData.lines(jdbc, owner);

    // Same SKUs as the owner's lines: the other session acts on its own cart, not on the owner's.
    post(intruder, body(FIRST_SKU))
        .expectStatus()
        .isOk()
        .expectBody()
        .jsonPath("$.totalItems")
        .isEqualTo(1);
    delete(intruder, SECOND_SKU).expectStatus().isOk();
    delete(intruder, FIRST_SKU).expectStatus().isOk().expectBody().json(EMPTY);

    assertThat(CartTestData.lines(jdbc, owner)).isEqualTo(before);
    assertThat(CartTestData.lines(jdbc, intruder)).isEmpty();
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

  private static UUID sessionOf(String setCookie) {
    return UUID.fromString(setCookie.substring("ts_session=".length(), setCookie.indexOf(';')));
  }

  // --- P2: POST /items and DELETE /items/{sku} ---

  private static final String ITEMS = CART + "/items";

  private static String body(String sku) {
    return "{\"sku\":\"" + sku + "\"}";
  }

  private RestTestClient.ResponseSpec post(UUID session, String json) {
    return client
        .post()
        .uri(ITEMS)
        .contentType(MediaType.APPLICATION_JSON)
        .cookie("ts_session", session.toString())
        .body(json)
        .exchange();
  }

  private RestTestClient.ResponseSpec delete(UUID session, String sku) {
    return client
        .delete()
        .uri(ITEMS + "/" + sku)
        .cookie("ts_session", session.toString())
        .exchange();
  }

  private static List<Map<String, Object>> expected(Object... skuAndQuantity) {
    return IntStream.range(0, skuAndQuantity.length / 2)
        .mapToObj(i -> Map.of("sku", skuAndQuantity[2 * i], "quantity", skuAndQuantity[2 * i + 1]))
        .toList();
  }

  @Test
  void addingTheSameSkuTwiceSumsUnitsWithoutDuplicatingTheLine() {
    UUID session = UUID.randomUUID();

    post(session, body(FIRST_SKU)).expectStatus().isOk();
    post(session, body(FIRST_SKU))
        .expectStatus()
        .isOk()
        .expectBody()
        .jsonPath("$.items.length()")
        .isEqualTo(1)
        .jsonPath("$.items[0].variantId")
        .isEqualTo(FIRST_SKU)
        .jsonPath("$.items[0].quantity")
        .isEqualTo(2)
        .jsonPath("$.totalItems")
        .isEqualTo(2);

    assertThat(CartTestData.lines(jdbc, session)).isEqualTo(expected(FIRST_SKU, 2));
  }

  @Test
  void addingAnotherSkuKeepsFirstAddedOrderAndTotals() {
    UUID session = UUID.randomUUID();

    post(session, body(FIRST_SKU)).expectStatus().isOk();
    post(session, body(SECOND_SKU)).expectStatus().isOk();
    BigDecimal firstPrice = CartTestData.variant(jdbc, FIRST_SKU).price();
    BigDecimal secondPrice = CartTestData.variant(jdbc, SECOND_SKU).price();
    BigDecimal[] amounts =
        CartTestData.amounts(firstPrice.multiply(BigDecimal.TWO).add(secondPrice));
    post(session, body(FIRST_SKU))
        .expectStatus()
        .isOk()
        .expectBody()
        .jsonPath("$.items[0].variantId")
        .isEqualTo(FIRST_SKU)
        .jsonPath("$.items[1].variantId")
        .isEqualTo(SECOND_SKU)
        .jsonPath("$.items[1].price")
        .isEqualTo(secondPrice.doubleValue())
        .jsonPath("$.totalItems")
        .isEqualTo(3)
        .jsonPath("$.subTotal")
        .isEqualTo(amounts[0].doubleValue())
        .jsonPath("$.total")
        .isEqualTo(amounts[2].doubleValue());
  }

  @Test
  void unknownOrWronglyCasedSkuIs404AndChangesNothing() {
    UUID session = UUID.randomUUID();
    CartTestData.seedLine(jdbc, session, FIRST_SKU, 1, T0);
    var before = CartTestData.lines(jdbc, session);

    post(session, body("XX-99-ZZ"))
        .expectStatus()
        .isNotFound()
        .expectBody()
        .jsonPath("$.code")
        .isEqualTo("VARIANT_NOT_FOUND");
    post(session, body(FIRST_SKU.toLowerCase(Locale.ROOT))).expectStatus().isNotFound();

    assertThat(CartTestData.lines(jdbc, session)).isEqualTo(before);
  }

  @Test
  void noStockIs409AndLeavesNoCartRow() {
    UUID session = UUID.randomUUID();
    CartTestData.setStock(jdbc, FIRST_SKU, 0);

    post(session, body(FIRST_SKU))
        .expectStatus()
        .isEqualTo(409)
        .expectBody()
        .jsonPath("$.code")
        .isEqualTo("OUT_OF_STOCK");

    assertThat(CartTestData.lines(jdbc, session)).isEmpty();
    assertThat(
            jdbc.queryForObject(
                "select count(*) from cart_cart where session_id = ?", Integer.class, session))
        .isZero();
  }

  @Test
  void skuWithoutStockRowIs409OutOfStock() {
    UUID session = UUID.randomUUID();
    CartTestData.deleteStock(jdbc, FIRST_SKU);

    post(session, body(FIRST_SKU))
        .expectStatus()
        .isEqualTo(409)
        .expectBody()
        .jsonPath("$.code")
        .isEqualTo("OUT_OF_STOCK");
  }

  @Test
  void cartAlreadyHoldingAllTheStockIs409AndKeepsTheLine() {
    UUID session = UUID.randomUUID();
    CartTestData.setStock(jdbc, FIRST_SKU, 2);
    CartTestData.seedLine(jdbc, session, FIRST_SKU, 2, T0);

    post(session, body(FIRST_SKU)).expectStatus().isEqualTo(409);

    assertThat(CartTestData.lines(jdbc, session)).isEqualTo(expected(FIRST_SKU, 2));
  }

  @Test
  void fiftyLinesRejectANewSkuButAcceptAnExistingOne() {
    UUID session = UUID.randomUUID();
    CartTestData.seedLine(jdbc, session, FIRST_SKU, 1, T0);
    IntStream.rangeClosed(1, 49)
        .forEach(i -> CartTestData.seedLine(jdbc, session, "OLD-" + i, 1, T0.plusSeconds(i)));
    var before = CartTestData.lines(jdbc, session);

    post(session, body(SECOND_SKU))
        .expectStatus()
        .isBadRequest()
        .expectBody()
        .jsonPath("$.code")
        .isEqualTo("VALIDATION_ERROR")
        .jsonPath("$.details")
        .doesNotExist();
    assertThat(CartTestData.lines(jdbc, session)).isEqualTo(before);

    post(session, body(FIRST_SKU)).expectStatus().isOk();
    assertThat(CartTestData.lines(jdbc, session))
        .hasSize(50)
        .contains(Map.of("sku", FIRST_SKU, "quantity", 2));
  }

  @Test
  void lineWith99UnitsIs400AndKeepsItsQuantity() {
    UUID session = UUID.randomUUID();
    CartTestData.seedLine(jdbc, session, FIRST_SKU, 99, T0);

    post(session, body(FIRST_SKU))
        .expectStatus()
        .isBadRequest()
        .expectBody()
        .jsonPath("$.code")
        .isEqualTo("VALIDATION_ERROR");

    assertThat(CartTestData.lines(jdbc, session)).isEqualTo(expected(FIRST_SKU, 99));
  }

  @Test
  void invalidBodyIs400WithoutCookie() {
    client
        .post()
        .uri(ITEMS)
        .contentType(MediaType.APPLICATION_JSON)
        .body("{\"sku\":\"<script>\"}")
        .exchange()
        .expectStatus()
        .isBadRequest()
        .expectHeader()
        .doesNotExist(HttpHeaders.SET_COOKIE);
  }

  @Test
  void postWithoutCookieIssuesOneAndActsOnTheNewSession() {
    String setCookie =
        client
            .post()
            .uri(ITEMS)
            .contentType(MediaType.APPLICATION_JSON)
            .body(body(FIRST_SKU))
            .exchange()
            .expectStatus()
            .isOk()
            .returnResult()
            .getResponseHeaders()
            .getFirst(HttpHeaders.SET_COOKIE);

    assertThat(setCookie).matches(COOKIE);
    UUID session = sessionOf(setCookie);
    assertThat(CartTestData.lines(jdbc, session)).isEqualTo(expected(FIRST_SKU, 1));
  }

  @Test
  @DisplayName("regresión: quitar un SKU no vacía el resto del carrito")
  void removingASkuKeepsTheOtherLines() {
    UUID session = UUID.randomUUID();
    post(session, body(FIRST_SKU)).expectStatus().isOk();
    post(session, body(FIRST_SKU)).expectStatus().isOk();
    post(session, body(SECOND_SKU)).expectStatus().isOk();

    delete(session, FIRST_SKU)
        .expectStatus()
        .isOk()
        .expectBody()
        .jsonPath("$.items.length()")
        .isEqualTo(1)
        .jsonPath("$.items[0].variantId")
        .isEqualTo(SECOND_SKU)
        .jsonPath("$.items[0].quantity")
        .isEqualTo(1)
        .jsonPath("$.totalItems")
        .isEqualTo(1);

    assertThat(CartTestData.lines(jdbc, session)).isEqualTo(expected(SECOND_SKU, 1));
  }

  @Test
  void deletingAnAbsentSkuIs200WithTheCartUnchanged() {
    UUID session = UUID.randomUUID();
    CartTestData.seedLine(jdbc, session, FIRST_SKU, 2, T0);

    delete(session, SECOND_SKU)
        .expectStatus()
        .isOk()
        .expectBody()
        .jsonPath("$.totalItems")
        .isEqualTo(2);
    delete(session, "XX-99-ZZ").expectStatus().isOk();

    assertThat(CartTestData.lines(jdbc, session)).isEqualTo(expected(FIRST_SKU, 2));
  }

  @Test
  void deletingTheLastSkuLeavesTheEmptyCart() {
    UUID session = UUID.randomUUID();
    CartTestData.seedLine(jdbc, session, FIRST_SKU, 2, T0);

    delete(session, FIRST_SKU).expectStatus().isOk().expectBody().json(EMPTY);
  }

  @ParameterizedTest
  @ValueSource(strings = {"XXXXXXXXXXXXXXXXXXXXX", "CL_01", "CL.01"})
  void deletingAnInvalidSkuIs400WithoutCookieAndWithoutEchoingIt(String sku) {
    client
        .delete()
        .uri(ITEMS + "/" + sku)
        .exchange()
        .expectStatus()
        .isBadRequest()
        .expectHeader()
        .doesNotExist(HttpHeaders.SET_COOKIE)
        .expectBody(String.class)
        .value(body -> assertThat(body).contains("VALIDATION_ERROR").doesNotContain(sku));
  }

  // P2-14: a cookie that is not a UUID is replaced, on POST and DELETE too
  @Test
  void postWithAnInvalidCookieIssuesANewSessionAndActsOnIt() {
    String setCookie =
        client
            .post()
            .uri(ITEMS)
            .contentType(MediaType.APPLICATION_JSON)
            .cookie("ts_session", "no-uuid")
            .body(body(FIRST_SKU))
            .exchange()
            .expectStatus()
            .isOk()
            .returnResult()
            .getResponseHeaders()
            .getFirst(HttpHeaders.SET_COOKIE);

    assertThat(setCookie).matches(COOKIE).doesNotContain("no-uuid");
    UUID session = sessionOf(setCookie);
    assertThat(CartTestData.lines(jdbc, session)).isEqualTo(expected(FIRST_SKU, 1));
  }

  @Test
  void deleteWithAnInvalidCookieIssuesANewSession() {
    String setCookie =
        client
            .delete()
            .uri(ITEMS + "/" + FIRST_SKU)
            .cookie("ts_session", "no-uuid")
            .exchange()
            .expectStatus()
            .isOk()
            .expectBody()
            .json(EMPTY)
            .returnResult()
            .getResponseHeaders()
            .getFirst(HttpHeaders.SET_COOKIE);

    assertThat(setCookie).matches(COOKIE).doesNotContain("no-uuid");
  }

  @Test
  void deleteWithoutCookieIssuesOne() {
    client
        .delete()
        .uri(ITEMS + "/CL-01-GR")
        .exchange()
        .expectStatus()
        .isOk()
        .expectHeader()
        .value(HttpHeaders.SET_COOKIE, value -> assertThat(value).matches(COOKIE));
  }

  @Test
  void placingAnOrderDoesNotEmptyTheServerCart() {
    UUID session = UUID.randomUUID();
    post(session, body(FIRST_SKU)).expectStatus().isOk();

    client
        .post()
        .uri("/api/v1/orders")
        .contentType(MediaType.APPLICATION_JSON)
        .cookie("ts_session", session.toString())
        .body(
            """
            { "firstName": "Ada", "lastName": "Lovelace", "storeId": "store-a",
              "items": [ { "variantId": "%s", "quantity": 1 } ] }
            """
                .formatted(FIRST_SKU))
        .exchange()
        .expectStatus()
        .isCreated();

    assertThat(CartTestData.lines(jdbc, session)).isEqualTo(expected(FIRST_SKU, 1));
  }

  // --- P3: GET /mini ---

  @Test
  void miniCartHasTheSameTotalItemsAsTheFullCart() {
    UUID session = UUID.randomUUID();
    CartTestData.seedLine(jdbc, session, FIRST_SKU, 2, T0);
    CartTestData.seedLine(jdbc, session, THIRD_SKU, 1, T0.plusSeconds(1));

    client
        .get()
        .uri(CART + "/mini")
        .cookie("ts_session", session.toString())
        .exchange()
        .expectStatus()
        .isOk()
        .expectBody()
        .json("{ \"totalItems\": 3 }", JsonCompareMode.STRICT);
    client
        .get()
        .uri(CART)
        .cookie("ts_session", session.toString())
        .exchange()
        .expectBody()
        .jsonPath("$.totalItems")
        .isEqualTo(3);
  }

  @Test
  void miniCartWithoutCookieIsZeroAndIssuesTheSession() {
    client
        .get()
        .uri(CART + "/mini")
        .exchange()
        .expectStatus()
        .isOk()
        .expectHeader()
        .value(HttpHeaders.SET_COOKIE, value -> assertThat(value).matches(COOKIE))
        .expectBody()
        .json("{ \"totalItems\": 0 }", JsonCompareMode.STRICT);
  }
}
