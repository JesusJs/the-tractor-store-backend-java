package com.tractorstore;

import java.util.List;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;

/**
 * In the prod profile the database variables are required: a missing one stops the startup before
 * any bean is created, with an error that names it ({@code Could not resolve placeholder 'DB_URL'})
 * instead of a Hikari message about the URL format (FR-019, review 001 #11).
 */
@Configuration(proxyBeanMethods = false)
@Profile("prod")
public class ProdEnvironmentConfiguration {

  static final List<String> REQUIRED = List.of("DB_URL", "DB_USER", "DB_PASSWORD");

  @Bean
  static BeanFactoryPostProcessor requireDatabaseVariables(Environment environment) {
    return beanFactory ->
        REQUIRED.forEach(name -> environment.resolveRequiredPlaceholders("${" + name + "}"));
  }
}
