package com.jobautomation.discovery.matching;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * Identity of a job independent of where and under which id it was seen: SHA-256 of the normalised company,
 * title and location. The same job re-posted under a new id gets the same fingerprint, so it is not stored twice.
 */
public final class Fingerprints {

  private Fingerprints() {}

  public static String of(String company, String title, String location) {
    String key = Text.normalize(company) + "|" + Text.normalize(title) + "|" + Text.normalize(location);
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e); // SHA-256 is part of every Java runtime
    }
  }
}
