package com.pivot.banking.gateway.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.Answers;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AuthorizeHttpRequestsConfigurer;
import org.springframework.security.config.annotation.web.configurers.oauth2.server.resource.OAuth2ResourceServerConfigurer;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;

/** Unit tests for gateway security configuration and JWT header propagation. */
class SecurityConfigurationTest {

  @Test
  void configuresJwtResourceServerAndUserIdFilter() {
    HttpSecurity http = mock(HttpSecurity.class, Answers.RETURNS_SELF);
    SecurityConfiguration configuration = new SecurityConfiguration(new JwtAuthenticationConverter());

    configuration.configure(http);

    verify(http).authorizeHttpRequests(any());
    verify(http).oauth2ResourceServer(any());
    verify(http)
        .addFilterAfter(any(UserIdHeaderFilter.class), eq(BearerTokenAuthenticationFilter.class));
  }

  @Test
  void requiresAdminRoleForOverdueScanAndCustomerRoleForApi() {
    HttpSecurity http = mock(HttpSecurity.class, Answers.RETURNS_SELF);
    new SecurityConfiguration(new JwtAuthenticationConverter()).configure(http);

    @SuppressWarnings("unchecked")
    ArgumentCaptor<
            Customizer<
                AuthorizeHttpRequestsConfigurer<HttpSecurity>.AuthorizationManagerRequestMatcherRegistry>>
        captor = ArgumentCaptor.forClass(Customizer.class);
    verify(http).authorizeHttpRequests(captor.capture());

    AuthorizeHttpRequestsConfigurer<HttpSecurity>.AuthorizationManagerRequestMatcherRegistry
        registry =
            mock(
                AuthorizeHttpRequestsConfigurer.AuthorizationManagerRequestMatcherRegistry.class,
                Answers.RETURNS_DEEP_STUBS);
    captor.getValue().customize(registry);

    verify(registry).requestMatchers(HttpMethod.POST, "/api/v1/credits/overdue-scan");
    verify(registry.requestMatchers(HttpMethod.POST, "/api/v1/credits/overdue-scan"))
        .hasRole("ADMIN");
    verify(registry).requestMatchers("/api/**");
    verify(registry.requestMatchers("/api/**")).hasAnyRole("CUSTOMER", "ADMIN");
  }

  @Test
  void usesConfiguredJwtAuthenticationConverter() {
    JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
    HttpSecurity http = mock(HttpSecurity.class, Answers.RETURNS_SELF);
    new SecurityConfiguration(converter).configure(http);

    @SuppressWarnings("unchecked")
    ArgumentCaptor<Customizer<OAuth2ResourceServerConfigurer<HttpSecurity>>> oauthCaptor =
        ArgumentCaptor.forClass(Customizer.class);
    verify(http).oauth2ResourceServer(oauthCaptor.capture());
    OAuth2ResourceServerConfigurer<HttpSecurity> oauth =
        mock(OAuth2ResourceServerConfigurer.class, Answers.RETURNS_DEEP_STUBS);
    oauthCaptor.getValue().customize(oauth);

    @SuppressWarnings("unchecked")
    ArgumentCaptor<Customizer<OAuth2ResourceServerConfigurer<HttpSecurity>.JwtConfigurer>>
        jwtCaptor = ArgumentCaptor.forClass(Customizer.class);
    verify(oauth).jwt(jwtCaptor.capture());
    OAuth2ResourceServerConfigurer<HttpSecurity>.JwtConfigurer jwtConfigurer =
        mock(OAuth2ResourceServerConfigurer.JwtConfigurer.class, Answers.RETURNS_DEEP_STUBS);
    jwtCaptor.getValue().customize(jwtConfigurer);

    verify(jwtConfigurer).jwtAuthenticationConverter(converter);
  }

  @Test
  void mapsRealmRolesToAuthoritiesAndKeepsScopeAuthorities() {
    Jwt jwt =
        Jwt.withTokenValue("token-value")
            .header("alg", "none")
            .subject("payeruser")
            .claim("realm_access", Map.of("roles", List.of("CUSTOMER", "PERSONAL")))
            .claim("scope", "openid profile")
            .build();

    AbstractAuthenticationToken authentication =
        new RoleAuthorityConfiguration().jwtAuthenticationConverter().convert(jwt);

    assertTrue(
        authentication
            .getAuthorities()
            .contains(new SimpleGrantedAuthority("ROLE_CUSTOMER")));
    assertTrue(
        authentication
            .getAuthorities()
            .contains(new SimpleGrantedAuthority("ROLE_PERSONAL")));
    assertTrue(
        authentication
            .getAuthorities()
            .contains(new SimpleGrantedAuthority("SCOPE_openid")));
  }

