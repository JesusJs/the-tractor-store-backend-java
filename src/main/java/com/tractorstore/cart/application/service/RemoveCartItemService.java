package com.tractorstore.cart.application.service;

import com.tractorstore.cart.application.model.CartView;
import com.tractorstore.cart.application.port.in.RemoveCartItemUseCase;
import com.tractorstore.cart.domain.model.Cart;
import com.tractorstore.cart.domain.port.out.CartRepository;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Idempotent: a session without cart, or a SKU not in it, writes nothing and creates no row. */
@Service
@Transactional
class RemoveCartItemService implements RemoveCartItemUseCase {

  private final CartRepository carts;
  private final CartPricing pricing;

  RemoveCartItemService(CartRepository carts, CartPricing pricing) {
    this.carts = carts;
    this.pricing = pricing;
  }

  @Override
  public CartView remove(UUID sessionId, String sku) {
    return carts
        .lock(sessionId)
        .map(
            cart -> {
              if (cart.remove(sku)) {
                carts.save(cart);
              }
              return pricing.price(cart);
            })
        .orElseGet(() -> pricing.price(Cart.empty(sessionId)));
  }
}
