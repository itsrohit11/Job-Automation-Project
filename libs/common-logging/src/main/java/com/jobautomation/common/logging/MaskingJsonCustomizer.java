package com.jobautomation.common.logging;

import org.springframework.boot.json.JsonWriter;
import org.springframework.boot.logging.structured.StructuredLoggingJsonMembersCustomizer;

/**
 * Runs every String value of every structured (JSON) log record through {@link SecretMasker}.
 * Registered through {@code META-INF/spring.factories}, so every service that includes
 * common-logging gets it automatically.
 */
public class MaskingJsonCustomizer implements StructuredLoggingJsonMembersCustomizer<Object> {

  @Override
  public void customize(JsonWriter.Members<Object> members) {
    members.applyingValueProcessor(JsonWriter.ValueProcessor.of(String.class, SecretMasker::mask));
  }
}
