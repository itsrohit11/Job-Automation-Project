package com.jobautomation.discovery.sources;

import java.time.Duration;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** All adapters by type. */
@Component
public class SourceRegistry {

  private final Map<SourceType, JobSourceAdapter> adapters = new EnumMap<>(SourceType.class);

  static final String LEVER_BASE = "https://api.lever.co/v0/postings/";
  static final String LEVER_EU_BASE = "https://api.eu.lever.co/v0/postings/";

  public SourceRegistry(
      GreenhouseAdapter greenhouse,
      BoardFetcher fetcher,
      JsonMapper json,
      @Value("${app.sources.lever-base:" + LEVER_BASE + "}") String leverBase,
      @Value("${app.sources.lever-eu-base:" + LEVER_EU_BASE + "}") String leverEuBase,
      @Value("${app.sources.workday-host-template:" + WorkdayAdapter.DEFAULT_HOST_TEMPLATE + "}") String workdayHostTemplate,
      @Value("${app.sources.workday-country:India}") String workdayCountry,
      @Value("${app.sources.workday-max-jobs:1000}") int workdayMaxJobs,
      @Value("${app.sources.workday-page-delay:150ms}") Duration workdayPageDelay) {
    adapters.put(SourceType.GREENHOUSE, greenhouse);
    adapters.put(SourceType.LEVER, new LeverAdapter(SourceType.LEVER, leverBase, fetcher, json));
    adapters.put(SourceType.LEVER_EU, new LeverAdapter(SourceType.LEVER_EU, leverEuBase, fetcher, json));
    adapters.put(SourceType.WORKDAY, new WorkdayAdapter(fetcher, json, workdayHostTemplate, workdayCountry, workdayMaxJobs, workdayPageDelay));
  }

  public Optional<JobSourceAdapter> find(SourceType type) {
    return Optional.ofNullable(adapters.get(type));
  }

  public JobSourceAdapter require(SourceType type) {
    return find(type).orElseThrow(() -> new IllegalStateException("No adapter for " + type));
  }

  public List<JobSourceAdapter> all() {
    return List.copyOf(adapters.values());
  }
}
