package com.tractorstore.shared.infrastructure.web;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.ServletInputStream;
import jakarta.servlet.ServletRequest;
import java.io.BufferedReader;
import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import tools.jackson.databind.json.JsonMapper;

class RequestBodyLimitFilterTest {

  private static final int LIMIT = RequestBodyLimitFilter.MAX_BODY_BYTES;
  private static final String EXPECTED_BODY =
      "{\"code\":\"PAYLOAD_TOO_LARGE\",\"message\":\"Payload too large\",\"traceId\":\"abc123\"}";

  private final RequestBodyLimitFilter filter =
      new RequestBodyLimitFilter(JsonMapper.builder().build());
  private final MockHttpServletResponse response = new MockHttpServletResponse();
  private final MockFilterChain chain = new MockFilterChain();

  @BeforeEach
  void traceIdAsTraceIdFilterWouldSetIt() {
    MDC.put(TraceIdFilter.MDC_KEY, "abc123");
    response.setHeader(TraceIdFilter.HEADER, "abc123");
  }

  @AfterEach
  void clearMdc() {
    MDC.remove(TraceIdFilter.MDC_KEY);
  }

  @Test
  void contentLengthAtTheLimitPassesTheSameRequestUnread() throws Exception {
    TrackingRequest request = new TrackingRequest("POST", bytes(LIMIT), false);

    filter.doFilter(request, response, chain);

    assertThat(chain.getRequest()).isSameAs(request);
    assertThat(request.bodyRead).isFalse();
  }

  @Test
  void contentLengthOverTheLimitIsRejectedWithoutReadingTheBody() throws Exception {
    TrackingRequest request = new TrackingRequest("POST", bytes(LIMIT + 1), false);

    filter.doFilter(request, response, chain);

    assertPayloadTooLarge();
    assertThat(request.bodyRead).isFalse();
  }

  @Test
  void getWithLargeContentLengthIsRejected() throws Exception {
    filter.doFilter(new TrackingRequest("GET", bytes(102_400), false), response, chain);

    assertPayloadTooLarge();
  }

  @Test
  void chunkedBodyOverTheLimitIsRejected() throws Exception {
    filter.doFilter(new TrackingRequest("POST", bytes(LIMIT + 1), true), response, chain);

    assertPayloadTooLarge();
  }

  /**
   * Memory stays bounded (ADR 0012): with no declared length, so the 413 can only come from the
   * bounded read and not from Content-Length, a large chunked body is read one byte past the limit
   * and no further.
   */
  @Test
  void chunkedBodyIsReadAtMostOneBytePastTheLimit() throws Exception {
    TrackingRequest request = new TrackingRequest("POST", bytes(10 * LIMIT), true);
    assertThat(request.getContentLengthLong()).isEqualTo(-1);

    filter.doFilter(request, response, chain);

    assertPayloadTooLarge();
    assertThat(request.getInputStream().available()).isEqualTo(10 * LIMIT - (LIMIT + 1));
  }

  @Test
  void chunkedBodyAtTheLimitIsReplayedToTheChain() throws Exception {
    byte[] body = bytes(LIMIT);

    filter.doFilter(new TrackingRequest("POST", body, true), response, chain);

    ServletRequest passed = chain.getRequest();
    assertThat(passed).isNotNull();
    assertThat(passed.getContentLength()).isEqualTo(LIMIT);
    assertThat(passed.getContentLengthLong()).isEqualTo(LIMIT);
    assertThat(passed.getInputStream().readAllBytes()).isEqualTo(body);
    assertThat(response.getStatus()).isEqualTo(200);
  }

  @Test
  void chunkedBodyCanAlsoBeReadAsText() throws Exception {
    byte[] body = "{\"firstName\":\"Ñandú\"}".getBytes(StandardCharsets.UTF_8);
    TrackingRequest request = new TrackingRequest("POST", body, true);
    request.setCharacterEncoding("UTF-8");

    filter.doFilter(request, response, chain);

    StringBuilder text = new StringBuilder();
    chain.getRequest().getReader().lines().forEach(text::append);
    assertThat(text).hasToString("{\"firstName\":\"Ñandú\"}");
  }

  @Test
  void requestWithoutBodyPassesUntouched() throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/cart");

    filter.doFilter(request, response, chain);

    assertThat(chain.getRequest()).isSameAs(request);
  }

  private void assertPayloadTooLarge() throws Exception {
    assertThat(chain.getRequest()).isNull();
    assertThat(response.getStatus()).isEqualTo(413);
    assertThat(response.getContentType()).startsWith("application/json");
    assertThat(response.getHeader("Connection")).isEqualTo("close");
    assertThat(response.getContentAsString()).isEqualTo(EXPECTED_BODY);
  }

  private static byte[] bytes(int size) {
    byte[] bytes = new byte[size];
    Arrays.fill(bytes, (byte) 'a');
    return bytes;
  }

  /**
   * Records whether the body was read; chunked requests report an unknown length (-1) and a {@code
   * Transfer-Encoding: chunked} header, as Tomcat does.
   */
  private static final class TrackingRequest extends MockHttpServletRequest {

    private final boolean chunked;
    private boolean bodyRead;

    TrackingRequest(String method, byte[] body, boolean chunked) {
      super(method, "/api/v1/orders");
      this.chunked = chunked;
      setContent(body);
      if (chunked) {
        addHeader("Transfer-Encoding", "chunked");
      }
    }

    @Override
    public int getContentLength() {
      return chunked ? -1 : super.getContentLength();
    }

    @Override
    public long getContentLengthLong() {
      return chunked ? -1 : super.getContentLengthLong();
    }

    @Override
    public ServletInputStream getInputStream() {
      bodyRead = true;
      return super.getInputStream();
    }

    @Override
    public BufferedReader getReader() throws UnsupportedEncodingException {
      bodyRead = true;
      return super.getReader();
    }
  }
}
