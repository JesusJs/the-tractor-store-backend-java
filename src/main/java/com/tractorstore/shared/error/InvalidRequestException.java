package com.tractorstore.shared.error;

/** A request that is invalid for the current state (cart limits); not a conflict, so 400. */
public abstract class InvalidRequestException extends BusinessException {

  protected InvalidRequestException(String code, String message) {
    super(code, message);
  }

  @Override
  public ErrorKind kind() {
    return ErrorKind.INVALID;
  }
}
