package com.jobautomation.analysis.claude;

import java.time.Duration;

/** A call to the Claude API did not produce a usable response. The message never contains the key or the prompt. */
public class ClaudeException extends RuntimeException {

  public enum Kind {
    /** 401 / 403: the key is wrong, revoked or not allowed. Retrying will not help. */
    AUTH(false),
    /** The account has no credit left (reported by the API as a 400). */
    BILLING(false),
    /** 400 / 404 / 413 and other client errors: the request itself is wrong. */
    BAD_REQUEST(false),
    /** 429. */
    RATE_LIMIT(true),
    /** 529 (API overloaded). */
    OVERLOADED(true),
    /** 500 / 502 / 503 / 504. */
    SERVER(true),
    /** Timeout, DNS or connection failure. */
    NETWORK(true);

    private final boolean retryable;

    Kind(boolean retryable) {
      this.retryable = retryable;
    }

    public boolean retryable() {
      return retryable;
    }
  }

  private final Kind kind;
  private final int httpStatus;
  private final Duration retryAfter;

  public ClaudeException(Kind kind, int httpStatus, String message, Duration retryAfter, Throwable cause) {
    super(message, cause);
    this.kind = kind;
    this.httpStatus = httpStatus;
    this.retryAfter = retryAfter;
  }

  public Kind kind() { return kind; }
  public int httpStatus() { return httpStatus; }
  public Duration retryAfter() { return retryAfter; }
}
