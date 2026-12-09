package com.tractorstore.cart.infrastructure.persistence.repository;

import com.tractorstore.cart.infrastructure.persistence.entity.CartEntity;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface JpaCartRepository extends JpaRepository<CartEntity, UUID> {

  /** The cart with its lines in one statement, without locking. */
  @EntityGraph(attributePaths = "lines")
  Optional<CartEntity> findWithLinesBySessionId(UUID sessionId);

  /** Creates the row only if the session has none; a concurrent insert waits for its commit. */
  @Modifying
  @Query(
      value = "INSERT INTO cart_cart (session_id) VALUES (:sessionId) ON CONFLICT DO NOTHING",
      nativeQuery = true)
  void insertIfAbsent(@Param("sessionId") UUID sessionId);

  /**
   * Locks the session row; its lines load in the same transaction. On PostgreSQL, Hibernate emits
   * {@code SELECT ... FOR NO KEY UPDATE} for {@code PESSIMISTIC_WRITE}: it serializes the writers of
   * the same session just as {@code FOR UPDATE} would.
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  Optional<CartEntity> findLockedBySessionId(UUID sessionId);
}
