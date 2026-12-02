package com.tractorstore;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.FileSystemResource;

/**
 * Republishing on startup is the only automatic retry of incomplete publications (FR-024, research
 * R13) and Flyway owns {@code event_publication} (V6): the retry ITs resubmit by hand, so a typo or
 * a profile overriding either property would otherwise pass CI (review PR #11 K1).
 */
class EventPublicationConfigurationTests {

  private static final Path RESOURCES = Path.of("src/main/resources");
  private static final String REPUBLISH_ON_RESTART =
      "spring.modulith.events.republish-outstanding-events-on-restart";
  private static final String SCHEMA_INITIALIZATION =
      "spring.modulith.events.jdbc.schema-initialization.enabled";

  static Stream<Path> profileFiles() throws IOException {
    try (Stream<Path> files = Files.list(RESOURCES)) {
      return files
          .filter(file -> file.getFileName().toString().matches("application-.+\\.ya?ml"))
          .toList()
          .stream();
    }
  }

  @Test
  void baseConfigurationRepublishesOnRestartAndLeavesTheSchemaToFlyway() throws IOException {
    List<PropertySource<?>> base = load(RESOURCES.resolve("application.yml"));

    assertThat(property(base, REPUBLISH_ON_RESTART)).isEqualTo(true);
    assertThat(property(base, SCHEMA_INITIALIZATION)).isEqualTo(false);
  }

  @Test
  void thereAreProfilesToCheck() throws IOException {
    assertThat(profileFiles()).isNotEmpty();
  }

  @ParameterizedTest
  @MethodSource("profileFiles")
  void noProfileOverridesEventPublicationSettings(Path file) throws IOException {
    List<PropertySource<?>> profile = load(file);

    assertThat(property(profile, REPUBLISH_ON_RESTART)).isIn(null, "true", true);
    assertThat(property(profile, SCHEMA_INITIALIZATION)).isIn(null, "false", false);
  }

  private static List<PropertySource<?>> load(Path file) throws IOException {
    return new YamlPropertySourceLoader()
        .load(file.getFileName().toString(), new FileSystemResource(file));
  }

  private static Object property(List<PropertySource<?>> sources, String name) {
    return sources.stream()
        .map(source -> source.getProperty(name))
        .filter(value -> value != null)
        .map(value -> value instanceof CharSequence text ? text.toString() : value)
        .findFirst()
        .orElse(null);
  }
}
