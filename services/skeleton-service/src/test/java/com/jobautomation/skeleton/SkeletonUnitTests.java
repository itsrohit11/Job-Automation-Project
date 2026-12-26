package com.jobautomation.skeleton;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.jobautomation.common.events.EventEnvelope;
import com.jobautomation.common.web.ApiException;
import com.jobautomation.skeleton.application.PingService;
import com.jobautomation.skeleton.domain.PingRecord;
import com.jobautomation.skeleton.domain.PingRecordRepository;
import com.jobautomation.skeleton.domain.ProcessedEvent;
import com.jobautomation.skeleton.domain.ProcessedEventRepository;
import com.jobautomation.skeleton.messaging.PingEventHandler;
import com.jobautomation.skeleton.messaging.PingEventPublisher;
import com.jobautomation.skeleton.messaging.SkeletonPingedPayload;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import tools.jackson.databind.json.JsonMapper;

class SkeletonUnitTests {

  private final JsonMapper json = JsonMapper.builder().build();

  private String eventJson(String pingId, boolean fail) {
    var envelope =
        EventEnvelope.of("SkeletonPinged", 1, "corr-1234-abcd", null, "skeleton-service", new SkeletonPingedPayload(pingId, "hello", fail));
    return json.writeValueAsString(envelope);
  }

  @Test
  void queueConstantMatchesTheNamingConventionAndTheBrokerDefinitions() throws Exception {
    assertThat(com.jobautomation.skeleton.messaging.SkeletonMessaging.QUEUE).isEqualTo("skeleton.skeleton-pinged");
    String definitions =
        java.nio.file.Files.readString(java.nio.file.Path.of("../../infra/rabbitmq/definitions.json"));
    assertThat(definitions)
        .contains("\"skeleton.skeleton-pinged\"")
        .contains("\"skeleton.skeleton-pinged.dlq\"")
        .contains("\"skeleton.pinged\"");
  }

  @Test
  void createRequestAcceptsAMissingOptionalFailFlag() {
    // Regression: Jackson 3 rejected a request without the primitive "fail" with HTTP 400.
    var withoutFlag = json.readValue("{\"message\":\"hi\"}", com.jobautomation.skeleton.api.CreatePingRequest.class);
    assertThat(withoutFlag.message()).isEqualTo("hi");
    assertThat(withoutFlag.failRequested()).isFalse();

    var withFlag = json.readValue("{\"message\":\"hi\",\"fail\":true}", com.jobautomation.skeleton.api.CreatePingRequest.class);
    assertThat(withFlag.failRequested()).isTrue();
  }

  // ---- PingService -------------------------------------------------------------------------

  @Test
  void createSavesThePingAndPublishesTheEvent() {
    var repo = mock(PingRecordRepository.class);
    var publisher = mock(PingEventPublisher.class);
    when(repo.save(any(PingRecord.class))).thenAnswer(inv -> inv.getArgument(0));

    PingRecord saved = new PingService(repo, publisher).create("hello", false);

    assertThat(saved.getStatus()).isEqualTo(PingRecord.PENDING);
    assertThat(saved.getMessage()).isEqualTo("hello");
    assertThat(saved.getCorrelationId()).isNotBlank();
    verify(publisher).publish(saved);
  }

  @Test
  void getUnknownPingIsA404WithStableCode() {
    var repo = mock(PingRecordRepository.class);
    when(repo.findById("nope")).thenReturn(Optional.empty());

    assertThatThrownBy(() -> new PingService(repo, mock(PingEventPublisher.class)).get("nope"))
        .isInstanceOfSatisfying(
            ApiException.class,
            ex -> {
              assertThat(ex.getStatus().value()).isEqualTo(404);
              assertThat(ex.getCode()).isEqualTo("PING_NOT_FOUND");
            });
  }

  // ---- PingEventHandler --------------------------------------------------------------------

  @Test
  void handlerMarksPingProcessedAndRecordsTheEvent() {
    var pings = mock(PingRecordRepository.class);
    var processed = mock(ProcessedEventRepository.class);
    var record = new PingRecord("hello", "corr-1234-abcd", false);
    when(pings.findById(record.getId())).thenReturn(Optional.of(record));
    when(processed.existsById(any())).thenReturn(false);

    new PingEventHandler(json, pings, processed).handle(eventJson(record.getId(), false));

    assertThat(record.getStatus()).isEqualTo(PingRecord.PROCESSED);
    verify(processed).save(any(ProcessedEvent.class));
  }

  @Test
  void handlerIgnoresAnAlreadyProcessedEvent() {
    var pings = mock(PingRecordRepository.class);
    var processed = mock(ProcessedEventRepository.class);
    when(processed.existsById(any())).thenReturn(true);

    new PingEventHandler(json, pings, processed).handle(eventJson("any-ping", false));

    verify(pings, never()).findById(any());
    verify(processed, never()).save(any());
  }

  @Test
  void handlerFailsOnPurposeWhenAskedSoRetryAndDeadLetteringCanBeExercised() {
    var handler = new PingEventHandler(json, mock(PingRecordRepository.class), mock(ProcessedEventRepository.class));

    assertThatThrownBy(() -> handler.handle(eventJson("p1", true)))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("Simulated processing failure");
  }

  @Test
  void malformedMessagesAreRejectedWithoutRequeue() {
    var handler = new PingEventHandler(json, mock(PingRecordRepository.class), mock(ProcessedEventRepository.class));

    assertThatThrownBy(() -> handler.handle("{ this is not json"))
        .isInstanceOf(AmqpRejectAndDontRequeueException.class);
    assertThatThrownBy(() -> handler.handle("{\"eventType\":\"SkeletonPinged\"}"))
        .isInstanceOf(AmqpRejectAndDontRequeueException.class);
  }
}
