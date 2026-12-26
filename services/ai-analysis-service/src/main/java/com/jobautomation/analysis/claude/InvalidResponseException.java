package com.jobautomation.analysis.claude;

/** The model answered, but not with a usable assessment. */
public class InvalidResponseException extends RuntimeException {
  public InvalidResponseException(String message) {
    super(message);
  }

  public InvalidResponseException(String message, Throwable cause) {
    super(message, cause);
  }
}
