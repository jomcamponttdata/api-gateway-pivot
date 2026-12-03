package com.pivot.banking.gateway.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

/** Propagates verified JWT identity claims as trusted request headers. */
class UserIdHeaderFilter extends OncePerRequestFilter {

  static final String USER_ID_HEADER = "X-User-Id";
  static final String CUSTOMER_ID_HEADER = "X-Customer-Id";

  private static final String CUSTOMER_ID_CLAIM = "customer_id";

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
      throws ServletException, IOException {
    Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
    if (authentication instanceof JwtAuthenticationToken jwtAuthentication) {
      Jwt jwt = jwtAuthentication.getToken();
      String userId = nonBlank(jwt.getSubject());
      String customerId = nonBlank(jwt.getClaimAsString(CUSTOMER_ID_CLAIM));
      if (userId != null || customerId != null) {
        filterChain.doFilter(
            new IdentityHeaderRequestWrapper(request, userId, customerId), response);
        return;
      }
    }
    filterChain.doFilter(request, response);
  }

  private static String nonBlank(String value) {
    return value != null && !value.isBlank() ? value : null;
  }

  /** Request wrapper that replaces client-provided identity headers with verified JWT values. */
  private static final class IdentityHeaderRequestWrapper extends HttpServletRequestWrapper {

    private final String userId;
    private final String customerId;

    private IdentityHeaderRequestWrapper(
        HttpServletRequest request, String userId, String customerId) {
      super(request);
      this.userId = userId;
      this.customerId = customerId;
    }

    @Override
    public String getHeader(String name) {
      if (USER_ID_HEADER.equalsIgnoreCase(name)) {
        return userId;
      }
      if (CUSTOMER_ID_HEADER.equalsIgnoreCase(name)) {
        return customerId;
      }
      return super.getHeader(name);
    }

    @Override
    public Enumeration<String> getHeaders(String name) {
      if (USER_ID_HEADER.equalsIgnoreCase(name)) {
        return headerValues(userId);
      }
      if (CUSTOMER_ID_HEADER.equalsIgnoreCase(name)) {
        return headerValues(customerId);
      }
      return super.getHeaders(name);
    }

    @Override
    public Enumeration<String> getHeaderNames() {
      Set<String> names = new LinkedHashSet<>(Collections.list(super.getHeaderNames()));
      names.removeIf(USER_ID_HEADER::equalsIgnoreCase);
      names.removeIf(CUSTOMER_ID_HEADER::equalsIgnoreCase);
      if (userId != null) {
        names.add(USER_ID_HEADER);
      }
      if (customerId != null) {
        names.add(CUSTOMER_ID_HEADER);
      }
      return Collections.enumeration(names);
    }

    private static Enumeration<String> headerValues(String value) {
      return Collections.enumeration(value == null ? List.of() : List.of(value));
    }
  }
}
