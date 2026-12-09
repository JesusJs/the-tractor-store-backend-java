package com.tractorstore.cart.application.service;

import com.tractorstore.cart.application.model.CartView;
import com.tractorstore.cart.application.port.in.AddCartItemUseCase;
import com.tractorstore.cart.domain.exception.VariantNotFoundException;
import com.tractorstore.cart.domain.model.Cart;
import com.tractorstore.cart.domain.port.out.CartRepository;
import com.tractorstore.catalog.api.CatalogApi;
import com.tractorstore.inventory.api.InventoryApi;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * One transaction per add (research R8): the catalog is checked before locking, so an unknown SKU
 * never blocks the session; any later error rolls everything back, also a new cart row (SC-004).
 */
@Service
@Transactional
class AddCartItemService implements AddCartItemUseCase {

  private final CatalogApi catalog;
  private final InventoryApi inventory;
  private final CartRepository carts;
  private final CartPricing pricing;
  private final Clock clock;

  AddCartItemService(
      CatalogApi catalog,
      InventoryApi inventory,
      CartRepository carts,
      CartPricing pricing,
      Clock clock) {
    this.catalog = catalog;
    this.inventory = inventory;
    this.carts = carts;
    this.pricing = pricing;
    this.clock = clock;
  }

  @Override
  public CartView add(UUID sessionId, String sku) {
    if (catalog.findVariants(List.of(sku)).isEmpty()) {
      throw new VariantNotFoundException(sku);
    }
    Cart cart = carts.lockOrCreate(sessionId);
    cart.add(sku, inventory.availableUnits(sku), clock.instant());
    carts.save(cart);
    return pricing.price(cart);
  }
}
