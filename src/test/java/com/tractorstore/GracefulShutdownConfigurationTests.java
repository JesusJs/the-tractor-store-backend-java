package com.tractorstore;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.FileSystemResource;

/**
 * On SIGTERM the async notifications listener gets 10 s to finish and each lifecycle phase waits 10
 * s, in the profiles of the tests and the dev run ({@code test,dev}) and in the demo ({@code prod})
 * (FR-013, FR-014, review 006 #3). The effective value is the last profile file that sets it,
 * falling back to {@code application.yml}.
 */
class GracefulShutdownConfigurationTests {

  private static final Path RESOURCES = Path.of("src/main/resources");

  @ParameterizedTest
  @ValueSource(strings = {"test,dev", "prod"})
  void shutdownWaitsForTheListenerAndEachPhase(String profiles) throws IOException {
    List<List<PropertySource<?>>> files = filesFor(profiles);

    assertThat(effective(files, "spring.task.execution.shutdown.await-termination"))
        .isEqualTo(true);
    assertThat(effective(files, "spring.task.execution.shutdown.await-termination-period"))
        .isEqualTo("10s");
    assertThat(effective(files, "spring.lifecycle.timeout-per-shutdown-phase")).isEqualTo("10s");
    // FR-014: graceful is the default since Boot 3.4; no profile may switch it to immediate.
    assertThat(effective(files, "server.shutdown")).isIn(null, "graceful");
  }

  private static List<List<PropertySource<?>>> filesFor(String profiles) throws IOException {
    List<List<PropertySource<?>>> files = new ArrayList<>();
    files.add(load("application.yml"));
    for (String profile : profiles.split(",")) {
      files.add(load("application-" + profile + ".yml"));
    }
    return files;
  }

  private static Object effective(List<List<PropertySource<?>>> files, String name) {
    Object value = null;
    for (List<PropertySource<?>> file : files) {
      for (PropertySource<?> source : file) {
        Object candidate = source.getProperty(name);
        if (candidate != null) {
          value = candidate instanceof CharSequence text ? text.toString() : candidate;
        }
      }
    }
    return value;
  }

  private static List<PropertySource<?>> load(String fileName) throws IOException {
    return new YamlPropertySourceLoader()
        .load(fileName, new FileSystemResource(RESOURCES.resolve(fileName)));
  }
}
