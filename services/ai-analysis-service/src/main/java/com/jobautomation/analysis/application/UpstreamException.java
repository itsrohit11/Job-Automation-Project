package com.jobautomation.analysis.application;

/** Another service could not provide what the analysis needs. {@code notFound} means it answered 404. */
public class UpstreamException extends RuntimeException {
  private final boolean notFound;

  public UpstreamException(String message, boolean notFound, Throwable cause) {
    super(message, cause);
    this.notFound = notFound;
  }

  public boolean notFound() {
    return notFound;
  }
}
