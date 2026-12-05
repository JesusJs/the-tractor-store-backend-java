package com.tractorstore.cart.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import com.tractorstore.cart.domain.model.CartAmounts.PricedQuantity;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Same 21 % VAT HALF_UP cases as the order receipt ({@code VatTest}, SC-002). */
class CartAmountsTest {

  @ParameterizedTest
  @CsvSource({
    "0.05, 0.01, 0.06",
    "0.02, 0.00, 0.02",
    "2.50, 0.53, 3.03",
    "5000, 1050.00, 6050.00",
    "43065000, 9043650.00, 52108650.00"
  })
  void should_applyTwentyOnePercentHalfUp_when_oneUnit(String subTotal, String tax, String total) {
    CartAmounts amounts = CartAmounts.of(List.of(new PricedQuantity(new BigDecimal(subTotal), 1)));

    assertThat(amounts.subTotal()).isEqualTo(new BigDecimal(subTotal).setScale(2));
    assertThat(amounts.tax()).isEqualTo(new BigDecimal(tax));
    assertThat(amounts.total()).isEqualTo(new BigDecimal(total));
  }

  @Test
  void should_multiplyPriceByQuantityAndSum_when_severalLines() {
    CartAmounts amounts =
        CartAmounts.of(
            List.of(
                new PricedQuantity(new BigDecimal("5700"), 2),
                new PricedQuantity(new BigDecimal("5000"), 1)));

    assertThat(amounts.subTotal()).isEqualTo(new BigDecimal("16400.00"));
    assertThat(amounts.tax()).isEqualTo(new BigDecimal("3444.00"));
    assertThat(amounts.total()).isEqualTo(new BigDecimal("19844.00"));
  }

  @Test
  void should_beZeroWithScaleTwo_when_noLines() {
    CartAmounts amounts = CartAmounts.of(List.of());

    assertThat(amounts.subTotal()).isEqualTo(new BigDecimal("0.00"));
    assertThat(amounts.tax()).isEqualTo(new BigDecimal("0.00"));
    assertThat(amounts.total()).isEqualTo(new BigDecimal("0.00"));
  }
}
