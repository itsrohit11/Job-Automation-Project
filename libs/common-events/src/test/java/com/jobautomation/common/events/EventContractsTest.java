package com.jobautomation.common.events;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class EventContractsTest {

  @Test
  void envelopeFactoryFillsIdAndTimestamp() {
    var e = EventEnvelope.of("JobDiscovered", 1, "corr-1234-abcd", null, "job-discovery-service", "payload");
    assertThat(e.eventId()).isNotNull();
    assertThat(e.occurredAt()).isNotNull();
    assertThat(e.schemaVersion()).isEqualTo(1);
    assertThat(e.correlationId()).isEqualTo("corr-1234-abcd");
    assertThat(e.payload()).isEqualTo("payload");
  }

  @Test
  void eachEnvelopeGetsADistinctEventId() {
    var a = EventEnvelope.of("X", 1, "c", null, "p", 1);
    var b = EventEnvelope.of("X", 1, "c", null, "p", 1);
    assertThat(a.eventId()).isNotEqualTo(b.eventId());
  }

  @Test
  void queueNamingConvention() {
    String q = EventTopology.queueName("skeleton", "skeleton-pinged");
    assertThat(q).isEqualTo("skeleton.skeleton-pinged");
    assertThat(EventTopology.deadLetterQueueName(q)).isEqualTo("skeleton.skeleton-pinged.dlq");
  }
}
