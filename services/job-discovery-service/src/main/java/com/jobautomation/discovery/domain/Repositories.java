package com.jobautomation.discovery.domain;

import com.jobautomation.discovery.sources.SourceType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

/** Spring Data repositories of this service (nested so they stay next to each other). */
public final class Repositories {

  private Repositories() {}

  public interface WatchlistRepository extends JpaRepository<WatchlistCompany, String> {
    List<WatchlistCompany> findByUserIdOrderByNameAsc(String userId);

    Optional<WatchlistCompany> findByIdAndUserId(String id, String userId);

    boolean existsByUserIdAndSourceTypeAndBoardToken(String userId, SourceType sourceType, String boardToken);

    List<WatchlistCompany> findByUserIdAndEnabledTrueOrderByNameAsc(String userId);
  }

  public interface JobRepository extends JpaRepository<Job, String>, JpaSpecificationExecutor<Job> {
    Optional<Job> findByUserIdAndFingerprint(String userId, String fingerprint);

    Optional<Job> findByIdAndUserId(String id, String userId);

    List<Job> findByCompanyIdAndStatus(String companyId, JobStatus status);

    long deleteByCompanyIdAndUserId(String companyId, String userId);

    long countByCompanyIdAndUserId(String companyId, String userId);
  }

  public interface JobListingRepository extends JpaRepository<JobListing, String> {
    List<JobListing> findBySourceTypeAndBoardTokenAndExternalIdIn(SourceType type, String boardToken, Collection<String> externalIds);

    List<JobListing> findByJobIdIn(Collection<String> jobIds);

    List<JobListing> findByJobId(String jobId);
  }

  public interface DiscoveryRunRepository extends JpaRepository<DiscoveryRun, String> {
    Page<DiscoveryRun> findByUserId(String userId, Pageable pageable);

    Optional<DiscoveryRun> findByIdAndUserId(String id, String userId);

    boolean existsByUserIdAndStatus(String userId, RunStatus status);

    List<DiscoveryRun> findByStatus(RunStatus status);
  }

  public interface DiscoveryRunSourceRepository extends JpaRepository<DiscoveryRunSource, String> {
    List<DiscoveryRunSource> findByRunIdOrderByCompanyNameAsc(String runId);
  }
}
