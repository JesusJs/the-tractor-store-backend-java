package com.tractorstore.cart.infrastructure.persistence.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tractorstore.TestcontainersConfiguration;
import com.tractorstore.cart.domain.model.Cart;
import com.tractorstore.cart.domain.model.CartLine;
import jakarta.persistence.EntityManager;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/**
 * Carts read back from and written to the real V7 schema. Each test runs in one transaction that is
 * rolled back, which the lock methods need.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({TestcontainersConfiguration.class, CartRepositoryAdapter.class})
@ActiveProfiles("test")
class CartPersistenceIT {

  private static final UUID SESSION = UUID.fromString("3f0c2a4e-8b1d-4c7a-9e5f-1a2b3c4d5e6f");
  private static final Instant T0 = Instant.parse("2026-12-04T10:00:00.123456Z");

  @Autowired private CartRepositoryAdapter carts;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private EntityManager entityManager;

  private void seedLine(UUID session, String sku, int quantity, Instant addedAt) {
    jdbc.update("insert into cart_cart (session_id) values (?) on conflict do nothing", session);
    jdbc.update(
        "insert into cart_line (session_id, sku, quantity, added_at) values (?, ?, ?, ?)",
        session,
        sku,
        quantity,
        Timestamp.from(addedAt));
  }

  @Test
  void should_findNothing_when_theSessionHasNoRow() {
    assertThat(carts.findBySession(SESSION)).isEmpty();
  }

  @Test
  void should_returnLinesByAddedAtThenSku_when_seededOutOfOrder() {
    seedLine(SESSION, "CL-02-BL", 1, T0.plusSeconds(1));
    seedLine(SESSION, "CL-01-GR", 2, T0);
    seedLine(SESSION, "AU-07-YE", 1, T0.plusSeconds(1));

    Cart cart = carts.findBySession(SESSION).orElseThrow();

    assertThat(cart.sessionId()).isEqualTo(SESSION);
    assertThat(cart.lines())
        .containsExactly(
            new CartLine("CL-01-GR", 2, T0),
            new CartLine("AU-07-YE", 1, T0.plusSeconds(1)),
            new CartLine("CL-02-BL", 1, T0.plusSeconds(1)));
  }

  @Test
  void should_notSeeTheLinesOfAnotherSession_when_reading() {
    seedLine(SESSION, "CL-01-GR", 2, T0);
    UUID other = UUID.fromString("9a1b2c3d-4e5f-4a6b-8c7d-0e1f2a3b4c5d");
    seedLine(other, "AU-07-YE", 1, T0);

    assertThat(carts.findBySession(other).orElseThrow().lines())
        .extracting(CartLine::sku)
        .containsExactly("AU-07-YE");
  }

  private int cartRows(UUID session) {
    return jdbc.queryForObject(
        "select count(*) from cart_cart where session_id = ?", Integer.class, session);
  }

  private List<Map<String, Object>> savedLines(UUID session) {
    entityManager.flush();
    entityManager.clear();
    return jdbc.queryForList(
        "select sku, quantity, added_at from cart_line where session_id = ? order by added_at, sku",
        session);
  }

  @Test
  void should_createTheRowAndReturnAnEmptyCart_when_lockingANewSession() {
    Cart cart = carts.lockOrCreate(SESSION);

    assertThat(cart).isEqualTo(Cart.empty(SESSION));
    assertThat(cartRows(SESSION)).isOne();
  }

  @Test
  void should_returnTheSavedLines_when_lockingOrCreatingAnExistingSession() {
    seedLine(SESSION, "CL-01-GR", 2, T0);

    assertThat(carts.lockOrCreate(SESSION).lines())
        .containsExactly(new CartLine("CL-01-GR", 2, T0));
    assertThat(cartRows(SESSION)).isOne();
  }

  @Test
  void should_returnNothingAndCreateNothing_when_lockingASessionWithoutRow() {
    assertThat(carts.lock(SESSION)).isEmpty();
    assertThat(cartRows(SESSION)).isZero();
  }

  @Test
  void should_returnTheSavedLines_when_lockingAnExistingSession() {
    seedLine(SESSION, "CL-01-GR", 2, T0);

    assertThat(carts.lock(SESSION).orElseThrow().lines())
        .containsExactly(new CartLine("CL-01-GR", 2, T0));
  }

  @Test
  void should_replaceTheLinesKeepingAddedAt_when_savingInTheSameTransaction() {
    seedLine(SESSION, "CL-01-GR", 2, T0);
    seedLine(SESSION, "AU-07-YE", 1, T0.plusSeconds(1));
    Instant now = T0.plusSeconds(60);

    Cart cart = carts.lockOrCreate(SESSION);
    cart.add("CL-01-GR", 10, now); // same (session_id, sku) deleted and inserted again
    cart.remove("AU-07-YE");
    cart.add("CL-02-BL", 10, now);
    carts.save(cart);

    assertThat(savedLines(SESSION))
        .containsExactly(
            Map.of("sku", "CL-01-GR", "quantity", 3, "added_at", Timestamp.from(T0)),
            Map.of("sku", "CL-02-BL", "quantity", 1, "added_at", Timestamp.from(now)));
  }

  @Test
  void should_rejectAZeroQuantity_when_insertedDirectly() {
    jdbc.update("insert into cart_cart (session_id) values (?)", SESSION);

    assertThatThrownBy(
            () ->
                jdbc.update(
                    "insert into cart_line (session_id, sku, quantity, added_at)"
                        + " values (?, 'CL-01-GR', 0, now())",
                    SESSION))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void should_rejectAQuantityAbove99_when_insertedDirectly() {
    jdbc.update("insert into cart_cart (session_id) values (?)", SESSION);

    assertThatThrownBy(
            () ->
                jdbc.update(
                    "insert into cart_line (session_id, sku, quantity, added_at)"
                        + " values (?, 'CL-01-GR', 100, now())",
                    SESSION))
        .isInstanceOf(DataIntegrityViolationException.class);
  }
}
