/**
 * Cart module: one cart per anonymous session; reads prices from the catalog and stock from the
 * inventory. Other modules may only use its {@code api} package or its events.
 */
@ApplicationModule(
    displayName = "Cart",
    allowedDependencies = {"catalog :: api", "inventory :: api", "shared"})
package com.tractorstore.cart;

import org.springframework.modulith.ApplicationModule;
