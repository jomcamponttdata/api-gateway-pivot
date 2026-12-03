package com.pivot.banking.gateway.config;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.DelegatingJwtGrantedAuthoritiesConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;

/** Maps Keycloak realm roles from the access token into Spring Security authorities. */
@Configuration
public class RoleAuthorityConfiguration {

  private static final String REALM_ACCESS_CLAIM = "realm_access";
  private static final String ROLES_CLAIM = "roles";
  private static final String ROLE_PREFIX = "ROLE_";

  /** Creates the JWT authentication converter used by the resource server. */
  @Bean
  JwtAuthenticationConverter jwtAuthenticationConverter() {
    JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
    converter.setJwtGrantedAuthoritiesConverter(
        new DelegatingJwtGrantedAuthoritiesConverter(
            List.<Converter<Jwt, Collection<GrantedAuthority>>>of(
                new JwtGrantedAuthoritiesConverter(), new RealmRolesConverter())));
    return converter;
  }

  private static final class RealmRolesConverter
      implements Converter<Jwt, Collection<GrantedAuthority>> {

    @Override
    public Collection<GrantedAuthority> convert(Jwt jwt) {
      Map<String, Object> realmAccess = jwt.getClaimAsMap(REALM_ACCESS_CLAIM);
      if (realmAccess == null) {
        return List.of();
      }
      Object roles = realmAccess.get(ROLES_CLAIM);
      if (!(roles instanceof List<?> roleList)) {
        return List.of();
      }
      Set<GrantedAuthority> authorities = new LinkedHashSet<>();
      for (Object role : roleList) {
        if (role instanceof String name && !name.isBlank()) {
          authorities.add(new SimpleGrantedAuthority(ROLE_PREFIX + name));
        }
      }
      return authorities;
    }
  }
}
