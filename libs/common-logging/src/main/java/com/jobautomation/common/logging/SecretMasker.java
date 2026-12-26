package com.jobautomation.common.logging;

import java.util.regex.Pattern;

/**
 * Redacts secrets and unnecessary personal data from text before it is written to a log.
 *
 * <p>This is a safety net, not a licence to log sensitive data: code should still avoid logging
 * secrets in the first place (Prompt §15.1 / invariant I8).
 */
public final class SecretMasker {

  public static final String MASK = "****";

  private static final Pattern JWT =
      Pattern.compile("eyJ[A-Za-z0-9_-]{5,}\\.[A-Za-z0-9_-]{5,}\\.[A-Za-z0-9_-]*");

  private static final Pattern ANTHROPIC_KEY = Pattern.compile("sk-ant-[A-Za-z0-9_-]{8,}");

  private static final Pattern AUTH_SCHEME =
      Pattern.compile("(?i)\\b(bearer|basic)\\s+[A-Za-z0-9._~+/=-]{8,}");

  /** Whole-line values for cookie headers (they contain spaces and semicolons). */
  private static final Pattern COOKIE =
      Pattern.compile("(?i)((?:set-)?cookie[\"']?\\s*[:=]\\s*)[^\\r\\n\"]+");

  /** key=value, key: value and "key":"value" for well-known secret names. */
  private static final Pattern KEY_VALUE =
      Pattern.compile(
          "(?i)([\"']?(?:password|passwd|pwd|secret|client[_-]?secret|token|access[_-]?token|"
              + "refresh[_-]?token|api[_-]?key|apikey|authorization|private[_-]?key)[\"']?\\s*[:=]\\s*)"
              + "([\"']?)([^\\s\"',;&}]+)([\"']?)");

  private static final Pattern EMAIL =
      Pattern.compile("([A-Za-z0-9._%+-])[A-Za-z0-9._%+-]*@([A-Za-z0-9.-]+\\.[A-Za-z]{2,})");

  private SecretMasker() {}

  public static String mask(String text) {
    if (text == null || text.isEmpty()) {
      return text;
    }
    String result = JWT.matcher(text).replaceAll(MASK);
    result = ANTHROPIC_KEY.matcher(result).replaceAll(MASK);
    result = AUTH_SCHEME.matcher(result).replaceAll("$1 " + MASK);
    result = COOKIE.matcher(result).replaceAll("$1" + MASK);
    result = KEY_VALUE.matcher(result).replaceAll("$1$2" + MASK + "$4");
    result = EMAIL.matcher(result).replaceAll("$1***@$2");
    return result;
  }
}
