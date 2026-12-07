package com.tractorstore.cart.domain.exception;

import com.tractorstore.shared.error.NotFoundException;

/** SKU to add that is not a catalog variant. */
public class VariantNotFoundException extends NotFoundException {

  public VariantNotFoundException(String sku) {
    super("VARIANT_NOT_FOUND", "Variant " + sku + " not found");
  }
}