  @Test
  void mapsJwtWithoutRealmRolesToNoRoleAuthorities() {
    Jwt jwt = Jwt.withTokenValue("token-value").header("alg", "none").subject("payeruser").build();

    AbstractAuthenticationToken authentication =
        new RoleAuthorityConfiguration().jwtAuthenticationConverter().convert(jwt);

    // Spring Security 7 adds the FACTOR_BEARER authority to every JWT authentication.
    assertFalse(
        authentication.getAuthorities().stream()
            .anyMatch(authority -> authority.getAuthority().startsWith("ROLE_")));
    assertTrue(
        authentication.getAuthorities().stream()
            .anyMatch(authority -> "FACTOR_BEARER".equals(authority.getAuthority())));
  }

  @Test
  void replacesSpoofedHeadersWithJwtIdentityClaims() throws Exception {
    Jwt jwt =
        Jwt.withTokenValue("token-value")
            .header("alg", "none")
            .subject("test-user")
            .claim("customer_id", "customer-42")
            .build();
    SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
    MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/customers");
    request.addHeader(UserIdHeaderFilter.USER_ID_HEADER, "spoofed-user");
    request.addHeader(UserIdHeaderFilter.CUSTOMER_ID_HEADER, "spoofed-customer");
    MockFilterChain chain = new MockFilterChain();

    try {
      new UserIdHeaderFilter().doFilter(request, new MockHttpServletResponse(), chain);
      HttpServletRequest forwarded = (HttpServletRequest) chain.getRequest();
      assertEquals("test-user", forwarded.getHeader(UserIdHeaderFilter.USER_ID_HEADER));
      assertEquals("customer-42", forwarded.getHeader(UserIdHeaderFilter.CUSTOMER_ID_HEADER));
      assertEquals(
          List.of("customer-42"),
          Collections.list(forwarded.getHeaders(UserIdHeaderFilter.CUSTOMER_ID_HEADER)));
    } finally {
      SecurityContextHolder.clearContext();
    }
  }

  @Test
  void doesNotAddCustomerHeaderWhenClaimIsAbsent() throws Exception {
    Jwt jwt = Jwt.withTokenValue("token-value").header("alg", "none").subject("test-user").build();
    SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
    MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/customers");
    request.addHeader(UserIdHeaderFilter.CUSTOMER_ID_HEADER, "spoofed-customer");
    MockFilterChain chain = new MockFilterChain();

    try {
      new UserIdHeaderFilter().doFilter(request, new MockHttpServletResponse(), chain);
      HttpServletRequest forwarded = (HttpServletRequest) chain.getRequest();
      assertEquals("test-user", forwarded.getHeader(UserIdHeaderFilter.USER_ID_HEADER));
      assertNull(forwarded.getHeader(UserIdHeaderFilter.CUSTOMER_ID_HEADER));
      assertFalse(
          Collections.list(forwarded.getHeaderNames())
              .contains(UserIdHeaderFilter.CUSTOMER_ID_HEADER));
    } finally {
      SecurityContextHolder.clearContext();
    }
  }

  @Test
  void ignoresBlankCustomerIdClaim() throws Exception {
    Jwt jwt =
        Jwt.withTokenValue("token-value")
            .header("alg", "none")
            .subject("test-user")
            .claim("customer_id", "  ")
            .build();
    SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
    MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/customers");
    MockFilterChain chain = new MockFilterChain();

    try {
      new UserIdHeaderFilter().doFilter(request, new MockHttpServletResponse(), chain);
      HttpServletRequest forwarded = (HttpServletRequest) chain.getRequest();
      assertNull(forwarded.getHeader(UserIdHeaderFilter.CUSTOMER_ID_HEADER));
    } finally {
      SecurityContextHolder.clearContext();
    }
  }

  @Test
  void leavesRequestUnchangedWithoutJwtAuthentication() throws Exception {
    SecurityContextHolder.clearContext();
    MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/customers");
    MockFilterChain chain = new MockFilterChain();

    new UserIdHeaderFilter().doFilter(request, new MockHttpServletResponse(), chain);

    assertEquals(request, chain.getRequest());
    HttpServletRequest forwarded = (HttpServletRequest) chain.getRequest();
    assertNull(forwarded.getHeader(UserIdHeaderFilter.USER_ID_HEADER));
    assertNull(forwarded.getHeader(UserIdHeaderFilter.CUSTOMER_ID_HEADER));
  }
}
