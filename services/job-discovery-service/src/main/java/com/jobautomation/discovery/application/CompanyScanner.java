package com.jobautomation.discovery.application;

import com.jobautomation.common.messaging.OutboxService;
import com.jobautomation.discovery.config.DiscoveryProperties;
import com.jobautomation.discovery.domain.CompanyOutcome;
import com.jobautomation.discovery.domain.DiscoveryRun;
import com.jobautomation.discovery.domain.DiscoveryRunSource;
import com.jobautomation.discovery.domain.Job;
import com.jobautomation.discovery.domain.JobListing;
import com.jobautomation.discovery.domain.JobStatus;
import com.jobautomation.discovery.domain.Repositories.DiscoveryRunSourceRepository;
import com.jobautomation.discovery.domain.Repositories.JobListingRepository;
import com.jobautomation.discovery.domain.Repositories.JobRepository;
import com.jobautomation.discovery.domain.Repositories.WatchlistRepository;
import com.jobautomation.discovery.domain.WatchlistCompany;
import com.jobautomation.discovery.matching.Fingerprints;
import com.jobautomation.discovery.matching.JobFilter;
import com.jobautomation.discovery.matching.Rejection;
import com.jobautomation.discovery.messaging.DiscoveryMessaging;
import com.jobautomation.discovery.sources.JobSourceAdapter;
import com.jobautomation.discovery.sources.RawJob;
import com.jobautomation.discovery.sources.SourceException;
import com.jobautomation.discovery.sources.SourceRegistry;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * Checks one company's board: fetch the list, screen it with the preferences, fetch descriptions only for jobs
 * that look right and are new or changed, then store the result (new jobs, updated jobs, jobs that disappeared)
 * in ONE database transaction together with the events for new jobs.
 *
 * <p>Network calls happen outside any transaction, so a slow board never holds a database connection.
 */
@Component
public class CompanyScanner {

  private static final Logger log = LoggerFactory.getLogger(CompanyScanner.class);

  record Accepted(RawJob raw, JobFilter.Match match) {}

  private final SourceRegistry registry;
  private final JobRepository jobs;
  private final JobListingRepository listings;
  private final DiscoveryRunSourceRepository runSources;
  private final WatchlistRepository watchlist;
  private final TransactionTemplate tx;
  private final OutboxService outbox;
  private final DiscoveryProperties properties;
  private final JsonMapper json;

  public CompanyScanner(
      SourceRegistry registry,
      JobRepository jobs,
      JobListingRepository listings,
      DiscoveryRunSourceRepository runSources,
      WatchlistRepository watchlist,
      TransactionTemplate tx,
      OutboxService outbox,
      DiscoveryProperties properties,
      JsonMapper json) {
    this.registry = registry;
    this.jobs = jobs;
    this.listings = listings;
    this.runSources = runSources;
    this.watchlist = watchlist;
    this.tx = tx;
    this.outbox = outbox;
    this.properties = properties;
    this.json = json;
  }

  /** Never throws for a board problem: the outcome says what happened. */
  public CompanyOutcome scan(DiscoveryRun run, WatchlistCompany company, JobFilter filter) {
    long started = System.nanoTime();
    CompanyOutcome outcome;
    try {
      outcome = doScan(run, company, filter);
    } catch (SourceException e) {
      log.atWarn().addKeyValue("company", company.getName()).addKeyValue("kind", e.kind()).addKeyValue("reason", e.getMessage()).log("Board could not be read");
      outcome = CompanyOutcome.failed(e.getMessage());
    } catch (RuntimeException e) {
      log.atError().addKeyValue("company", company.getName()).setCause(e).log("Unexpected error while checking a board");
      outcome = CompanyOutcome.failed("Unexpected error: " + e.getClass().getSimpleName());
    }
    long ms = (System.nanoTime() - started) / 1_000_000;
    final CompanyOutcome result = outcome;
    String rejectedJson = rejectedJson(result);
    tx.executeWithoutResult(
        s -> {
          runSources.save(new DiscoveryRunSource(run.getId(), company, result, rejectedJson, ms));
          watchlist.findById(company.getId()).ifPresent(c -> {
            c.recordCheck(result.ok(), result.error(), result.ok() ? result.fetched() : null);
            watchlist.save(c);
          });
        });
    log.atInfo()
        .addKeyValue("company", company.getName())
        .addKeyValue("source", company.getSourceType())
        .addKeyValue("ok", result.ok())
        .addKeyValue("fetched", result.fetched())
        .addKeyValue("matched", result.matched())
        .addKeyValue("new", result.newJobs())
        .addKeyValue("updated", result.updatedJobs())
        .addKeyValue("closed", result.closedJobs())
        .addKeyValue("durationMs", ms)
        .log("Company checked");
    return result;
  }

