package com.tractorstore.cart.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.tractorstore.cart.application.model.CartView;
import com.tractorstore.cart.domain.model.Cart;
import com.tractorstore.cart.domain.model.CartLine;
import com.tractorstore.cart.domain.port.out.CartRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class GetCartServiceTest {

  private static final UUID SESSION = UUID.fromString("3f0c2a4e-8b1d-4c7a-9e5f-1a2b3c4d5e6f");
  private static final CartView PRICED =
      new CartView(List.of(), 0, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);

  private final CartRepository carts = mock(CartRepository.class);
  private final CartPricing pricing = mock(CartPricing.class);
  private final GetCartService service = new GetCartService(carts, pricing);

  @Test
  void should_priceTheEmptyCartOfTheSession_when_nothingIsSaved() {
    when(carts.findBySession(SESSION)).thenReturn(Optional.empty());
    when(pricing.price(Cart.empty(SESSION))).thenReturn(PRICED);

    assertThat(service.get(SESSION)).isSameAs(PRICED);
  }

  @Test
  void should_priceTheSavedCart_when_itExists() {
    Cart saved =
        Cart.restore(
            SESSION, List.of(new CartLine("CL-01-GR", 2, Instant.parse("2026-12-04T10:00:00Z"))));
    when(carts.findBySession(SESSION)).thenReturn(Optional.of(saved));
    when(pricing.price(saved)).thenReturn(PRICED);

    assertThat(service.get(SESSION)).isSameAs(PRICED);
  }

  @Test
  void should_onlyReadWithoutLockingOrWriting_when_getting() {
    when(carts.findBySession(SESSION)).thenReturn(Optional.empty());

    service.get(SESSION);

    verify(carts).findBySession(SESSION);
    verifyNoMoreInteractions(carts);
  }
}
