package com.jobautomation.userprofile.profile;

import com.jobautomation.common.web.ApiException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.springframework.http.HttpStatus;

/** Small helpers shared by the section services: cross-field checks and text clean-up. */
final class Rules {

  private Rules() {}

  static String clean(String value) {
    if (value == null) {
      return null;
    }
    String trimmed = value.strip();
    return trimmed.isEmpty() ? null : trimmed;
  }

  static void dateRange(List<String> errors, String label, LocalDate start, LocalDate end) {
    if (start != null && end != null && end.isBefore(start)) {
      errors.add(label + ": end date must not be before the start date");
    }
  }

  static ApiException invalid(List<String> errors) {
    return new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "Request validation failed", errors);
  }

  static void throwIfAny(List<String> errors) {
    if (!errors.isEmpty()) {
      throw invalid(errors);
    }
  }

  static List<String> newErrors() {
    return new ArrayList<>();
  }

  static ApiException notFound(String what, String id) {
    return new ApiException(HttpStatus.NOT_FOUND, "PROFILE_ITEM_NOT_FOUND", "No " + what + " with id " + id);
  }
}
