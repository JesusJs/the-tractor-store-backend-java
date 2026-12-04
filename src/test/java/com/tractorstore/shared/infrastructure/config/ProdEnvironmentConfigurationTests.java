package com.tractorstore.shared.infrastructure.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.FieldSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.StandardEnvironment;

/**
 * Each prod database variable is required on its own, and outside prod none is (FR-019). The OS
 * environment is removed so a developer's exported variables do not change the result.
 */
class ProdEnvironmentConfigurationTests {

  private static final List<String> VARIABLES = ProdEnvironmentConfiguration.REQUIRED;
  private static final Pattern PLACEHOLDER = Pattern.compile("\\$\\{([A-Z_]+)}");

  private final ApplicationContextRunner runner =
      new ApplicationContextRunner()
          .withInitializer(
              context ->
                  context
                      .getEnvironment()
                      .getPropertySources()
                      .remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME))
          .withUserConfiguration(ProdEnvironmentConfiguration.class);

  private ApplicationContextRunner prod() {
    return runner.withInitializer(context -> context.getEnvironment().setActiveProfiles("prod"));
  }

  @Test
  void prodStartsWhenEveryDatabaseVariableIsSet() {
    prod()
        .withPropertyValues("DB_URL=jdbc:postgresql://db/tractor", "DB_USER=u", "DB_PASSWORD=p")
        .run(context -> assertThat(context).hasNotFailed());
  }

  @ParameterizedTest
  @FieldSource("VARIABLES")
  void prodFailsNamingTheMissingVariable(String missing) {
    prod()
        .withPropertyValues(allExcept(missing))
        .run(
            context ->
                assertThat(context)
                    .getFailure()
                    .hasMessageContaining("Could not resolve placeholder '" + missing + "'"));
  }

  @ParameterizedTest
  @FieldSource("VARIABLES")
  void prodFailsNamingTheBlankVariable(String blank) {
    prod()
        .withPropertyValues(allExcept(blank))
        .withPropertyValues(blank + "= ")
        .run(
            context ->
                assertThat(context)
                    .getFailure()
                    .hasMessageContaining("Environment variable " + blank + " is blank"));
  }

  @Test
  void otherProfilesDoNotRequireTheVariables() {
    runner.run(context -> assertThat(context).hasNotFailed());
  }

  @Test
  void requiredVariablesAreExactlyThePlaceholdersOfTheProdProfile() throws IOException {
    String prodYaml = Files.readString(Path.of("src/main/resources/application-prod.yml"));

    assertThat(PLACEHOLDER.matcher(prodYaml).results().map(match -> match.group(1)).toList())
        .containsExactlyInAnyOrderElementsOf(VARIABLES);
  }

  private static String[] allExcept(String variable) {
    return VARIABLES.stream()
        .filter(name -> !name.equals(variable))
        .map(name -> name + "=value")
        .toArray(String[]::new);
  }
}
