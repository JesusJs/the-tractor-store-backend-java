package com.tractorstore.cart.infrastructure.persistence.repository;

import com.tractorstore.cart.infrastructure.persistence.entity.CartEntity;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JpaCartRepository extends JpaRepository<CartEntity, UUID> {

  /** The cart with its lines in one statement, without locking. */
  @EntityGraph(attributePaths = "lines")
  Optional<CartEntity> findWithLinesBySessionId(UUID sessionId);
}
