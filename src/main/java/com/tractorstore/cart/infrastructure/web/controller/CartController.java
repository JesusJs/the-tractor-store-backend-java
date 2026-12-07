package com.tractorstore.cart.infrastructure.web.controller;

import com.tractorstore.cart.application.port.in.AddCartItemUseCase;
import com.tractorstore.cart.application.port.in.GetCartUseCase;
import com.tractorstore.cart.application.port.in.RemoveCartItemUseCase;
import com.tractorstore.cart.infrastructure.web.dto.AddCartItemRequest;
import com.tractorstore.cart.infrastructure.web.dto.CartResponse;
import com.tractorstore.cart.infrastructure.web.dto.MiniCartResponse;
import com.tractorstore.cart.infrastructure.web.mapper.CartDtoMapper;
import com.tractorstore.shared.infrastructure.web.ApiError;
import com.tractorstore.shared.infrastructure.web.InputPatterns;
import com.tractorstore.shared.infrastructure.web.SessionCookies;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Cart of the anonymous session, kept on the server per {@code ts_session} (ADR 0011, update
 * 2026-12-04). The session is resolved before the use case, so every response that reaches the
 * controller carries the cookie when it was missing (research R10); a 400 of body or path
 * validation does not, because Spring rejects the request before this controller runs. The path
 * constraints sit on the parameter and the class has no {@code @Validated}: Spring MVC's own method
 * validation then raises {@code HandlerMethodValidationException}, which becomes a 400
 * VALIDATION_ERROR (with {@code @Validated} a {@code ConstraintViolationException} would be a 500).
 */
@RestController
@RequestMapping(CartPaths.BASE)
@Tag(name = "Cart", description = "Anonymous session cart")
class CartController {

  private final GetCartUseCase getCart;
  private final AddCartItemUseCase addItem;
  private final RemoveCartItemUseCase removeItem;
  private final SessionCookies sessionCookies;

  CartController(
      GetCartUseCase getCart,
      AddCartItemUseCase addItem,
      RemoveCartItemUseCase removeItem,
      SessionCookies sessionCookies) {
    this.getCart = getCart;
    this.addItem = addItem;
    this.removeItem = removeItem;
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

  @GetMapping(CartPaths.MINI)
  @Operation(
      summary = "Mini cart",
      description =
          "Number of units in the session cart, the same value as totalItems of the full cart (0"
              + " if empty). Without a valid ts_session cookie it issues one.")
  @ApiResponse(
      responseCode = "200",
      description = "Units in the cart",
      headers =
          @Header(
              name = "Set-Cookie",
              description = "ts_session, only when the request had no valid one"))
  @ApiResponse(
      responseCode = "500",
      description = "Unexpected error",
      content = @Content(schema = @Schema(implementation = ApiError.class)))
  MiniCartResponse mini(HttpServletRequest request, HttpServletResponse response) {
    UUID session = sessionCookies.resolveOrIssue(request, response);
    return new MiniCartResponse(getCart.get(session).totalItems());
  }

  @PostMapping(CartPaths.ITEMS)
  @Operation(
      summary = "Add one unit of a variant",
      description =
          "Adds one unit of the SKU to the session cart. Checks, in order: body, SKU in the"
              + " catalog (404), limits of 50 lines and 99 units per line (400), stock (409). No"
              + " error changes the cart. Fields other than sku are ignored. Without a valid"
              + " ts_session cookie it issues one, except on a 400 of body validation.")
  @ApiResponse(
      responseCode = "200",
      description = "Cart after the add",
      headers =
          @Header(
              name = "Set-Cookie",
              description =
                  "ts_session, only when the request had no valid one; never on a 400"
                      + " of body validation"))
  @ApiResponse(
      responseCode = "400",
      description =
          "Malformed body (MALFORMED_REQUEST), invalid sku or cart limit reached"
              + " (VALIDATION_ERROR)",
      content = @Content(schema = @Schema(implementation = ApiError.class)))
  @ApiResponse(
      responseCode = "404",
      description = "Unknown variant (VARIANT_NOT_FOUND)",
      content = @Content(schema = @Schema(implementation = ApiError.class)))
  @ApiResponse(
      responseCode = "409",
      description = "Not enough stock (OUT_OF_STOCK)",
      content = @Content(schema = @Schema(implementation = ApiError.class)))
  @ApiResponse(
      responseCode = "413",
      description = "Body larger than 64 KB (PAYLOAD_TOO_LARGE)",
      content = @Content(schema = @Schema(implementation = ApiError.class)))
  @ApiResponse(
      responseCode = "500",
      description = "Unexpected error; the cart is not changed",
      content = @Content(schema = @Schema(implementation = ApiError.class)))
  CartResponse add(
      @Valid @RequestBody AddCartItemRequest body,
      HttpServletRequest request,
      HttpServletResponse response) {
    UUID session = sessionCookies.resolveOrIssue(request, response);
    return CartDtoMapper.response(addItem.add(session, body.sku()));
  }

  @DeleteMapping(CartPaths.ITEMS + "/{sku}")
  @Operation(
      summary = "Remove a variant",
      description =
          "Removes the whole line of the SKU; the other lines stay. Idempotent: a SKU that is not"
              + " in the cart returns the cart unchanged. Without a valid ts_session cookie it"
              + " issues one.")
  @ApiResponse(
      responseCode = "200",
      description = "Cart after the removal",
      headers =
          @Header(
              name = "Set-Cookie",
              description = "ts_session, only when the request had no valid one"))
  @ApiResponse(
      responseCode = "400",
      description = "Invalid sku (VALIDATION_ERROR)",
      content = @Content(schema = @Schema(implementation = ApiError.class)))
  @ApiResponse(
      responseCode = "500",
      description = "Unexpected error",
      content = @Content(schema = @Schema(implementation = ApiError.class)))
  CartResponse remove(
      @PathVariable
          @Size(max = 20) @Pattern(regexp = InputPatterns.CATALOG_ID, message = InputPatterns.CATALOG_ID_MESSAGE) String sku,
      HttpServletRequest request,
      HttpServletResponse response) {
    UUID session = sessionCookies.resolveOrIssue(request, response);
    return CartDtoMapper.response(removeItem.remove(session, sku));
  }
}
