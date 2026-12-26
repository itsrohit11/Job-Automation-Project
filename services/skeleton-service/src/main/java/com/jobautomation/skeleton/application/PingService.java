package com.jobautomation.skeleton.application;

import com.jobautomation.common.web.ApiException;
import com.jobautomation.common.web.CorrelationIds;
import com.jobautomation.skeleton.domain.PingRecord;
import com.jobautomation.skeleton.domain.PingRecordRepository;
import com.jobautomation.skeleton.messaging.PingEventPublisher;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class PingService {

  private static final Logger log = LoggerFactory.getLogger(PingService.class);

  private final PingRecordRepository repository;
  private final PingEventPublisher publisher;

  public PingService(PingRecordRepository repository, PingEventPublisher publisher) {
    this.repository = repository;
    this.publisher = publisher;
  }

  /**
   * Saves the ping, then publishes the event once the transaction has committed so a consumer can
   * never see an event for a row that does not exist yet.
   *
   * <p>Known limitation (Phase 1): if the broker is down at that moment the event is lost. The
   * transactional outbox that closes this gap is introduced with the first real event (Phase 3).
   */
  @Transactional
  public PingRecord create(String message, boolean fail) {
    String correlationId = CorrelationIds.current() != null ? CorrelationIds.current() : CorrelationIds.newId();
    PingRecord record = repository.save(new PingRecord(message, correlationId, fail));
    log.atInfo().addKeyValue("pingId", record.getId()).log("Ping created");

    if (TransactionSynchronizationManager.isSynchronizationActive()) {
      TransactionSynchronizationManager.registerSynchronization(
          new TransactionSynchronization() {
            @Override
            public void afterCommit() {
              publisher.publish(record);
            }
          });
    } else {
      publisher.publish(record);
    }
    return record;
  }

  @Transactional(readOnly = true)
  public PingRecord get(String id) {
    return repository
        .findById(id)
        .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "PING_NOT_FOUND", "No ping with id " + id));
  }

  @Transactional(readOnly = true)
  public List<PingRecord> latest() {
    return repository.findTop50ByOrderByCreatedAtDesc();
  }
}
