package com.jobautomation.skeleton.domain;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PingRecordRepository extends JpaRepository<PingRecord, String> {

  List<PingRecord> findTop50ByOrderByCreatedAtDesc();
}
