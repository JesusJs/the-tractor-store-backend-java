package com.tractorstore.cart.infrastructure.web.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.tractorstore.cart.application.model.CartView;
import com.tractorstore.cart.application.port.in.AddCartItemUseCase;
import com.tractorstore.cart.application.port.in.GetCartUseCase;
import com.tractorstore.cart.application.port.in.RemoveCartItemUseCase;
import com.tractorstore.cart.domain.exception.CartLimitExceededException;
import com.tractorstore.cart.domain.exception.OutOfStockException;
import com.tractorstore.cart.domain.exception.VariantNotFoundException;
import com.tractorstore.shared.infrastructure.web.GlobalExceptionHandler;
import com.tractorstore.shared.infrastructure.web.JsonCoercionConfiguration;
import com.tractorstore.shared.infrastructure.web.SessionCookies;
import com.tractorstore.shared.infrastructure.web.TraceIdFilter;
import jakarta.servlet.http.Cookie;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** {@code SessionCookies} registers {@code SessionCookieProperties} (secure-cookie false). */
@WebMvcTest(CartController.class)
@Import({
  GlobalExceptionHandler.class,
  TraceIdFilter.class,
  SessionCookies.class,
  JsonCoercionConfiguration.class
})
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
  @MockitoBean private AddCartItemUseCase addItem;
  @MockitoBean private RemoveCartItemUseCase removeItem;

  @BeforeEach
  void emptyCart() {
    when(getCart.get(any())).thenReturn(EMPTY);
    when(addItem.add(any(), any())).thenReturn(EMPTY);
    when(removeItem.remove(any(), any())).thenReturn(EMPTY);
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

  // --- POST /items and DELETE /items/{sku} (US2) ---

  private static final String ITEMS = CART + "/items";

  private ResultActions postItem(String json, Cookie... cookies) throws Exception {
    var request = post(ITEMS).contentType(MediaType.APPLICATION_JSON).content(json);
    return cookies.length == 0 ? mvc.perform(request) : mvc.perform(request.cookie(cookies));
  }

  private static String sessionOf(String setCookie) {
    assertThat(setCookie).matches(SET_COOKIE);
    return setCookie.substring("ts_session=".length(), setCookie.indexOf(';'));
  }

  @Test
  void should_returnTheCartAndPassOnlyTheSku_when_postingAValidBody() throws Exception {
    postItem(
            """
            {"sku":"CL-01-GR","quantity":5,"price":1}
            """,
            new Cookie("ts_session", VALID))
        .andExpect(status().isOk())
        .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE))
        .andExpect(
            content()
                .json(
                    """
                    {"items":[],"totalItems":0,"subTotal":0,"tax":0,"total":0}
                    """,
                    JsonCompareMode.STRICT));

    verify(addItem).add(UUID.fromString(VALID), "CL-01-GR");
  }

  @Test
  void should_issueACookieAndAddToTheNewSession_when_postingWithoutCookie() throws Exception {
    String setCookie =
        postItem("{\"sku\":\"CL-01-GR\"}")
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getHeader(HttpHeaders.SET_COOKIE);

    verify(addItem).add(UUID.fromString(sessionOf(setCookie)), "CL-01-GR");
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "{}",
        "{\"sku\":\"\"}",
        "{\"sku\":\"XXXXXXXXXXXXXXXXXXXXX\"}",
        "{\"sku\":\"<script>\"}"
      })
  void should_beAValidationErrorWithoutTheValueNorCookie_when_skuIsInvalid(String json)
      throws Exception {
    postItem(json)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
        .andExpect(jsonPath("$.details.sku").exists())
        .andExpect(content().string(not(containsString("<script>"))))
        .andExpect(content().string(not(containsString("XXXXXXXXXXXXXXXXXXXXX"))))
        .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));

    verifyNoInteractions(addItem);
  }

  @ParameterizedTest
  @ValueSource(strings = {"{\"sku\":123}", "{\"sku\":1.5}", "{\"sku\":true}", "{"})
  void should_beAMalformedRequestWithoutCookie_when_bodyIsUnreadable(String json) throws Exception {
    postItem(json)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"))
        .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));

    verifyNoInteractions(addItem);
  }

  @Test
  void should_be404WithTheCookie_when_variantIsUnknown() throws Exception {
    when(addItem.add(any(), eq("XX-99-ZZ"))).thenThrow(new VariantNotFoundException("XX-99-ZZ"));

    postItem("{\"sku\":\"XX-99-ZZ\"}")
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("VARIANT_NOT_FOUND"))
        .andExpect(header().string(HttpHeaders.SET_COOKIE, matchesPattern(SET_COOKIE)));
  }

  @Test
  void should_be409WithTheCookie_when_outOfStock() throws Exception {
    when(addItem.add(any(), eq("CL-01-GR"))).thenThrow(new OutOfStockException("CL-01-GR"));

    postItem("{\"sku\":\"CL-01-GR\"}")
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("OUT_OF_STOCK"))
        .andExpect(header().string(HttpHeaders.SET_COOKIE, matchesPattern(SET_COOKIE)));
  }

  @Test
  void should_be400WithoutDetailsAndWithTheCookie_when_aLimitIsReached() throws Exception {
    when(addItem.add(any(), eq("CL-01-GR"))).thenThrow(CartLimitExceededException.lines());

    postItem("{\"sku\":\"CL-01-GR\"}")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
        .andExpect(jsonPath("$.details").doesNotExist())
        .andExpect(header().string(HttpHeaders.SET_COOKIE, matchesPattern(SET_COOKIE)));
  }

  @Test
  void should_be500WithoutInternalsAndWithTheCookie_when_theUseCaseFails() throws Exception {
    when(addItem.add(any(), any()))
        .thenThrow(new RuntimeException("connection refused to db-host"));

    postItem("{\"sku\":\"CL-01-GR\"}")
        .andExpect(status().isInternalServerError())
        .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
        .andExpect(content().string(not(containsString("db-host"))))
        .andExpect(content().string(not(containsString("RuntimeException"))))
        .andExpect(header().string(HttpHeaders.SET_COOKIE, matchesPattern(SET_COOKIE)));
  }

  @Test
  void should_returnTheCart_when_deletingASku() throws Exception {
    mvc.perform(delete(ITEMS + "/CL-01-GR").cookie(new Cookie("ts_session", VALID)))
        .andExpect(status().isOk())
        .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE))
        .andExpect(jsonPath("$.totalItems").value(0));

    verify(removeItem).remove(UUID.fromString(VALID), "CL-01-GR");
  }

  @Test
  void should_issueACookieAndRemoveFromTheNewSession_when_deletingWithoutCookie() throws Exception {
    String setCookie =
        mvc.perform(delete(ITEMS + "/CL-01-GR"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getHeader(HttpHeaders.SET_COOKIE);

    verify(removeItem).remove(UUID.fromString(sessionOf(setCookie)), "CL-01-GR");
  }

  @ParameterizedTest
  @ValueSource(strings = {"XXXXXXXXXXXXXXXXXXXXX", "CL_01", "CL.01"})
  void should_beAValidationError_when_deletingAnInvalidSku(String sku) throws Exception {
    mvc.perform(delete(ITEMS + "/" + sku))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

    verifyNoInteractions(removeItem);
  }

  // --- GET /mini (US3) ---

  @Test
  void should_returnOnlyTheTotalItems_when_gettingTheMiniCart() throws Exception {
    when(getCart.get(any()))
        .thenReturn(
            new CartView(
                List.of(
                    new CartView.Item(
                        "CL-01", "CL-01-GR", "A", "B", new BigDecimal("5700"), 2, "x"),
                    new CartView.Item(
                        "CL-02", "CL-02-BL", "C", "D", new BigDecimal("100"), 1, "y")),
                3,
                new BigDecimal("11500.00"),
                new BigDecimal("2415.00"),
                new BigDecimal("13915.00")));

    mvc.perform(get(CART + "/mini").cookie(new Cookie("ts_session", VALID)))
        .andExpect(status().isOk())
        .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE))
        .andExpect(content().json("{\"totalItems\":3}", JsonCompareMode.STRICT));
  }

  @Test
  void should_issueACookieAndReturnZero_when_miniCartHasNoCookie() throws Exception {
    String setCookie =
        mvc.perform(get(CART + "/mini"))
            .andExpect(status().isOk())
            .andExpect(content().json("{\"totalItems\":0}", JsonCompareMode.STRICT))
            .andReturn()
            .getResponse()
            .getHeader(HttpHeaders.SET_COOKIE);

    assertThat(setCookie).matches(SET_COOKIE);
    assertThat(sessionPassedToTheUseCase().toString())
        .isEqualTo(setCookie.substring("ts_session=".length(), setCookie.indexOf(';')));
  }
}
