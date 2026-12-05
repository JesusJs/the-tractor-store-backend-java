package com.tractorstore.cart.domain.port.out;

import com.tractorstore.cart.domain.model.Cart;
import java.util.Optional;
import java.util.UUID;

/** Outbound port: the saved cart of each session. */
public interface CartRepository {

  /** Saved cart of the session, without locking it; empty if the session never added anything. */
  Optional<Cart> findBySession(UUID sessionId);
}
