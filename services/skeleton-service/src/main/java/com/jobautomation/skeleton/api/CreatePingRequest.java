package com.jobautomation.skeleton.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * {@code fail=true} makes the consumer fail on purpose to demonstrate retry and dead-lettering.
 * {@code fail} is optional: it is a wrapper type because Jackson 3 rejects a missing primitive.
 */
public record CreatePingRequest(@NotBlank @Size(max = 500) String message, Boolean fail) {

  public boolean failRequested() {
    return Boolean.TRUE.equals(fail);
  }
}
