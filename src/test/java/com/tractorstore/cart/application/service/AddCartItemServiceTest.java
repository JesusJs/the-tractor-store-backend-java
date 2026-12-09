package com.tractorstore.cart.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.tractorstore.cart.application.model.CartView;
import com.tractorstore.cart.domain.exception.CartLimitExceededException;
import com.tractorstore.cart.domain.exception.OutOfStockException;
import com.tractorstore.cart.domain.exception.VariantNotFoundException;
import com.tractorstore.cart.domain.model.Cart;
import com.tractorstore.cart.domain.model.CartLine;
import com.tractorstore.cart.domain.port.out.CartRepository;
import com.tractorstore.catalog.api.CatalogApi;
import com.tractorstore.catalog.api.VariantView;
import com.tractorstore.inventory.api.InventoryApi;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

class AddCartItemServiceTest {

  private static final UUID SESSION = UUID.fromString("3f0c2a4e-8b1d-4c7a-9e5f-1a2b3c4d5e6f");
  private static final Instant T0 = Instant.parse("2026-12-04T10:00:00Z");
  private static final Instant NOW = Instant.parse("2026-12-04T12:00:00.123456Z");
  private static final VariantView CL_01_GR =
      new VariantView(
          "CL-01-GR", "CL-01", "Heritage Workhorse", "Verdant Field", new BigDecimal("5700"), "x");
  private static final CartView PRICED =
      new CartView(List.of(), 0, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);

  private final CatalogApi catalog = mock(CatalogApi.class);
  private final InventoryApi inventory = mock(InventoryApi.class);
  private final CartRepository carts = mock(CartRepository.class);
  private final CartPricing pricing = mock(CartPricing.class);
  private final AddCartItemService service =
      new AddCartItemService(catalog, inventory, carts, pricing, Clock.fixed(NOW, ZoneOffset.UTC));

  private Cart savedCart() {
    ArgumentCaptor<Cart> saved = ArgumentCaptor.forClass(Cart.class);
    verify(carts).save(saved.capture());
    return saved.getValue();
  }

  @Test
  void should_checkCatalogThenLockThenStockThenSaveThenPrice_when_adding() {
    when(catalog.findVariants(List.of("CL-01-GR"))).thenReturn(List.of(CL_01_GR));
    when(carts.lockOrCreate(SESSION)).thenReturn(Cart.empty(SESSION));
    when(inventory.availableUnits("CL-01-GR")).thenReturn(5);
    when(pricing.price(any())).thenReturn(PRICED);

    assertThat(service.add(SESSION, "CL-01-GR")).isSameAs(PRICED);

    InOrder order = inOrder(catalog, carts, inventory, pricing);
    order.verify(catalog).findVariants(List.of("CL-01-GR"));
    order.verify(carts).lockOrCreate(SESSION);
    order.verify(inventory).availableUnits("CL-01-GR");
    order.verify(carts).save(any());
    order.verify(pricing).price(any());
  }

  @Test
  void should_saveANewLineAddedNow_when_skuIsNotInTheCart() {
    when(catalog.findVariants(List.of("CL-01-GR"))).thenReturn(List.of(CL_01_GR));
    when(carts.lockOrCreate(SESSION)).thenReturn(Cart.empty(SESSION));
    when(inventory.availableUnits("CL-01-GR")).thenReturn(5);

    service.add(SESSION, "CL-01-GR");

    assertThat(savedCart().lines()).containsExactly(new CartLine("CL-01-GR", 1, NOW));
  }

  @Test
  void should_saveTheIncrementedLine_when_skuIsInTheCart() {
    when(catalog.findVariants(List.of("CL-01-GR"))).thenReturn(List.of(CL_01_GR));
    when(carts.lockOrCreate(SESSION))
        .thenReturn(Cart.restore(SESSION, List.of(new CartLine("CL-01-GR", 2, T0))));
    when(inventory.availableUnits("CL-01-GR")).thenReturn(5);

    service.add(SESSION, "CL-01-GR");

    Cart saved = savedCart();
    assertThat(saved.lines()).containsExactly(new CartLine("CL-01-GR", 3, T0));
    verify(pricing).price(saved);
  }

  @Test
  void should_failWithoutLockingOrSaving_when_skuIsNotInTheCatalog() {
    when(catalog.findVariants(List.of("XX-99-ZZ"))).thenReturn(List.of());

    assertThatThrownBy(() -> service.add(SESSION, "XX-99-ZZ"))
        .isInstanceOf(VariantNotFoundException.class)
        .hasMessageContaining("XX-99-ZZ")
        .extracting("code")
        .isEqualTo("VARIANT_NOT_FOUND");
    verifyNoInteractions(carts, inventory, pricing);
  }

  @Test
  void should_propagateAndNotSave_when_outOfStock() {
    when(catalog.findVariants(List.of("CL-01-GR"))).thenReturn(List.of(CL_01_GR));
    when(carts.lockOrCreate(SESSION)).thenReturn(Cart.empty(SESSION));
    when(inventory.availableUnits("CL-01-GR")).thenReturn(0);

    assertThatThrownBy(() -> service.add(SESSION, "CL-01-GR"))
        .isInstanceOf(OutOfStockException.class);
    verify(carts, never()).save(any());
    verifyNoInteractions(pricing);
  }

  @Test
  void should_propagateAndNotSave_when_aLimitIsReached() {
    when(catalog.findVariants(List.of("CL-01-GR"))).thenReturn(List.of(CL_01_GR));
    when(carts.lockOrCreate(SESSION))
        .thenReturn(
            Cart.restore(SESSION, List.of(new CartLine("CL-01-GR", Cart.MAX_QUANTITY, T0))));
    when(inventory.availableUnits("CL-01-GR")).thenReturn(500);

    assertThatThrownBy(() -> service.add(SESSION, "CL-01-GR"))
        .isInstanceOf(CartLimitExceededException.class);
    verify(carts, never()).save(any());
    verifyNoInteractions(pricing);
  }
}
