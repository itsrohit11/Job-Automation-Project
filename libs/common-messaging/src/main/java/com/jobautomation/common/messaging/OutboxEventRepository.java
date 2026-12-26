package com.jobautomation.common.messaging;

import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface OutboxEventRepository extends JpaRepository<OutboxEvent, String> {

  List<OutboxEvent> findTop50ByStatusOrderByCreatedAtAsc(OutboxEvent.Status status);

  long countByStatus(OutboxEvent.Status status);

  /** Housekeeping: published events older than the cut-off are no longer needed. */
  @Modifying
  @Query("delete from OutboxEvent e where e.status = 'SENT' and e.sentAt < :before")
  int deleteSentBefore(Instant before);
}
