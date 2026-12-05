package com.tractorstore.cart.application.model;

import java.math.BigDecimal;
import java.util.List;

/** Cart priced with the catalog at read time, in cart order (data-model §2). */
public record CartView(
    List<Item> items, int totalItems, BigDecimal subTotal, BigDecimal tax, BigDecimal total) {

  public record Item(
      String productId,
      String sku,
      String productName,
      String variantName,
      BigDecimal price,
      int quantity,
      String image) {}
}
