package com.tractorstore.cart.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class CartLineTest {

  private static final Instant NOW = Instant.parse("2026-12-04T10:15:30.123456Z");

  @Test
  void should_rejectSku_when_null() {
    assertThatNullPointerException().isThrownBy(() -> new CartLine(null, 1, NOW));
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "  ", "ABCDEFGHIJ-KLMNOPQRST"})
  void should_rejectSku_when_blankOrLongerThanTwenty(String sku) {
    assertThatIllegalArgumentException().isThrownBy(() -> new CartLine(sku, 1, NOW));
  }

  @Test
  void should_acceptSku_when_exactlyTwentyCharacters() {
    assertThat(new CartLine("ABCDEFGHIJ-KLMNOPQRS", 1, NOW).sku()).hasSize(20);
  }

  @ParameterizedTest
  @ValueSource(ints = {0, -1, 100})
  void should_rejectQuantity_when_outsideOneToNinetyNine(int quantity) {
    assertThatIllegalArgumentException().isThrownBy(() -> new CartLine("CL-01-GR", quantity, NOW));
  }

  @ParameterizedTest
  @ValueSource(ints = {1, 99})
  void should_acceptQuantity_when_onTheLimits(int quantity) {
    assertThat(new CartLine("CL-01-GR", quantity, NOW).quantity()).isEqualTo(quantity);
  }

  @Test
  void should_rejectAddedAt_when_null() {
    assertThatNullPointerException().isThrownBy(() -> new CartLine("CL-01-GR", 1, null));
  }

  @Test
  void should_truncateAddedAtToMicros_when_itHasNanos() {
    CartLine line = new CartLine("CL-01-GR", 1, Instant.parse("2026-12-04T10:15:30.123456789Z"));

    assertThat(line.addedAt()).isEqualTo(Instant.parse("2026-12-04T10:15:30.123456Z"));
  }

  @Test
  void should_addOneUnitKeepingSkuAndAddedAt_when_incremented() {
    CartLine line = new CartLine("CL-01-GR", 2, NOW);

    assertThat(line.increment()).isEqualTo(new CartLine("CL-01-GR", 3, NOW));
  }
}
