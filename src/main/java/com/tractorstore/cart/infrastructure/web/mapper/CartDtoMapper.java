package com.tractorstore.cart.infrastructure.web.mapper;

import com.tractorstore.cart.application.model.CartView;
import com.tractorstore.cart.infrastructure.web.dto.CartItemResponse;
import com.tractorstore.cart.infrastructure.web.dto.CartResponse;

/** Application → HTTP mapping (data-model §6): the SKU travels as {@code variantId}. */
public final class CartDtoMapper {

  private CartDtoMapper() {}

  public static CartResponse response(CartView cart) {
    return new CartResponse(
        cart.items().stream().map(CartDtoMapper::item).toList(),
        cart.totalItems(),
        cart.subTotal(),
        cart.tax(),
        cart.total());
  }

  private static CartItemResponse item(CartView.Item item) {
    return new CartItemResponse(
        item.productId(),
        item.sku(),
        item.productName(),
        item.variantName(),
        item.price(),
        item.quantity(),
        item.image());
  }
}
