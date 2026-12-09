package com.tractorstore.cart.application.service;

import com.tractorstore.cart.application.model.CartView;
import com.tractorstore.cart.domain.model.Cart;
import com.tractorstore.cart.domain.model.CartAmounts;
import com.tractorstore.cart.domain.model.CartAmounts.PricedQuantity;
import com.tractorstore.cart.domain.model.CartLine;
import com.tractorstore.catalog.api.CatalogApi;
import com.tractorstore.catalog.api.VariantView;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/**
 * Prices a cart with the catalog at read time: one {@code findVariants} call for all its SKUs, in
 * cart order. Lines whose SKU the catalog no longer returns are left out, also from the totals
 * (research R12). No transaction of its own: it joins the one of the calling use case.
 */
@Service
class CartPricing {

  private final CatalogApi catalog;

  CartPricing(CatalogApi catalog) {
    this.catalog = catalog;
  }

  CartView price(Cart cart) {
    List<CartView.Item> items = cart.lines().isEmpty() ? List.of() : items(cart.lines());
    CartAmounts amounts =
        CartAmounts.of(
            items.stream().map(item -> new PricedQuantity(item.price(), item.quantity())).toList());
    int totalItems = items.stream().mapToInt(CartView.Item::quantity).sum();
    return new CartView(items, totalItems, amounts.subTotal(), amounts.tax(), amounts.total());
  }

  private List<CartView.Item> items(List<CartLine> lines) {
    Map<String, VariantView> variants =
        catalog.findVariants(lines.stream().map(CartLine::sku).toList()).stream()
            .collect(Collectors.toMap(VariantView::sku, Function.identity()));
    return lines.stream()
        .filter(line -> variants.containsKey(line.sku()))
        .map(line -> item(variants.get(line.sku()), line.quantity()))
        .toList();
  }

  private static CartView.Item item(VariantView variant, int quantity) {
    return new CartView.Item(
        variant.productId(),
        variant.sku(),
        variant.productName(),
        variant.variantName(),
        variant.price(),
        quantity,
        variant.image());
  }
}
