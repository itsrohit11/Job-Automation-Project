package com.jobautomation.discovery.api;

import com.jobautomation.discovery.api.Dtos.SourceInfo;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** An honest list of where jobs can and cannot come from (decision D-03). */
@RestController
@RequestMapping("/api/v1/sources")
public class SourcesController {

  private static final List<SourceInfo> SOURCES =
      List.of(
          new SourceInfo("GREENHOUSE", "Greenhouse job boards", "AUTOMATED", "Public job-board API, read-only, no login. Add a company by its board address, e.g. boards.greenhouse.io/<name>."),
          new SourceInfo("LEVER", "Lever job boards", "AUTOMATED", "Public postings API, read-only, no login. Add a company by its board address, e.g. jobs.lever.co/<name>."),
          new SourceInfo("LEVER_EU", "Lever job boards (EU)", "AUTOMATED", "Same as Lever, for companies hosted in Lever's EU region (jobs.eu.lever.co/<name>)."),
          new SourceInfo("ALERT_EMAILS", "Job-alert emails (LinkedIn, Naukri and others)", "PLANNED", "Reading the alert emails these sites send you is planned (read-only mailbox access). Not built yet."),
          new SourceInfo("WORKDAY", "Workday career sites", "AUTOMATED", "Reads the public job search of a company's Workday career page, read-only, no login. Add a company by pasting its career-page address, e.g. https://nvidia.wd5.myworkdayjobs.com/NVIDIAExternalCareerSite. This is not an official API, so a company can break it; only India jobs are requested when the site has a country filter."),
          new SourceInfo("LINKEDIN_NAUKRI", "LinkedIn and Naukri search", "NOT_AUTOMATED", "These sites offer no public job-search API and their terms forbid automated access, so the app does not scrape them (decision D-03). Use their alert emails or open them yourself."),
          new SourceInfo("REVIEW_SITES", "Glassdoor, Indeed, AmbitionBox reviews", "NOT_AUTOMATED", "No open review API; handled later as links plus text you paste (decision D-04)."));

  @GetMapping
  public List<SourceInfo> list() {
    return SOURCES;
  }
}
