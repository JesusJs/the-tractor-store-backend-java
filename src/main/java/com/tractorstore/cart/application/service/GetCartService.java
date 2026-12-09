package com.tractorstore.cart.application.service;

import com.tractorstore.cart.application.model.CartView;
import com.tractorstore.cart.application.port.in.GetCartUseCase;
import com.tractorstore.cart.domain.model.Cart;
import com.tractorstore.cart.domain.port.out.CartRepository;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Read only: no lock and no row is created for a session without cart. */
@Service
@Transactional(readOnly = true)
class GetCartService implements GetCartUseCase {

  private final CartRepository carts;
  private final CartPricing pricing;

  GetCartService(CartRepository carts, CartPricing pricing) {
    this.carts = carts;
    this.pricing = pricing;
  }

  @Override
  public CartView get(UUID sessionId) {
    return pricing.price(carts.findBySession(sessionId).orElseGet(() -> Cart.empty(sessionId)));
  }
}
