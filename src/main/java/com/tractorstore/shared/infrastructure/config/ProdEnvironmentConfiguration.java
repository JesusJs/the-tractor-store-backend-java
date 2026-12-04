package com.tractorstore.shared.infrastructure.config;

import java.util.List;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.util.StringUtils;

/**
 * In the prod profile the database variables are required: a missing or blank one stops the startup
 * before any bean is created, with an error that names it ({@code Could not resolve placeholder
 * 'DB_URL'}, {@code Environment variable DB_URL is blank}) instead of a Hikari message about the
 * URL format (FR-019, review 001 #11, review 006 #9). Lives in {@code shared} as a technical
 * startup check (ADR 0012, constitution II).
 */
@Configuration(proxyBeanMethods = false)
@Profile("prod")
public class ProdEnvironmentConfiguration {

  /** The placeholders of {@code application-prod.yml}; a test keeps both lists equal. */
  static final List<String> REQUIRED = List.of("DB_URL", "DB_USER", "DB_PASSWORD");

  @Bean
  static BeanFactoryPostProcessor requireDatabaseVariables(Environment environment) {
    return beanFactory -> REQUIRED.forEach(name -> requireText(environment, name));
  }

  private static void requireText(Environment environment, String name) {
    String value = environment.resolveRequiredPlaceholders("${" + name + "}");
    if (!StringUtils.hasText(value)) {
      throw new IllegalStateException("Environment variable " + name + " is blank");
    }
  }
}
