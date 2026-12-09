package com.tractorstore.cart;

import static com.tractorstore.cart.CartTestData.FIRST_SKU;
import static com.tractorstore.cart.CartTestData.SECOND_SKU;
import static org.assertj.core.api.Assertions.assertThat;

import com.tractorstore.TestcontainersConfiguration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.RepeatedTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.client.RestTestClient;

/** Simultaneous adds of one session are serialized: no lost update, no passed limit (SC-005). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@AutoConfigureRestTestClient
@ActiveProfiles("test")
class CartConcurrencyIT {

  private static final Instant T0 = Instant.parse("2026-12-04T10:00:00Z");

  @Autowired private RestTestClient client;
  @Autowired private JdbcTemplate jdbc;

  @AfterEach
  void cleanUp() {
    CartTestData.clean(jdbc);
  }

  @RepeatedTest(5)
  void twoSimultaneousAddsOfTheSameSkuLeaveTwoUnits() throws Exception {
    UUID session = UUID.randomUUID();

    List<Integer> statuses = raceAdds(session, FIRST_SKU, FIRST_SKU);

    assertThat(statuses).containsExactly(200, 200);
    assertThat(CartTestData.lines(jdbc, session))
        .containsExactly(Map.of("sku", FIRST_SKU, "quantity", 2));
  }

  /**
   * Same race on a cart whose row already exists: the {@code INSERT ... ON CONFLICT} returns at
   * once, so only the row lock serializes the two adds (the test above, on a new session, passes
   * without it).
   */
  @RepeatedTest(5)
  void twoSimultaneousAddsOfTheSameSkuOnAnExistingCartLeaveTwoUnits() throws Exception {
    UUID session = UUID.randomUUID();
    CartTestData.seedLine(jdbc, session, SECOND_SKU, 1, T0);

    List<Integer> statuses = raceAdds(session, FIRST_SKU, FIRST_SKU);

    assertThat(statuses).containsExactly(200, 200);
    assertThat(CartTestData.lines(jdbc, session))
        .containsExactly(
            Map.of("sku", SECOND_SKU, "quantity", 1), Map.of("sku", FIRST_SKU, "quantity", 2));
  }

  @RepeatedTest(5)
  void twoNewSkusWithOneLineLeftAcceptOnlyOne() throws Exception {
    UUID session = UUID.randomUUID();
    IntStream.rangeClosed(1, 49)
        .forEach(i -> CartTestData.seedLine(jdbc, session, "OLD-" + i, 1, T0.plusSeconds(i)));

    List<Integer> statuses = raceAdds(session, FIRST_SKU, SECOND_SKU);

    assertThat(statuses).containsExactlyInAnyOrder(200, 400);
    assertThat(CartTestData.lines(jdbc, session)).hasSize(50);
  }

  private List<Integer> raceAdds(UUID session, String skuA, String skuB) throws Exception {
    CountDownLatch ready = new CountDownLatch(2);
    CountDownLatch start = new CountDownLatch(1);
    ExecutorService pool = Executors.newFixedThreadPool(2);
    try {
      List<Future<Integer>> results =
          List.of(
              pool.submit(add(session, skuA, ready, start)),
              pool.submit(add(session, skuB, ready, start)));
      // Both requests are waiting before the gate opens, so they really compete.
      assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
      start.countDown();
      return List.of(
          results.get(0).get(10, TimeUnit.SECONDS), results.get(1).get(10, TimeUnit.SECONDS));
    } finally {
      // Never assert here: a failure in the finally would hide the original one.
      pool.shutdownNow();
    }
  }

  private Callable<Integer> add(
      UUID session, String sku, CountDownLatch ready, CountDownLatch start) {
    return () -> {
      ready.countDown();
      // Bounded like every other wait: a failed main thread must not leave this one parked.
      assertThat(start.await(10, TimeUnit.SECONDS)).isTrue();
      return client
          .post()
          .uri("/api/v1/cart/items")
          .contentType(MediaType.APPLICATION_JSON)
          .cookie("ts_session", session.toString())
          .body("{\"sku\":\"" + sku + "\"}")
          .exchange()
          .returnResult()
          .getStatus()
          .value();
    };
  }
}
