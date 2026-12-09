package com.tractorstore.cart.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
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
import org.mockito.ArgumentCaptor;

class RemoveCartItemServiceTest {

  private static final UUID SESSION = UUID.fromString("3f0c2a4e-8b1d-4c7a-9e5f-1a2b3c4d5e6f");
  private static final Instant T0 = Instant.parse("2026-12-04T10:00:00Z");
  private static final CartView PRICED =
      new CartView(List.of(), 0, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);

  private final CartRepository carts = mock(CartRepository.class);
  private final CartPricing pricing = mock(CartPricing.class);
  private final RemoveCartItemService service = new RemoveCartItemService(carts, pricing);

  @Test
  void should_removeSaveAndPrice_when_theSessionHasACart() {
    when(carts.lock(SESSION))
        .thenReturn(
            Optional.of(
                Cart.restore(
                    SESSION,
                    List.of(
                        new CartLine("CL-01-GR", 2, T0),
                        new CartLine("AU-07-YE", 1, T0.plusSeconds(1))))));
    when(pricing.price(any())).thenReturn(PRICED);

    assertThat(service.remove(SESSION, "CL-01-GR")).isSameAs(PRICED);

    ArgumentCaptor<Cart> saved = ArgumentCaptor.forClass(Cart.class);
    verify(carts).save(saved.capture());
    assertThat(saved.getValue().lines())
        .containsExactly(new CartLine("AU-07-YE", 1, T0.plusSeconds(1)));
    verify(pricing).price(saved.getValue());
  }

  @Test
  void should_priceTheEmptyCartWithoutWriting_when_theSessionHasNoCart() {
    when(carts.lock(SESSION)).thenReturn(Optional.empty());
    when(pricing.price(Cart.empty(SESSION))).thenReturn(PRICED);

    assertThat(service.remove(SESSION, "CL-01-GR")).isSameAs(PRICED);

    verify(carts, never()).save(any());
    verify(carts, never()).lockOrCreate(any());
  }

  @Test
  void should_keepTheCartWithoutWriting_when_theSkuIsUnknown() {
    Cart cart = Cart.restore(SESSION, List.of(new CartLine("CL-01-GR", 2, T0)));
    when(carts.lock(SESSION)).thenReturn(Optional.of(cart));
    when(pricing.price(cart)).thenReturn(PRICED);

    assertThat(service.remove(SESSION, "XX-99-ZZ")).isSameAs(PRICED);

    assertThat(cart.lines()).containsExactly(new CartLine("CL-01-GR", 2, T0));
    verify(carts, never()).save(any());
  }
}
