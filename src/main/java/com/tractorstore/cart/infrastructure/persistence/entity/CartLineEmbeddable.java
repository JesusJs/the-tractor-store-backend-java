package com.tractorstore.cart.infrastructure.persistence.entity;

import jakarta.persistence.Embeddable;
import java.time.Instant;

/** Row of {@code cart_line}: SKU, quantity and when it was first added. */
@Embeddable
public class CartLineEmbeddable {

  private String sku;

  private int quantity;

  private Instant addedAt;

  protected CartLineEmbeddable() {}

  public CartLineEmbeddable(String sku, int quantity, Instant addedAt) {
    this.sku = sku;
    this.quantity = quantity;
    this.addedAt = addedAt;
  }

  public String getSku() {
    return sku;
  }

  public int getQuantity() {
    return quantity;
  }

  public Instant getAddedAt() {
    return addedAt;
  }
}
