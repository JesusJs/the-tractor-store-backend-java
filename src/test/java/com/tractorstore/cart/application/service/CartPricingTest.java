package com.tractorstore.cart.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.tractorstore.cart.application.model.CartView;
import com.tractorstore.cart.domain.model.Cart;
import com.tractorstore.cart.domain.model.CartLine;
import com.tractorstore.catalog.api.CatalogApi;
import com.tractorstore.catalog.api.VariantView;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class CartPricingTest {

  private static final UUID SESSION = UUID.fromString("3f0c2a4e-8b1d-4c7a-9e5f-1a2b3c4d5e6f");
  private static final Instant T0 = Instant.parse("2026-12-04T10:00:00Z");
  private static final String CDN = "https://blueprint.the-tractor.store/cdn/img/product/400/";

  private static final VariantView CL_01_GR =
      new VariantView(
          "CL-01-GR",
          "CL-01",
          "Heritage Workhorse",
          "Verdant Field",
          new BigDecimal("5700"),
          CDN + "CL-01-GR.webp");
  private static final VariantView AU_07_YE =
      new VariantView(
          "AU-07-YE",
          "AU-07",
          "Field Pro",
          "Sunflower",
          new BigDecimal("5000"),
          CDN + "AU-07-YE.webp");

  private final CatalogApi catalog = mock(CatalogApi.class);
  private final CartPricing pricing = new CartPricing(catalog);

  private static Cart cart(CartLine... lines) {
    return Cart.restore(SESSION, List.of(lines));
  }

  @Test
  void should_askTheCatalogOnceWithAllSkus_when_cartHasLines() {
    when(catalog.findVariants(any())).thenReturn(List.of(CL_01_GR, AU_07_YE));

    pricing.price(cart(new CartLine("CL-01-GR", 2, T0), new CartLine("AU-07-YE", 1, T0)));

    @SuppressWarnings("unchecked")
    ArgumentCaptor<Collection<String>> skus = ArgumentCaptor.forClass(Collection.class);
    verify(catalog, times(1)).findVariants(skus.capture());
    assertThat(skus.getValue()).containsExactlyInAnyOrder("CL-01-GR", "AU-07-YE");
  }

  @Test
  void should_notCallTheCatalog_when_cartIsEmpty() {
    CartView view = pricing.price(Cart.empty(SESSION));

    verifyNoInteractions(catalog);
    assertThat(view.items()).isEmpty();
    assertThat(view.totalItems()).isZero();
    assertThat(view.subTotal()).isEqualTo(new BigDecimal("0.00"));
    assertThat(view.tax()).isEqualTo(new BigDecimal("0.00"));
    assertThat(view.total()).isEqualTo(new BigDecimal("0.00"));
  }

  @Test
  void should_fillEachItemFromTheCatalogWithTheCartQuantity_when_priced() {
    when(catalog.findVariants(any())).thenReturn(List.of(AU_07_YE));

    CartView view = pricing.price(cart(new CartLine("AU-07-YE", 3, T0)));

    assertThat(view.items())
        .containsExactly(
            new CartView.Item(
                "AU-07",
                "AU-07-YE",
                "Field Pro",
                "Sunflower",
                new BigDecimal("5000"),
                3,
                CDN + "AU-07-YE.webp"));
  }

  @Test
  void should_keepTheCartOrder_when_theCatalogReturnsAnotherOrder() {
    when(catalog.findVariants(any())).thenReturn(List.of(AU_07_YE, CL_01_GR));

    CartView view =
        pricing.price(
            cart(new CartLine("CL-01-GR", 2, T0), new CartLine("AU-07-YE", 1, T0.plusSeconds(1))));

    assertThat(view.items()).extracting(CartView.Item::sku).containsExactly("CL-01-GR", "AU-07-YE");
  }

  @Test
  void should_computeTotalsWithTwentyOnePercentVat_when_priced() {
    when(catalog.findVariants(any())).thenReturn(List.of(CL_01_GR, AU_07_YE));

    CartView view =
        pricing.price(cart(new CartLine("CL-01-GR", 2, T0), new CartLine("AU-07-YE", 1, T0)));

    assertThat(view.totalItems()).isEqualTo(3);
    assertThat(view.subTotal()).isEqualTo(new BigDecimal("16400.00"));
    assertThat(view.tax()).isEqualTo(new BigDecimal("3444.00"));
    assertThat(view.total()).isEqualTo(new BigDecimal("19844.00"));
  }

  @Test
  void should_omitLinesWhoseSkuIsNoLongerInTheCatalog_when_priced() {
    when(catalog.findVariants(any())).thenReturn(List.of(AU_07_YE));

    CartView view =
        pricing.price(cart(new CartLine("XX-99-ZZ", 4, T0), new CartLine("AU-07-YE", 1, T0)));

    assertThat(view.items()).extracting(CartView.Item::sku).containsExactly("AU-07-YE");
    assertThat(view.totalItems()).isEqualTo(1);
    assertThat(view.subTotal()).isEqualTo(new BigDecimal("5000.00"));
    assertThat(view.total()).isEqualTo(new BigDecimal("6050.00"));
  }
}
