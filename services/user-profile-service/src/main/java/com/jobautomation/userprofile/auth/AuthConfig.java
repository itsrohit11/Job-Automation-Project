package com.jobautomation.userprofile.auth;

import com.jobautomation.common.security.JwtKeys;
import com.jobautomation.common.security.JwtProperties;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.nimbusds.jose.proc.SecurityContext;
import java.time.Clock;
import javax.crypto.SecretKey;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

@Configuration(proxyBeanMethods = false)
class AuthConfig {

  @Bean
  PasswordEncoder passwordEncoder(AuthProperties properties) {
    return new BCryptPasswordEncoder(properties.getBcryptStrength());
  }

  /** Signs access tokens with the same HS256 secret the gateway and the services verify with. */
  @Bean
  JwtEncoder jwtEncoder(JwtProperties properties) {
    SecretKey key = JwtKeys.fromSecret(properties.getJwt().getSecret());
    return new NimbusJwtEncoder(new ImmutableSecret<SecurityContext>(key));
  }

  @Bean
  Clock clock() {
    return Clock.systemUTC();
  }
}
