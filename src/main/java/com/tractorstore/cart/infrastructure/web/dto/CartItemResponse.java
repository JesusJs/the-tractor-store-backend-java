package com.tractorstore.cart.infrastructure.web.dto;

import java.math.BigDecimal;

/** Cart line ({@code CartItem} in the front); {@code variantId} is the SKU. */
public record CartItemResponse(
    String productId,
    String variantId,
    String productName,
    String variantName,
    BigDecimal price,
    int quantity,
    String image) {}
