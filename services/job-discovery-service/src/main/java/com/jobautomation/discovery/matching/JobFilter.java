package com.jobautomation.discovery.matching;

import com.jobautomation.discovery.sources.RawJob;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Applies the user's preferences in two stages so that descriptions are fetched only for jobs that already look
 * right: {@link #screen} uses what a job list contains (title, location, dates), {@link #screenWithDescription}
 * adds the description-based rules.
 *
 * <p>Rules (all must hold): the title matches an enabled role; the location and work mode fit; the company, title
 * and keywords are not excluded; the job is not older than "posted within"; and, when "skills a job should ask
 * for" is not empty, the job text mentions AT LEAST ONE of them. Optional skills never exclude a job; the ones
 * found are recorded. Salary, experience, company size / type, industry and employment type are not applied
 * in Phase 3 (the boards do not provide them reliably); the AI analysis of Phase 4 covers fit.
 */
public final class JobFilter {

  /** A job that passed, with what matched. */
  public record Match(String role, List<String> skills) {}

  private final SearchCriteria criteria;

  public JobFilter(SearchCriteria criteria) {
    this.criteria = criteria;
  }

  /** Stage 1: no description needed. */
  public Optional<Rejection> screen(RawJob job, String companyName, Instant now) {
    if (criteria.excludedCompanies().stream().anyMatch(c -> Text.normalize(c).equals(Text.normalize(companyName)))) {
      return Optional.of(Rejection.EXCLUDED_COMPANY);
    }
    if (TitleMatcher.match(job.title(), criteria.roles()).isEmpty()) {
      return Optional.of(Rejection.ROLE);
    }
    if (criteria.excludedTitles().stream().anyMatch(t -> Text.containsTerm(job.title(), t))) {
      return Optional.of(Rejection.EXCLUDED_TITLE);
    }
    if (criteria.excludedKeywords().stream().anyMatch(k -> Text.containsTerm(job.title(), k))) {
      return Optional.of(Rejection.EXCLUDED_KEYWORD);
    }
    if (!LocationMatcher.matches(job.location(), job.workMode(), criteria.locations())) {
      return Optional.of(Rejection.LOCATION);
    }
    if (!LocationMatcher.workModeAllowed(job.workMode(), criteria.workModes())) {
      return Optional.of(Rejection.WORK_MODE);
    }
    Instant date = job.postedAt() != null ? job.postedAt() : job.updatedAt();
    if (tooOld(date, now)) {
      return Optional.of(Rejection.TOO_OLD);
    }
    return Optional.empty();
  }

  /** Stage 2: the description is known. Returns the rejection, or the match details. */
  public Result screenWithDescription(RawJob job, Instant now) {
    if (tooOld(job.postedAt(), now)) {
      return Result.rejected(Rejection.TOO_OLD);
    }
    String text = job.title() + "\n" + (job.descriptionText() == null ? "" : job.descriptionText());
    if (criteria.excludedKeywords().stream().anyMatch(k -> Text.containsTerm(text, k))) {
      return Result.rejected(Rejection.EXCLUDED_KEYWORD);
    }
    List<String> skills = new ArrayList<>();
    boolean anyRequired = false;
    for (String s : criteria.requiredSkills()) {
      if (Text.containsTerm(text, s)) {
        anyRequired = true;
        skills.add(s);
      }
    }
    if (!criteria.requiredSkills().isEmpty() && !anyRequired) {
      return Result.rejected(Rejection.MISSING_SKILL);
    }
    for (String s : criteria.optionalSkills()) {
      if (Text.containsTerm(text, s) && !skills.contains(s)) skills.add(s);
    }
    String role = TitleMatcher.match(job.title(), criteria.roles()).orElse(null);
    return Result.accepted(new Match(role, skills));
  }

  private boolean tooOld(Instant date, Instant now) {
    Integer days = criteria.postedWithinDays();
    return days != null && date != null && date.isBefore(now.minus(Duration.ofDays(days)));
  }

  /** Outcome of stage 2. */
  public record Result(Rejection rejection, Match match) {
    static Result rejected(Rejection r) {
      return new Result(r, null);
    }

    static Result accepted(Match m) {
      return new Result(null, m);
    }

    public boolean isAccepted() {
      return rejection == null;
    }
  }
}
