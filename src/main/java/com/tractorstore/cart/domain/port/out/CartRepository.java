package com.tractorstore.cart.domain.port.out;

import com.tractorstore.cart.domain.model.Cart;
import java.util.Optional;
import java.util.UUID;

/** Outbound port: the saved cart of each session. */
public interface CartRepository {

  /** Saved cart of the session, without locking it; empty if the session never added anything. */
  Optional<Cart> findBySession(UUID sessionId);

  /**
   * Cart of the session locked for writing (creates the row if missing); other writers of the same
   * session wait for the caller's transaction to end. Requires the caller's transaction.
   */
  Cart lockOrCreate(UUID sessionId);

  /** Like {@link #lockOrCreate} but creates nothing. Requires the caller's transaction. */
  Optional<Cart> lock(UUID sessionId);

  /** Replaces the saved lines of the cart's session with the cart's lines. */
  void save(Cart cart);
}
