package com.tractorstore;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.StandardEnvironment;

/**
 * Each prod database variable is required on its own, and outside prod none is (FR-019). The OS
 * environment is removed so a developer's exported variables do not change the result.
 */
class ProdEnvironmentConfigurationTests {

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

  @Test
  void prodFailsNamingTheMissingPassword() {
    prod()
        .withPropertyValues("DB_URL=jdbc:postgresql://db/tractor", "DB_USER=u")
        .run(
            context ->
                assertThat(context)
                    .getFailure()
                    .hasMessageContaining("Could not resolve placeholder 'DB_PASSWORD'"));
  }

  @Test
  void otherProfilesDoNotRequireTheVariables() {
    runner.run(context -> assertThat(context).hasNotFailed());
  }
}
