package com.tractorstore.cart;

import static com.tractorstore.cart.CartTestData.FIRST_SKU;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.tractorstore.TestcontainersConfiguration;
import com.tractorstore.catalog.api.CatalogApi;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.client.RestTestClient;

/**
 * An add is one transaction (research R8, SC-004): a failure <em>after</em> the cart was saved
 * leaves the database as it was. The first {@code findVariants} (does the SKU exist?) is real; the
 * second one, made by the pricing of the answer after {@code save}, fails.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@AutoConfigureRestTestClient
@ActiveProfiles("test")
class CartRollbackIT {

  private static final Instant T0 = Instant.parse("2026-12-04T10:00:00Z");

  @Autowired private RestTestClient client;
  @Autowired private JdbcTemplate jdbc;
  @MockitoSpyBean private CatalogApi catalog;

  @AfterEach
  void cleanUp() {
    CartTestData.clean(jdbc);
  }

  @Test
  void failureAfterTheSaveLeavesNoCartRowForANewSession() {
    UUID session = UUID.randomUUID();
    failOnTheSecondLookup();

    post(session).expectStatus().is5xxServerError();

    reachedThePricingAfterTheSave();
    assertThat(CartTestData.lines(jdbc, session)).isEmpty();
    assertThat(
            jdbc.queryForObject(
                "select count(*) from cart_cart where session_id = ?", Integer.class, session))
        .isEqualTo(0);
  }

  @Test
  void failureAfterTheSaveKeepsTheQuantityOfAnExistingLine() {
    UUID session = UUID.randomUUID();
    CartTestData.seedLine(jdbc, session, FIRST_SKU, 1, T0);
    failOnTheSecondLookup();

    post(session).expectStatus().is5xxServerError();

    reachedThePricingAfterTheSave();
    assertThat(CartTestData.lines(jdbc, session))
        .containsExactly(Map.of("sku", FIRST_SKU, "quantity", 1));
  }

  /**
   * The pricing comes right after {@code save}: reaching it proves the save ran, so the empty
   * database below is a rollback and not a request that failed earlier.
   */
  private void reachedThePricingAfterTheSave() {
    verify(catalog, times(2)).findVariants(anyCollection());
  }

  private void failOnTheSecondLookup() {
    doCallRealMethod()
        .doThrow(new IllegalStateException("catalog down after the save"))
        .when(catalog)
        .findVariants(anyCollection());
  }

  private RestTestClient.ResponseSpec post(UUID session) {
    return client
        .post()
        .uri("/api/v1/cart/items")
        .contentType(MediaType.APPLICATION_JSON)
        .cookie("ts_session", session.toString())
        .body("{\"sku\":\"" + FIRST_SKU + "\"}")
        .exchange();
  }
}
