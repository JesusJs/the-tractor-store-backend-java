package com.tractorstore.cart.application.port.in;

import com.tractorstore.cart.application.model.CartView;
import java.util.UUID;

/** Inbound port: cart of the current session. */
public interface GetCartUseCase {

  /** Saved cart of the session priced with the catalog; empty if it never added anything. */
  CartView get(UUID sessionId);
}
