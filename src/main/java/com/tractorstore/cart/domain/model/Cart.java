package com.tractorstore.cart.domain.model;

import com.tractorstore.cart.domain.exception.CartLimitExceededException;
import com.tractorstore.cart.domain.exception.OutOfStockException;
import java.time.Instant;
import java.util.ArrayList;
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
  private List<CartLine> lines;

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

  /**
   * Adds one unit of {@code sku}: in place if the line exists, at the end otherwise. Limits are
   * checked before stock; on any error the cart is left as it was.
   *
   * @param availableUnits units the stock has left right now
   */
  public void add(String sku, int availableUnits, Instant now) {
    int index = indexOf(sku);
    if (index < 0 && lines.size() >= MAX_LINES) {
      throw CartLimitExceededException.lines();
    }
    if (index >= 0 && lines.get(index).quantity() >= MAX_QUANTITY) {
      throw CartLimitExceededException.quantity();
    }
    int current = index < 0 ? 0 : lines.get(index).quantity();
    if (current + 1 > availableUnits) {
      throw new OutOfStockException(sku);
    }
    List<CartLine> updated = new ArrayList<>(lines);
    if (index < 0) {
      updated.add(new CartLine(sku, 1, now));
    } else {
      updated.set(index, lines.get(index).increment());
    }
    lines = List.copyOf(updated);
  }

  /**
   * Removes the whole line of {@code sku}; does nothing if it is not in the cart.
   *
   * @return whether a line was removed
   */
  public boolean remove(String sku) {
    int before = lines.size();
    lines = lines.stream().filter(line -> !line.sku().equals(sku)).toList();
    return lines.size() < before;
  }

  private int indexOf(String sku) {
    for (int i = 0; i < lines.size(); i++) {
      if (lines.get(i).sku().equals(sku)) {
        return i;
      }
    }
    return -1;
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
