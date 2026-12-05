package com.tractorstore.cart.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * Subtotal, 21 % VAT rounded HALF_UP and total, all with scale 2. Same rule as the order receipt
 * (ADR 0011); duplicated on purpose so cart does not depend on order (research R11).
 */
public record CartAmounts(BigDecimal subTotal, BigDecimal tax, BigDecimal total) {

  private static final BigDecimal VAT_RATE = new BigDecimal("0.21");
  private static final int SCALE = 2;

  /** Catalog unit price of a line and its quantity in the cart. */
  public record PricedQuantity(BigDecimal unitPrice, int quantity) {}

  public static CartAmounts of(List<PricedQuantity> lines) {
    BigDecimal subTotal =
        lines.stream()
            .map(line -> line.unitPrice().multiply(BigDecimal.valueOf(line.quantity())))
            .reduce(BigDecimal.ZERO, BigDecimal::add)
            .setScale(SCALE, RoundingMode.HALF_UP);
    BigDecimal tax = subTotal.multiply(VAT_RATE).setScale(SCALE, RoundingMode.HALF_UP);
    return new CartAmounts(subTotal, tax, subTotal.add(tax));
  }
}
