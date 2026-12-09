package com.tractorstore.cart.domain.exception;

import com.tractorstore.shared.error.InvalidRequestException;

/** A cart limit was reached. The message is fixed: it never reflects what the client sent. */
public class CartLimitExceededException extends InvalidRequestException {

  private CartLimitExceededException(String message) {
    super("VALIDATION_ERROR", message);
  }

  public static CartLimitExceededException lines() {
    return new CartLimitExceededException("Cart line limit reached");
  }

  public static CartLimitExceededException quantity() {
    return new CartLimitExceededException("Line quantity limit reached");
  }
}
