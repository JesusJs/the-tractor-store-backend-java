package com.tractorstore.shared.infrastructure.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Adds {@code X-Content-Type-Options: nosniff} to every response, before the chain runs, so that
 * errors, the 413 of {@link RequestBodyLimitFilter}, CORS rejections and actuator carry it too
 * (FR-015, ADR 0012).
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
public class SecurityHeadersFilter extends OncePerRequestFilter {

  public static final String HEADER = "X-Content-Type-Options";
  public static final String VALUE = "nosniff";

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    response.setHeader(HEADER, VALUE);
    chain.doFilter(request, response);
  }

  /**
   * Also on ERROR dispatches: a request that Tomcat rejects before the chain (for example a path
   * under /WEB-INF) only reaches the filters when it is forwarded to /error.
   */
  @Override
  protected boolean shouldNotFilterErrorDispatch() {
    return false;
  }
}