  private CompanyOutcome doScan(DiscoveryRun run, WatchlistCompany company, JobFilter filter) {
    JobSourceAdapter adapter = registry.require(company.getSourceType());
    String token = company.getBoardToken();
    Instant now = Instant.now();

    List<RawJob> all = adapter.list(token);
    Set<String> allIds = all.stream().map(RawJob::externalId).collect(Collectors.toSet());

    // Stage 1: what the list alone tells us.
    Map<Rejection, Integer> rejected = new EnumMap<>(Rejection.class);
    List<RawJob> candidates = new ArrayList<>();
    for (RawJob raw : all) {
      Optional<Rejection> r = filter.screen(raw, company.getName(), now);
      // A list that only says "3 Locations" cannot reject by place: the details are read first (stage 2)
      if (r.isPresent() && r.get() == Rejection.LOCATION && adapter.locationNeedsDetail(raw)) r = Optional.empty();
      if (r.isPresent()) rejected.merge(r.get(), 1, Integer::sum);
      else candidates.add(raw);
    }

    // Which candidates did we already store and have not changed since?
    Map<String, JobListing> known =
        candidates.isEmpty()
            ? Map.of()
            : listings
                .findBySourceTypeAndBoardTokenAndExternalIdIn(company.getSourceType(), token, candidates.stream().map(RawJob::externalId).toList())
                .stream()
                .collect(Collectors.toMap(JobListing::getExternalId, l -> l, (a, b) -> a));

    // Stage 2: descriptions, only where needed.
    List<Accepted> accepted = new ArrayList<>();
    List<String> unchangedIds = new ArrayList<>();
    int budget = properties.getMaxDetailsPerCompany();
    int deferred = 0;
    for (RawJob c : candidates) {
      JobListing existing = known.get(c.externalId());
      if (existing != null && Objects.equals(existing.getSourceUpdatedAt(), c.updatedAt())) {
        unchangedIds.add(c.externalId());
        continue;
      }
      RawJob enriched = c;
      if (!adapter.listIncludesDescription()) {
        if (budget-- <= 0) {
          deferred++;
          continue;
        }
        pause();
        try {
          enriched = adapter.enrich(token, c);
        } catch (SourceException e) {
          if (e.kind() == SourceException.Kind.NOT_FOUND) continue; // withdrawn between the list and now
          throw e; // the board is struggling: report the company as failed and retry next run
        }
      }
      if (adapter.locationNeedsDetail(c)) {
        Optional<Rejection> again = filter.screen(enriched, company.getName(), now); // now with the real places
        if (again.isPresent()) {
          rejected.merge(again.get(), 1, Integer::sum);
          continue;
        }
      }
      JobFilter.Result r = filter.screenWithDescription(enriched, now);
      if (r.isAccepted()) accepted.add(new Accepted(enriched, r.match()));
      else rejected.merge(r.rejection(), 1, Integer::sum);
    }

    int[] counts = tx.execute(s -> persist(run, company, accepted, unchangedIds, known, allIds, all.isEmpty()));
    String note = deferred > 0 ? deferred + " job descriptions were left for the next run (limit per run: " + properties.getMaxDetailsPerCompany() + ")" : null;
    return new CompanyOutcome(true, all.size(), accepted.size() + unchangedIds.size(), counts[0], counts[1], counts[2], rejected, note);
  }

