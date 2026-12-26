package com.jobautomation.common.security;

import com.jobautomation.common.web.ApiError;
import com.jobautomation.common.web.CorrelationIds;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import tools.jackson.databind.json.JsonMapper;

/** Stateless JWT resource server for servlet services; errors use the platform's standard error body. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(JwtProperties.class)
public class JwtResourceServerConfiguration {

  private static final Logger log = LoggerFactory.getLogger(JwtResourceServerConfiguration.class);

  /** Name of the JWT claim that carries the roles; mapped to ROLE_* authorities. */
  public static final String ROLES_CLAIM = "roles";

  public static final String USER_ROLE = "ADMIN";
  static final String INTERNAL_PATHS = "/api/v1/internal/**";

  @Bean
  JwtDecoder jwtDecoder(JwtProperties properties) {
    NimbusJwtDecoder decoder =
        NimbusJwtDecoder.withSecretKey(JwtKeys.fromSecret(properties.getJwt().getSecret()))
            .macAlgorithm(MacAlgorithm.HS256)
            .build();
    OAuth2TokenValidator<Jwt> validator =
        new DelegatingOAuth2TokenValidator<>(
            JwtValidators.createDefaultWithIssuer(properties.getJwt().getIssuer()));
    decoder.setJwtValidator(validator);
    return decoder;
  }

  /** Mints the short-lived token this service uses to call other services (see ServiceTokenIssuer). */
  @Bean
  ServiceTokenIssuer serviceTokenIssuer(JwtProperties properties, @Value("${spring.application.name}") String serviceName) {
    return new ServiceTokenIssuer(properties.getJwt().getSecret(), properties.getJwt().getIssuer(), serviceName, Duration.ofMinutes(5), Clock.systemUTC());
  }

  @Bean
  SecurityFilterChain jwtSecurityFilterChain(HttpSecurity http, JwtDecoder decoder, JwtProperties properties, JsonMapper mapper)
      throws Exception {
    List<String> open = new ArrayList<>(List.of("/actuator/health", "/actuator/health/**", "/actuator/info"));
    open.addAll(properties.getPublicPaths());

    AuthenticationEntryPoint entryPoint =
        (request, response, ex) ->
            writeError(mapper, request, response, HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Authentication is required or the token is invalid or expired");
    AccessDeniedHandler deniedHandler =
        (request, response, ex) ->
            writeError(mapper, request, response, HttpStatus.FORBIDDEN, "FORBIDDEN", "You do not have permission to do that");

    http.csrf(AbstractHttpConfigurer::disable)
        .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .authorizeHttpRequests(
            auth ->
                auth.requestMatchers(open.toArray(String[]::new))
                    .permitAll()
                    // service-to-service calls (service tokens only; never reachable through the gateway)
                    .requestMatchers(INTERNAL_PATHS)
                    .hasRole(ServiceTokenIssuer.SERVICE_ROLE)
                    // everything else is for the signed-in user; a service token must not work here
                    .anyRequest()
                    .hasRole(USER_ROLE))
        .oauth2ResourceServer(
            oauth ->
                oauth
                    .jwt(jwt -> jwt.decoder(decoder).jwtAuthenticationConverter(authenticationConverter()))
                    .authenticationEntryPoint(entryPoint)
                    .accessDeniedHandler(deniedHandler))
        .exceptionHandling(e -> e.authenticationEntryPoint(entryPoint).accessDeniedHandler(deniedHandler));
    return http.build();
  }

  static JwtAuthenticationConverter authenticationConverter() {
    JwtGrantedAuthoritiesConverter authorities = new JwtGrantedAuthoritiesConverter();
    authorities.setAuthoritiesClaimName(ROLES_CLAIM);
    authorities.setAuthorityPrefix("ROLE_");
    JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
    converter.setJwtGrantedAuthoritiesConverter(authorities);
    return converter;
  }

  private static void writeError(
      JsonMapper mapper, HttpServletRequest request, HttpServletResponse response, HttpStatus status, String code, String message)
      throws IOException {
    log.atWarn()
        .addKeyValue("path", request.getRequestURI())
        .addKeyValue("status", status.value())
        .log("Request rejected by security: {}", code);
    ApiError body =
        new ApiError(Instant.now(), status.value(), status.getReasonPhrase(), code, message, request.getRequestURI(), CorrelationIds.current(), List.of());
    response.setStatus(status.value());
    response.setContentType(MediaType.APPLICATION_JSON_VALUE);
    response.getWriter().write(mapper.writeValueAsString(body));
  }
}
