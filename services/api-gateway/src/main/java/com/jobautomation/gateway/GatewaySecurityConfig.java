package com.jobautomation.gateway;

import com.jobautomation.common.security.JwtKeys;
import com.jobautomation.common.security.JwtProperties;
import com.jobautomation.common.security.JwtResourceServerConfiguration;
import com.jobautomation.common.web.ApiError;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusReactiveJwtDecoder;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.oauth2.server.resource.authentication.ReactiveJwtAuthenticationConverterAdapter;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.ServerAuthenticationEntryPoint;
import org.springframework.security.web.server.authorization.ServerAccessDeniedHandler;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;
import tools.jackson.databind.json.JsonMapper;

/**
 * The gateway is the front door: every request except login/refresh/logout and the health endpoints
 * needs a valid access token (HS256, same secret as the services, which verify it again themselves).
 * Rejections use the platform's standard error body.
 */
@Configuration(proxyBeanMethods = false)
@EnableWebFluxSecurity
@EnableConfigurationProperties(JwtProperties.class)
public class GatewaySecurityConfig {

  private static final Logger log = LoggerFactory.getLogger(GatewaySecurityConfig.class);

  @Bean
  ReactiveJwtDecoder reactiveJwtDecoder(JwtProperties properties) {
    NimbusReactiveJwtDecoder decoder =
        NimbusReactiveJwtDecoder.withSecretKey(JwtKeys.fromSecret(properties.getJwt().getSecret()))
            .macAlgorithm(MacAlgorithm.HS256)
            .build();
    decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(properties.getJwt().getIssuer()));
    return decoder;
  }

  @Bean
  SecurityWebFilterChain securityWebFilterChain(ServerHttpSecurity http, ReactiveJwtDecoder decoder, JwtProperties properties, JsonMapper mapper) {
    List<String> open = new ArrayList<>(List.of("/actuator/health", "/actuator/health/**", "/actuator/info"));
    open.addAll(properties.getPublicPaths());

    ServerAuthenticationEntryPoint entryPoint =
        (exchange, ex) -> reject(mapper, exchange, HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Authentication is required or the token is invalid or expired");
    ServerAccessDeniedHandler deniedHandler =
        (exchange, ex) -> reject(mapper, exchange, HttpStatus.FORBIDDEN, "FORBIDDEN", "You do not have permission to do that");

    JwtGrantedAuthoritiesConverter authorities = new JwtGrantedAuthoritiesConverter();
    authorities.setAuthoritiesClaimName(JwtResourceServerConfiguration.ROLES_CLAIM);
    authorities.setAuthorityPrefix("ROLE_");
    JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
    converter.setJwtGrantedAuthoritiesConverter(authorities);

    http.csrf(ServerHttpSecurity.CsrfSpec::disable)
        .httpBasic(ServerHttpSecurity.HttpBasicSpec::disable)
        .formLogin(ServerHttpSecurity.FormLoginSpec::disable)
        .authorizeExchange(ex -> ex.pathMatchers(open.toArray(String[]::new)).permitAll().anyExchange().authenticated())
        .oauth2ResourceServer(
            oauth ->
                oauth
                    .jwt(jwt -> jwt.jwtDecoder(decoder).jwtAuthenticationConverter(new ReactiveJwtAuthenticationConverterAdapter(converter)))
                    .authenticationEntryPoint(entryPoint)
                    .accessDeniedHandler(deniedHandler))
        .exceptionHandling(e -> e.authenticationEntryPoint(entryPoint).accessDeniedHandler(deniedHandler));
    return http.build();
  }

  private static Mono<Void> reject(JsonMapper mapper, ServerWebExchange exchange, HttpStatus status, String code, String message) {
    String path = exchange.getRequest().getURI().getPath();
    String correlationId = exchange.getRequest().getHeaders().getFirst(CorrelationIdWebFilter.HEADER);
    log.atWarn().addKeyValue("correlationId", correlationId).addKeyValue("path", path).addKeyValue("status", status.value()).log("Request rejected by security: {}", code);
    ApiError body = new ApiError(Instant.now(), status.value(), status.getReasonPhrase(), code, message, path, correlationId, List.of());
    byte[] bytes = mapper.writeValueAsString(body).getBytes(StandardCharsets.UTF_8);
    DataBuffer buffer = exchange.getResponse().bufferFactory().wrap(bytes);
    exchange.getResponse().setStatusCode(status);
    exchange.getResponse().getHeaders().setContentType(MediaType.APPLICATION_JSON);
    return exchange.getResponse().writeWith(Mono.just(buffer));
  }
}
