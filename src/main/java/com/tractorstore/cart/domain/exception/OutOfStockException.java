package com.tractorstore.cart.domain.exception;

import com.tractorstore.shared.error.ConflictException;

/** The cart would hold more units of the SKU than the stock has left. */
public class OutOfStockException extends ConflictException {

  public OutOfStockException(String sku) {
    super("OUT_OF_STOCK", "Variant " + sku + " is out of stock");
  }
}
