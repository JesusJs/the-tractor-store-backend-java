package com.tractorstore.cart.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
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
}
