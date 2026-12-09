package com.tractorstore.cart.domain.model;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

/**
 * One SKU of the cart: how many units and when it was first added (the cart order). {@code addedAt}
 * is truncated to microseconds, the precision of {@code TIMESTAMPTZ} (research R4).
 */
public record CartLine(String sku, int quantity, Instant addedAt) {

  private static final int MAX_SKU_LENGTH = 20;

  public CartLine {
    Objects.requireNonNull(sku, "sku");
    if (sku.isBlank() || sku.length() > MAX_SKU_LENGTH) {
      throw new IllegalArgumentException("sku must have 1 to 20 characters");
    }
    if (quantity < 1 || quantity > Cart.MAX_QUANTITY) {
      throw new IllegalArgumentException("quantity must be between 1 and " + Cart.MAX_QUANTITY);
    }
    addedAt = Objects.requireNonNull(addedAt, "addedAt").truncatedTo(ChronoUnit.MICROS);
  }

  /** Same line with one more unit; it keeps its position in the cart. */
  public CartLine increment() {
    return new CartLine(sku, quantity + 1, addedAt);
  }
}
