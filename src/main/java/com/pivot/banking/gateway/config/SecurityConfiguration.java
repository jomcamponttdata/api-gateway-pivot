package com.pivot.banking.gateway.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;

/**
 * OAuth2 resource server rules for the MVC-based API gateway.
 *
 * <p>Authorization rules can only inspect the request path and method. Product ownership is carried
 * in the request body (PERSONAL versus BUSINESS), so it remains enforced by the downstream domain
 * policies rather than by gateway URL rules.
 */
@Configuration
public class SecurityConfiguration {

  private final JwtAuthenticationConverter jwtAuthenticationConverter;

  SecurityConfiguration(JwtAuthenticationConverter jwtAuthenticationConverter) {
    this.jwtAuthenticationConverter = jwtAuthenticationConverter;
  }

  /** Builds the servlet security filter chain used by the gateway. */
  @Bean
  SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
    configure(http);
    return http.build();
  }

  /**
   * Applies actuator, admin and customer authorization rules.
   *
   * <p>Only the maintenance scan is admin-only. PERSONAL and BUSINESS product creation is not
   * restricted here because the product type is a body value; the owning services validate it.
   */
  void configure(HttpSecurity http) {
    http.authorizeHttpRequests(
        authorize -> {
          authorize
              .requestMatchers("/actuator/health", "/actuator/health/**", "/actuator/info")
              .permitAll();
          authorize
              .requestMatchers(HttpMethod.POST, "/api/v1/credits/overdue-scan")
              .hasRole("ADMIN");
          authorize.requestMatchers("/api/**").hasAnyRole("CUSTOMER", "ADMIN");
          authorize.anyRequest().authenticated();
        });
    http.oauth2ResourceServer(
        oauth2 -> oauth2.jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter)));
    http.addFilterAfter(new UserIdHeaderFilter(), BearerTokenAuthenticationFilter.class);
  }
}
