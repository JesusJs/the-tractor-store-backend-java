package com.tractorstore.cart.application.port.in;

import com.tractorstore.cart.application.model.CartView;
import java.util.UUID;

/** Inbound port: remove one SKU from the cart of the session. Idempotent. */
public interface RemoveCartItemUseCase {

  /** Cart without the line of {@code sku}; unchanged if it was not there. */
  CartView remove(UUID sessionId, String sku);
}