  /** @return {new, updated, closed} */
  private int[] persist(
      DiscoveryRun run, WatchlistCompany company, List<Accepted> accepted, List<String> unchangedIds, Map<String, JobListing> known, Set<String> allIds, boolean boardEmpty) {
    int created = 0;
    int updated = 0;
    int closed = 0;
    String userId = run.getUserId();

    for (String id : unchangedIds) {
      JobListing l = known.get(id);
      l.seen(l.getUrl(), l.getSourceUpdatedAt());
      listings.save(l);
      Job stored = jobs.findById(l.getJobId()).orElse(null);
      if (stored != null) {
        if (stored.getStatus() == JobStatus.CLOSED) updated++; // listed again after it had disappeared: worth noticing
        stored.seen();
        jobs.save(stored);
      }
    }

    for (Accepted a : accepted) {
      RawJob r = a.raw();
      String fingerprint = Fingerprints.of(company.getName(), r.title(), r.location());
      JobListing listing = known.get(r.externalId());
      Job job = listing != null ? jobs.findById(listing.getJobId()).orElse(null) : null;
      if (job == null) job = jobs.findByUserIdAndFingerprint(userId, fingerprint).orElse(null);
      String skills = String.join(", ", a.match().skills());
      skills = skills.substring(0, Math.min(skills.length(), 500));

      if (job == null) {
        job = new Job(userId, fingerprint, company.getId(), company.getName(), r.title(), run.getId());
        job.refresh(r.location(), r.workMode(), r.department(), r.employmentType(), r.descriptionText(), r.url(), r.postedAt(), a.match().role(), skills);
        jobs.save(job);
        created++;
        outbox.enqueue(
            DiscoveryMessaging.DISCOVERED_EVENT,
            DiscoveryMessaging.SCHEMA_VERSION,
            DiscoveryMessaging.DISCOVERED_KEY,
            run.getCorrelationId(),
            null,
            new DiscoveryMessaging.JobDiscovered(job.getId(), company.getName(), r.title(), r.location(), company.getSourceType().name(), r.externalId(), r.url(), r.postedAt(), fingerprint, job.getUserId()));
      } else {
        boolean changed = job.refresh(r.location(), r.workMode(), r.department(), r.employmentType(), r.descriptionText(), r.url(), r.postedAt(), a.match().role(), skills);
        jobs.save(job);
        // the same job listed twice in one run (two postings, same fingerprint) is a duplicate, not an update
        if (changed && !run.getId().equals(job.getFirstRunId())) updated++;
      }

      if (listing == null) {
        listing = new JobListing(job.getId(), company.getSourceType(), company.getBoardToken(), r.externalId(), r.url(), r.updatedAt());
      } else {
        listing.seen(r.url(), r.updatedAt());
      }
      listings.save(listing);
    }

    // Jobs that are no longer on the board. An empty board is suspicious (outage, wrong answer): never close on it.
    List<Job> active = jobs.findByCompanyIdAndStatus(company.getId(), JobStatus.ACTIVE);
    if (!active.isEmpty()) {
      if (boardEmpty) {
        log.atWarn().addKeyValue("company", company.getName()).log("Board returned no jobs: not closing {} stored jobs", active.size());
      } else {
        Set<String> activeIds = active.stream().map(Job::getId).collect(Collectors.toSet());
        Set<String> stillListed = new HashSet<>();
        for (JobListing l : listings.findByJobIdIn(activeIds)) {
          if (l.getSourceType() == company.getSourceType() && l.getBoardToken().equals(company.getBoardToken()) && allIds.contains(l.getExternalId())) {
            stillListed.add(l.getJobId());
          }
        }
        for (Job j : active) {
          if (!stillListed.contains(j.getId())) {
            j.close();
            jobs.save(j);
            closed++;
          }
        }
      }
    }
    return new int[] {created, updated, closed};
  }

  private void pause() {
    try {
      Thread.sleep(properties.getDetailDelay().toMillis());
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }

  private String rejectedJson(CompanyOutcome o) {
    if (o.rejected() == null || o.rejected().isEmpty()) return null;
    Map<String, Integer> byName = new java.util.LinkedHashMap<>();
    o.rejected().forEach((k, v) -> byName.put(k.name(), v));
    return json.writeValueAsString(byName);
  }
}
