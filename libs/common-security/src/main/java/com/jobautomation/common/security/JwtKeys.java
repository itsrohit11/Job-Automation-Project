package com.jobautomation.common.security;

import java.nio.charset.StandardCharsets;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

/** Builds the HS256 signing key from the configured secret and refuses weak or placeholder secrets. */
public final class JwtKeys {

  /** HS256 needs at least 256 bits of key material. */
  public static final int MIN_SECRET_BYTES = 32;

  private JwtKeys() {}

  public static SecretKey fromSecret(String secret) {
    if (secret == null || secret.isBlank()) {
      throw new IllegalStateException(
          "JWT_SECRET is not set. Put a random value of at least 32 characters in .env (see docs/DEPLOYMENT_GUIDE.md).");
    }
    if (secret.toLowerCase().contains("change-me")) {
      throw new IllegalStateException("JWT_SECRET still contains the 'change-me' placeholder. Generate a real secret.");
    }
    byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
    if (bytes.length < MIN_SECRET_BYTES) {
      throw new IllegalStateException(
          "JWT_SECRET is too short (" + bytes.length + " bytes). HS256 needs at least " + MIN_SECRET_BYTES + ".");
    }
    return new SecretKeySpec(bytes, "HmacSHA256");
  }
}
