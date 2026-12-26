package com.jobautomation.common.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class IdempotentConsumerTest {

  private final ProcessedEventRepository repository = mock(ProcessedEventRepository.class);
  private final IdempotentConsumer consumer = new IdempotentConsumer(repository);

  @Test
  void runsTheWorkOnceAndRecordsTheEvent() {
    UUID id = UUID.randomUUID();
    var runs = new AtomicInteger();
    when(repository.existsById("scheduler:" + id)).thenReturn(false);

    assertThat(consumer.runOnce("scheduler", id, runs::incrementAndGet)).isTrue();

    assertThat(runs).hasValue(1);
    verify(repository).save(any(ProcessedEvent.class));
  }

  @Test
  void ignoresAnEventThatWasAlreadyProcessed() {
    UUID id = UUID.randomUUID();
    var runs = new AtomicInteger();
    when(repository.existsById("scheduler:" + id)).thenReturn(true);

    assertThat(consumer.runOnce("scheduler", id, runs::incrementAndGet)).isFalse();

    assertThat(runs).hasValue(0);
    verify(repository, never()).save(any());
  }

  @Test
  void theKeyIncludesTheConsumerSoTwoConsumersEachHandleTheSameEvent() {
    UUID id = UUID.randomUUID();
    when(repository.existsById("a:" + id)).thenReturn(true);
    when(repository.existsById("b:" + id)).thenReturn(false);
    assertThat(consumer.runOnce("a", id, () -> {})).isFalse();
    assertThat(consumer.runOnce("b", id, () -> {})).isTrue();
  }
}
