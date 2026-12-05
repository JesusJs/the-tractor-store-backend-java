package com.tractorstore.cart.domain.model;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Cart of one anonymous session (aggregate). Lines are kept in first added order, at most one per
 * SKU and at most {@link #MAX_LINES}. It stores no prices: they come from the catalog on read.
 */
public final class Cart {

  public static final int MAX_LINES = 50;
  public static final int MAX_QUANTITY = 99;

  private final UUID sessionId;
  private final List<CartLine> lines;

  private Cart(UUID sessionId, List<CartLine> lines) {
    this.sessionId = Objects.requireNonNull(sessionId, "sessionId");
    this.lines = List.copyOf(lines);
  }

  public static Cart empty(UUID sessionId) {
    return new Cart(sessionId, List.of());
  }

  /** Saved cart, in the given order; a duplicated SKU or too many lines means corrupt data. */
  public static Cart restore(UUID sessionId, List<CartLine> lines) {
    if (lines.size() > MAX_LINES) {
      throw new IllegalArgumentException("A cart has at most " + MAX_LINES + " lines");
    }
    Set<String> skus = new HashSet<>();
    for (CartLine line : lines) {
      if (!skus.add(line.sku())) {
        throw new IllegalArgumentException("Duplicated SKU in cart: " + line.sku());
      }
    }
    return new Cart(sessionId, lines);
  }

  public UUID sessionId() {
    return sessionId;
  }

  public List<CartLine> lines() {
    return lines;
  }

  public int totalItems() {
    return lines.stream().mapToInt(CartLine::quantity).sum();
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof Cart cart
        && sessionId.equals(cart.sessionId)
        && lines.equals(cart.lines);
  }

  @Override
  public int hashCode() {
    return Objects.hash(sessionId, lines);
  }

  @Override
  public String toString() {
    return "Cart[sessionId=" + sessionId + ", lines=" + lines + "]";
  }
}
