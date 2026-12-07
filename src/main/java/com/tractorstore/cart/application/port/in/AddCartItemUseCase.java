package com.tractorstore.cart.application.port.in;

import com.tractorstore.cart.application.model.CartView;
import java.util.UUID;

/** Inbound port: add one unit of a variant to the cart of the session. */
public interface AddCartItemUseCase {

  /**
   * @throws com.tractorstore.cart.domain.exception.VariantNotFoundException if the SKU is not in
   *     the catalog
   * @throws com.tractorstore.cart.domain.exception.CartLimitExceededException if a cart limit is
   *     reached
   * @throws com.tractorstore.cart.domain.exception.OutOfStockException if the stock is not enough
   */
  CartView add(UUID sessionId, String sku);
}
