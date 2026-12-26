package com.jobautomation.discovery.application;

import com.jobautomation.common.web.ApiException;
import com.jobautomation.discovery.api.Dtos.WatchlistCreate;
import com.jobautomation.discovery.api.Dtos.WatchlistEntry;
import com.jobautomation.discovery.api.Dtos.WatchlistUpdate;
import com.jobautomation.discovery.domain.Repositories.JobRepository;
import com.jobautomation.discovery.domain.Repositories.WatchlistRepository;
import com.jobautomation.discovery.domain.WatchlistCompany;
import com.jobautomation.discovery.sources.BoardUrlParser;
import com.jobautomation.discovery.sources.JobSourceAdapter;
import com.jobautomation.discovery.sources.RawJob;
import com.jobautomation.discovery.sources.SourceException;
import com.jobautomation.discovery.sources.SourceRegistry;
import com.jobautomation.discovery.sources.SourceType;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Manages the companies whose boards are checked. A company is only added after its board answered. */
@Service
public class WatchlistService {

  private static final Logger log = LoggerFactory.getLogger(WatchlistService.class);

  private final WatchlistRepository repository;
  private final JobRepository jobs;
  private final SourceRegistry registry;

  public WatchlistService(WatchlistRepository repository, JobRepository jobs, SourceRegistry registry) {
    this.repository = repository;
    this.jobs = jobs;
    this.registry = registry;
  }

  public List<WatchlistEntry> list(String userId) {
    return repository.findByUserIdOrderByNameAsc(userId).stream().map(WatchlistEntry::of).toList();
  }

  public WatchlistEntry create(String userId, WatchlistCreate request) {
    SourceType type = request.sourceType();
    String token = request.boardToken() == null ? null : request.boardToken().strip();
    if (request.boardUrl() != null && !request.boardUrl().isBlank()) {
      var board =
          BoardUrlParser.parse(request.boardUrl())
              .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "That address is not a Greenhouse, Lever or Workday job board.",
                  List.of("boardUrl: use an address like https://boards.greenhouse.io/<name>, https://jobs.lever.co/<name> or https://<company>.wd5.myworkdayjobs.com/<site>, or enter the source and board name")));
      type = board.type();
      token = board.token();
    }
    if (type == null || token == null || token.isBlank()) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "Request validation failed", List.of("Enter the job-board address, or the source and the board name"));
    }
    JobSourceAdapter adapter = registry.require(type);
    if (!adapter.isValidBoardToken(token)) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "Request validation failed", List.of(type == SourceType.WORKDAY ? "boardToken: a Workday board name looks like tenant:pod:site, e.g. nvidia:wd5:NVIDIAExternalCareerSite" : "boardToken: use letters, digits, '.', '_' or '-' only (the name from the board's address)"));
    }
    if (repository.existsByUserIdAndSourceTypeAndBoardToken(userId, type, token)) {
      throw new ApiException(HttpStatus.CONFLICT, "DUPLICATE_WATCHLIST_ENTRY", "This board is already on your watchlist");
    }

    List<RawJob> jobs = checkBoard(adapter, type, token);

    String name = request.name() != null && !request.name().isBlank() ? request.name().strip() : defaultName(type, token);
    WatchlistCompany company = new WatchlistCompany(userId, name, type, token, blankToNull(request.notes()));
    if (request.enabled() != null && !request.enabled()) company.update(name, false, company.getNotes());
    company.recordCheck(true, null, jobs.size());
    repository.save(company);
    log.atInfo().addKeyValue("source", type).addKeyValue("board", token).addKeyValue("openJobs", jobs.size()).log("Company added to the watchlist");
    return WatchlistEntry.of(company);
  }

  public WatchlistEntry update(String userId, String id, WatchlistUpdate request) {
    WatchlistCompany company = find(userId, id);
    company.update(request.name().strip(), request.enabled() == null || request.enabled(), blankToNull(request.notes()));
    return WatchlistEntry.of(repository.save(company));
  }

  /** @param deleteJobs also remove the jobs found on this company's board (otherwise they stay, without a company) */
  @Transactional
  public void delete(String userId, String id, boolean deleteJobs) {
    WatchlistCompany company = find(userId, id);
    long removedJobs = deleteJobs ? jobs.deleteByCompanyIdAndUserId(company.getId(), userId) : 0;
    repository.delete(company);
    log.atInfo().addKeyValue("id", id).addKeyValue("jobsRemoved", removedJobs).log("Company removed from the watchlist");
  }

  private WatchlistCompany find(String userId, String id) {
    return repository.findByIdAndUserId(id, userId).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "WATCHLIST_ENTRY_NOT_FOUND", "No such company on your watchlist"));
  }

  private List<RawJob> checkBoard(JobSourceAdapter adapter, SourceType type, String token) {
    try {
      return adapter.list(token);
    } catch (SourceException e) {
      if (e.kind() == SourceException.Kind.NOT_FOUND) {
        throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "BOARD_NOT_FOUND", "There is no " + type.label() + " job board called \"" + token + "\". The name is the last part of the company's job-board address.");
      }
      throw new ApiException(HttpStatus.BAD_GATEWAY, "SOURCE_UNAVAILABLE", "The " + type.label() + " board could not be read right now: " + e.getMessage() + ". Try again in a moment.");
    }
  }

  /** The board name, or for Workday ("tenant:pod:site") the company part. */
  private static String defaultName(SourceType type, String token) {
    return type == SourceType.WORKDAY ? token.substring(0, token.indexOf(':')) : token;
  }

  private static String blankToNull(String s) {
    return s == null || s.isBlank() ? null : s.strip();
  }
}
