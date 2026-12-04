package com.tractorstore.shared.infrastructure.web;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletResponse;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class SecurityHeadersFilterTest {

  private final SecurityHeadersFilter filter = new SecurityHeadersFilter();
  private final MockHttpServletResponse response = new MockHttpServletResponse();

  @Test
  void addsNosniffToTheResponse() throws Exception {
    filter.doFilter(new MockHttpServletRequest(), response, (req, res) -> {});

    assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
  }

  @Test
  void headerIsAlreadySetWhenTheChainRuns() throws Exception {
    AtomicReference<String> seenByChain = new AtomicReference<>();
    FilterChain chain =
        (req, res) -> seenByChain.set(response.getHeader(SecurityHeadersFilter.HEADER));

    filter.doFilter(new MockHttpServletRequest(), response, chain);

    assertThat(seenByChain.get()).isEqualTo(SecurityHeadersFilter.VALUE);
  }

  @Test
  void headerSurvivesAnErrorFromTheChain() throws Exception {
    FilterChain failing = (req, res) -> ((HttpServletResponse) res).sendError(500);

    filter.doFilter(new MockHttpServletRequest(), response, failing);

    assertThat(response.getStatus()).isEqualTo(500);
    assertThat(response.getHeader(SecurityHeadersFilter.HEADER)).isEqualTo("nosniff");
  }
}
