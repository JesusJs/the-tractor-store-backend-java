package com.tractorstore.cart.infrastructure.persistence.entity;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Row of {@code cart_cart} with its lines. No {@code @OrderColumn}: the cart order is {@code
 * added_at}, applied by the adapter (research R3, R4).
 */
@Entity
@Table(name = "cart_cart")
public class CartEntity {

  @Id private UUID sessionId;

  @ElementCollection
  @CollectionTable(name = "cart_line", joinColumns = @JoinColumn(name = "session_id"))
  private List<CartLineEmbeddable> lines = new ArrayList<>();

  protected CartEntity() {}

  /** Replaces the lines; Hibernate deletes and reinserts the session's rows (research R3). */
  public void replaceLines(List<CartLineEmbeddable> newLines) {
    lines.clear();
    lines.addAll(newLines);
  }

  public UUID getSessionId() {
    return sessionId;
  }

  public List<CartLineEmbeddable> getLines() {
    return lines;
  }
}
