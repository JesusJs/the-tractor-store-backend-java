package com.tractorstore.cart.infrastructure.web.controller;

import com.tractorstore.cart.application.port.in.GetCartUseCase;
import com.tractorstore.cart.infrastructure.web.dto.CartResponse;
import com.tractorstore.cart.infrastructure.web.mapper.CartDtoMapper;
import com.tractorstore.shared.infrastructure.web.ApiError;
import com.tractorstore.shared.infrastructure.web.SessionCookies;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Cart of the anonymous session, kept on the server per {@code ts_session} (ADR 0011, update
 * 2026-12-04). The session is resolved before the use case, so every response that reaches the
 * controller carries the cookie when it was missing (research R10). The current front calls it only
 * to obtain the {@code ts_session}.
 */
@RestController
@RequestMapping(CartPaths.BASE)
@Tag(name = "Cart", description = "Anonymous session cart")
class CartController {

  private final GetCartUseCase getCart;
  private final SessionCookies sessionCookies;

  CartController(GetCartUseCase getCart, SessionCookies sessionCookies) {
    this.getCart = getCart;
    this.sessionCookies = sessionCookies;
  }

  @GetMapping
  @Operation(
      summary = "Session cart",
      description =
          "Returns the saved cart of the session in first added order, with the real variant"
              + " price read from the catalog and 21 % VAT rounded HALF_UP. A session without"
              + " cart gets the empty one. Without a valid ts_session cookie it issues one:"
              + " Set-Cookie ts_session=<uuid>; Path=/; HttpOnly; SameSite=Lax (Secure in prod),"
              + " no Max-Age.")
  @ApiResponse(
      responseCode = "200",
      description = "Cart of the session",
      headers =
          @Header(
              name = "Set-Cookie",
              description = "ts_session, only when the request had no valid one"))
  @ApiResponse(
      responseCode = "500",
      description = "Unexpected error",
      content = @Content(schema = @Schema(implementation = ApiError.class)))
  CartResponse cart(HttpServletRequest request, HttpServletResponse response) {
    UUID session = sessionCookies.resolveOrIssue(request, response);
    return CartDtoMapper.response(getCart.get(session));
  }
}
