package com.tractorstore.cart.infrastructure.web.dto;

/** Counter of the header cart icon: units in the cart, same value as {@code Cart.totalItems}. */
public record MiniCartResponse(int totalItems) {}
