package com.tractorstore.cart.infrastructure.persistence.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import com.tractorstore.TestcontainersConfiguration;
import com.tractorstore.cart.domain.model.Cart;
import com.tractorstore.cart.domain.model.CartLine;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/** Carts read back from the real V7 schema (rolled back after each test). */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({TestcontainersConfiguration.class, CartRepositoryAdapter.class})
@ActiveProfiles("test")
class CartPersistenceIT {

  private static final UUID SESSION = UUID.fromString("3f0c2a4e-8b1d-4c7a-9e5f-1a2b3c4d5e6f");
  private static final Instant T0 = Instant.parse("2026-12-04T10:00:00.123456Z");

  @Autowired private CartRepositoryAdapter carts;
  @Autowired private JdbcTemplate jdbc;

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
}
