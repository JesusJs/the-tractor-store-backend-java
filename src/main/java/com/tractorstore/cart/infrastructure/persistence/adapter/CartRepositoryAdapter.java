package com.tractorstore.cart.infrastructure.persistence.adapter;

import com.tractorstore.cart.domain.model.Cart;
import com.tractorstore.cart.domain.model.CartLine;
import com.tractorstore.cart.domain.port.out.CartRepository;
import com.tractorstore.cart.infrastructure.persistence.entity.CartEntity;
import com.tractorstore.cart.infrastructure.persistence.entity.CartLineEmbeddable;
import com.tractorstore.cart.infrastructure.persistence.repository.JpaCartRepository;
import java.util.Comparator;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
class CartRepositoryAdapter implements CartRepository {

  /** First added order; the SKU only breaks an exact tie (research R4). */
  private static final Comparator<CartLineEmbeddable> CART_ORDER =
      Comparator.comparing(CartLineEmbeddable::getAddedAt)
          .thenComparing(CartLineEmbeddable::getSku);

  private final JpaCartRepository carts;

  CartRepositoryAdapter(JpaCartRepository carts) {
    this.carts = carts;
  }

  @Override
  public Optional<Cart> findBySession(UUID sessionId) {
    return carts.findWithLinesBySessionId(sessionId).map(CartRepositoryAdapter::toDomain);
  }

  @Override
  public Cart lockOrCreate(UUID sessionId) {
    carts.insertIfAbsent(sessionId);
    return toDomain(carts.findLockedBySessionId(sessionId).orElseThrow());
  }

  @Override
  public Optional<Cart> lock(UUID sessionId) {
    return carts.findLockedBySessionId(sessionId).map(CartRepositoryAdapter::toDomain);
  }

  @Override
  public void save(Cart cart) {
    CartEntity entity = carts.findLockedBySessionId(cart.sessionId()).orElseThrow();
    entity.replaceLines(
        cart.lines().stream()
            .map(line -> new CartLineEmbeddable(line.sku(), line.quantity(), line.addedAt()))
            .toList());
    carts.saveAndFlush(entity);
  }

  private static Cart toDomain(CartEntity entity) {
    return Cart.restore(
        entity.getSessionId(),
        entity.getLines().stream()
            .sorted(CART_ORDER)
            .map(line -> new CartLine(line.getSku(), line.getQuantity(), line.getAddedAt()))
            .toList());
  }
}
