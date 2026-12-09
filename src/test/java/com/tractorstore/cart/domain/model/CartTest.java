package com.tractorstore.cart.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tractorstore.cart.domain.exception.CartLimitExceededException;
import com.tractorstore.cart.domain.exception.OutOfStockException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class CartTest {

  private static final UUID SESSION = UUID.fromString("3f0c2a4e-8b1d-4c7a-9e5f-1a2b3c4d5e6f");
  private static final Instant T0 = Instant.parse("2026-12-04T10:00:00Z");

  private static CartLine line(String sku, int quantity, int minute) {
    return new CartLine(sku, quantity, T0.plusSeconds(60L * minute));
  }

  @Test
  void should_haveTheDomainLimits() {
    assertThat(Cart.MAX_LINES).isEqualTo(50);
    assertThat(Cart.MAX_QUANTITY).isEqualTo(99);
  }

  @Test
  void should_haveNoLinesAndZeroItems_when_empty() {
    Cart cart = Cart.empty(SESSION);

    assertThat(cart.sessionId()).isEqualTo(SESSION);
    assertThat(cart.lines()).isEmpty();
    assertThat(cart.totalItems()).isZero();
  }

  @Test
  void should_keepTheReceivedOrder_when_restored() {
    Cart cart = Cart.restore(SESSION, List.of(line("CL-01-GR", 2, 0), line("AU-07-YE", 1, 1)));

    assertThat(cart.lines()).extracting(CartLine::sku).containsExactly("CL-01-GR", "AU-07-YE");
  }

  @Test
  void should_sumAllQuantities_when_countingItems() {
    Cart cart = Cart.restore(SESSION, List.of(line("CL-01-GR", 2, 0), line("AU-07-YE", 1, 1)));

    assertThat(cart.totalItems()).isEqualTo(3);
  }

  @Test
  void should_exposeAnUnmodifiableList_when_readingLines() {
    Cart cart = Cart.restore(SESSION, List.of(line("CL-01-GR", 2, 0)));

    assertThatThrownBy(() -> cart.lines().add(line("AU-07-YE", 1, 1)))
        .isInstanceOf(UnsupportedOperationException.class);
  }

  @Test
  void should_rejectRestore_when_aSkuIsDuplicated() {
    List<CartLine> lines = List.of(line("CL-01-GR", 2, 0), line("CL-01-GR", 1, 1));

    assertThatIllegalArgumentException().isThrownBy(() -> Cart.restore(SESSION, lines));
  }

  @Test
  void should_rejectRestore_when_moreThanMaxLines() {
    List<CartLine> lines =
        IntStream.rangeClosed(1, Cart.MAX_LINES + 1).mapToObj(i -> line("SKU-" + i, 1, i)).toList();

    assertThatIllegalArgumentException().isThrownBy(() -> Cart.restore(SESSION, lines));
  }

  @Test
  void should_acceptRestore_when_exactlyMaxLines() {
    List<CartLine> lines =
        IntStream.rangeClosed(1, Cart.MAX_LINES).mapToObj(i -> line("SKU-" + i, 1, i)).toList();

    assertThat(Cart.restore(SESSION, lines).lines()).hasSize(Cart.MAX_LINES);
  }

  @Test
  void should_rejectRestore_when_sessionIsNull() {
    assertThatNullPointerException().isThrownBy(() -> Cart.restore(null, List.of()));
  }

  @Test
  void should_rejectEmpty_when_sessionIsNull() {
    assertThatNullPointerException().isThrownBy(() -> Cart.empty(null));
  }

  // --- add / remove (US2) ---

  private static final Instant NOW = Instant.parse("2026-12-04T12:00:00Z");
  private static final int PLENTY = 1_000;

  private static Cart fullCart() {
    return Cart.restore(
        SESSION,
        IntStream.rangeClosed(1, Cart.MAX_LINES).mapToObj(i -> line("SKU-" + i, 1, i)).toList());
  }

  @Test
  void should_appendANewLineWithOneUnitAndNow_when_addingANewSku() {
    Cart cart = Cart.restore(SESSION, List.of(line("CL-01-GR", 2, 0)));

    cart.add("AU-07-YE", PLENTY, NOW);

    assertThat(cart.lines())
        .containsExactly(line("CL-01-GR", 2, 0), new CartLine("AU-07-YE", 1, NOW));
  }

  @Test
  void should_incrementInPlaceKeepingAddedAt_when_addingAPresentSku() {
    Cart cart = Cart.restore(SESSION, List.of(line("CL-01-GR", 2, 0), line("AU-07-YE", 1, 1)));

    cart.add("CL-01-GR", PLENTY, NOW);

    assertThat(cart.lines()).containsExactly(line("CL-01-GR", 3, 0), line("AU-07-YE", 1, 1));
  }

  @Test
  void should_rejectANewSkuAndKeepTheCart_when_cartHasMaxLines() {
    Cart cart = fullCart();
    List<CartLine> before = cart.lines();

    assertThatThrownBy(() -> cart.add("CL-01-GR", PLENTY, NOW))
        .isInstanceOf(CartLimitExceededException.class)
        .hasMessage("Cart line limit reached")
        .extracting("code")
        .isEqualTo("VALIDATION_ERROR");
    assertThat(cart.lines()).isEqualTo(before);
  }

  @Test
  void should_acceptAPresentSku_when_cartHasMaxLines() {
    Cart cart = fullCart();

    cart.add("SKU-7", PLENTY, NOW);

    assertThat(cart.lines()).hasSize(Cart.MAX_LINES);
    assertThat(cart.totalItems()).isEqualTo(Cart.MAX_LINES + 1);
  }

  @Test
  void should_rejectAndKeepTheCart_when_lineHasMaxQuantity() {
    Cart cart = Cart.restore(SESSION, List.of(line("CL-01-GR", Cart.MAX_QUANTITY, 0)));

    assertThatThrownBy(() -> cart.add("CL-01-GR", PLENTY, NOW))
        .isInstanceOf(CartLimitExceededException.class)
        .hasMessage("Line quantity limit reached");
    assertThat(cart.lines()).containsExactly(line("CL-01-GR", Cart.MAX_QUANTITY, 0));
  }

  @Test
  void should_rejectAsOutOfStock_when_noUnitsAreLeft() {
    Cart cart = Cart.empty(SESSION);

    assertThatThrownBy(() -> cart.add("CL-01-GR", 0, NOW))
        .isInstanceOf(OutOfStockException.class)
        .hasMessageContaining("CL-01-GR")
        .extracting("code")
        .isEqualTo("OUT_OF_STOCK");
    assertThat(cart.lines()).isEmpty();
  }

  @Test
  void should_rejectAsOutOfStockAndKeepTheLine_when_cartAlreadyHasAllUnits() {
    Cart cart = Cart.restore(SESSION, List.of(line("CL-01-GR", 2, 0)));

    assertThatThrownBy(() -> cart.add("CL-01-GR", 2, NOW)).isInstanceOf(OutOfStockException.class);
    assertThat(cart.lines()).containsExactly(line("CL-01-GR", 2, 0));
  }

  @Test
  void should_accept_when_exactlyOneMoreUnitIsLeft() {
    Cart cart = Cart.restore(SESSION, List.of(line("CL-01-GR", 2, 0)));

    cart.add("CL-01-GR", 3, NOW);

    assertThat(cart.lines()).containsExactly(line("CL-01-GR", 3, 0));
  }

  @Test
  void should_reportTheLimitFirst_when_limitAndStockFailTogether() {
    Cart full = fullCart();
    Cart maxed = Cart.restore(SESSION, List.of(line("CL-01-GR", Cart.MAX_QUANTITY, 0)));

    assertThatThrownBy(() -> full.add("CL-01-GR", 0, NOW))
        .isInstanceOf(CartLimitExceededException.class);
    assertThatThrownBy(() -> maxed.add("CL-01-GR", 0, NOW))
        .isInstanceOf(CartLimitExceededException.class);
  }

  @Test
  @DisplayName("regresión: quitar un SKU no vacía el resto del carrito")
  void should_removeOnlyThatSku_when_cartHasSeveralLines() {
    Cart cart =
        Cart.restore(
            SESSION,
            List.of(line("CL-01-GR", 2, 0), line("AU-07-YE", 1, 1), line("CL-02-BL", 3, 2)));

    boolean removed = cart.remove("CL-01-GR");

    assertThat(removed).isTrue();
    assertThat(cart.lines()).containsExactly(line("AU-07-YE", 1, 1), line("CL-02-BL", 3, 2));
    assertThat(cart.totalItems()).isEqualTo(4);
  }

  @Test
  void should_changeNothing_when_removingAnAbsentSku() {
    Cart cart = Cart.restore(SESSION, List.of(line("CL-01-GR", 2, 0)));

    boolean removed = cart.remove("AU-07-YE");

    assertThat(removed).isFalse();
    assertThat(cart.lines()).containsExactly(line("CL-01-GR", 2, 0));
  }

  @Test
  void should_beEmpty_when_removingTheLastSku() {
    Cart cart = Cart.restore(SESSION, List.of(line("CL-01-GR", 2, 0)));

    cart.remove("CL-01-GR");

    assertThat(cart.lines()).isEmpty();
    assertThat(cart.totalItems()).isZero();
  }
}
