package com.tractorstore;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.env.StandardEnvironment;

/**
 * The prod profile without {@code DB_URL} must not start and the failure must name the missing
 * variable (FR-019, AS4.5). No Testcontainers: it fails before any connection is attempted.
 */
class ProdProfileWithoutDbUrlIT {

  @Test
  void prodProfileWithoutDbUrlFailsNamingTheVariable() {
    String[] args = {"--DB_USER=nobody", "--DB_PASSWORD=nothing", "--server.port=0"};
    SpringApplicationBuilder builder =
        new SpringApplicationBuilder(TractorStoreApplication.class)
            .environment(new EnvironmentWithoutSystemVariables())
            .profiles("prod");

    assertThatThrownBy(() -> builder.run(args))
        .satisfies(
            error ->
                assertThat(Stream.iterate(error, cause -> cause != null, Throwable::getCause))
                    .anySatisfy(
                        cause ->
                            assertThat(cause.getMessage())
                                .contains("Could not resolve placeholder 'DB_URL'")));
  }

  /**
   * Leaves out the OS environment so the test stays deterministic even when the developer has
   * {@code DB_URL} exported.
   */
  private static final class EnvironmentWithoutSystemVariables extends StandardEnvironment {

    @Override
    protected void customizePropertySources(MutablePropertySources propertySources) {
      propertySources.addLast(
          new MapPropertySource(SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME, getSystemProperties()));
    }
  }
}
