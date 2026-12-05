package com.tractorstore.cart.infrastructure.web.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.tractorstore.cart.application.model.CartView;
import com.tractorstore.cart.application.port.in.GetCartUseCase;
import com.tractorstore.shared.infrastructure.web.GlobalExceptionHandler;
import com.tractorstore.shared.infrastructure.web.SessionCookies;
import com.tractorstore.shared.infrastructure.web.TraceIdFilter;
import jakarta.servlet.http.Cookie;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;

/** {@code SessionCookies} registers {@code SessionCookieProperties} (secure-cookie false). */
@WebMvcTest(CartController.class)
@Import({GlobalExceptionHandler.class, TraceIdFilter.class, SessionCookies.class})
class CartControllerTest {

  private static final String CART = "/api/v1/cart";
  private static final String VALID = "3f0c2a4e-8b1d-4c7a-9e5f-1a2b3c4d5e6f";
  private static final String SET_COOKIE =
      "ts_session=([0-9a-f-]{36}); Path=/; HttpOnly; SameSite=Lax";
  private static final CartView EMPTY =
      new CartView(
          List.of(), 0, new BigDecimal("0.00"), new BigDecimal("0.00"), new BigDecimal("0.00"));

  @Autowired private MockMvc mvc;

  @MockitoBean private GetCartUseCase getCart;

  @BeforeEach
  void emptyCart() {
    when(getCart.get(any())).thenReturn(EMPTY);
  }

  private UUID sessionPassedToTheUseCase() {
    ArgumentCaptor<UUID> session = ArgumentCaptor.forClass(UUID.class);
    verify(getCart).get(session.capture());
    return session.getValue();
  }

  @Test
  void should_returnTheExactEmptyShape_when_cartIsEmpty() throws Exception {
    mvc.perform(get(CART))
        .andExpect(status().isOk())
        .andExpect(
            content()
                .json(
                    """
                    {"items":[],"totalItems":0,"subTotal":0,"tax":0,"total":0}
                    """,
                    JsonCompareMode.STRICT));
  }

  @Test
  void should_returnTheItemsWithVariantIdAsSku_when_cartHasLines() throws Exception {
    when(getCart.get(any()))
        .thenReturn(
            new CartView(
                List.of(
                    new CartView.Item(
                        "AU-07",
                        "AU-07-YE",
                        "Field Pro",
                        "Sunflower",
                        new BigDecimal("5000"),
                        1,
                        "https://blueprint.the-tractor.store/cdn/img/product/400/AU-07-YE.webp")),
                1,
                new BigDecimal("5000.00"),
                new BigDecimal("1050.00"),
                new BigDecimal("6050.00")));

    mvc.perform(get(CART).cookie(new Cookie("ts_session", VALID)))
        .andExpect(status().isOk())
        .andExpect(
            content()
                .json(
                    """
                    {
                      "items": [{
                        "productId": "AU-07",
                        "variantId": "AU-07-YE",
                        "productName": "Field Pro",
                        "variantName": "Sunflower",
                        "price": 5000,
                        "quantity": 1,
                        "image": "https://blueprint.the-tractor.store/cdn/img/product/400/AU-07-YE.webp"
                      }],
                      "totalItems": 1,
                      "subTotal": 5000.00,
                      "tax": 1050.00,
                      "total": 6050.00
                    }
                    """,
                    JsonCompareMode.STRICT));
  }

  @Test
  void should_issueACookieAndPassTheNewSession_when_requestHasNoCookie() throws Exception {
    String setCookie =
        mvc.perform(get(CART))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getHeader(HttpHeaders.SET_COOKIE);

    assertThat(setCookie).matches(SET_COOKIE).doesNotContain("Secure");
    assertThat(sessionPassedToTheUseCase().toString())
        .isEqualTo(setCookie.substring("ts_session=".length(), setCookie.indexOf(';')));
  }

  @Test
  void should_issueANewCookieAndNeverUseTheReceivedValue_when_cookieIsNotAUuid() throws Exception {
    String setCookie =
        mvc.perform(get(CART).cookie(new Cookie("ts_session", "no-uuid")))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getHeader(HttpHeaders.SET_COOKIE);

    assertThat(setCookie).matches(SET_COOKIE).doesNotContain("no-uuid");
    assertThat(sessionPassedToTheUseCase().toString())
        .isEqualTo(setCookie.substring("ts_session=".length(), setCookie.indexOf(';')));
  }

  @Test
  void should_keepTheCookieAndPassItsSession_when_cookieIsValid() throws Exception {
    mvc.perform(get(CART).cookie(new Cookie("ts_session", VALID)))
        .andExpect(status().isOk())
        .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));

    assertThat(sessionPassedToTheUseCase()).isEqualTo(UUID.fromString(VALID));
  }
}
