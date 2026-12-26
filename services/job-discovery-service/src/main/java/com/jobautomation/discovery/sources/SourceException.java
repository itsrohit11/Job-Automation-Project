package com.jobautomation.discovery.sources;

/** A board could not be read. The message is safe to show to the user (no URLs with secrets exist here). */
public class SourceException extends RuntimeException {

  public enum Kind {
    /** The board does not exist (HTTP 404): wrong board name. */
    NOT_FOUND,
    /** Network problem, timeout, rate limit or a 5xx answer: worth trying again later. */
    UNAVAILABLE,
    /** The answer was not what the API documents. */
    BAD_RESPONSE,
    /** The answer was larger than we are willing to read. */
    TOO_LARGE
  }

  private final Kind kind;

  public SourceException(Kind kind, String message) {
    super(message);
    this.kind = kind;
  }

  public SourceException(Kind kind, String message, Throwable cause) {
    super(message, cause);
    this.kind = kind;
  }

  public Kind kind() {
    return kind;
  }
}
