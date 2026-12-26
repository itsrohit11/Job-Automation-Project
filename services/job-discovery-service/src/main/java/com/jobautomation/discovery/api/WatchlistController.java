package com.jobautomation.discovery.api;

import com.jobautomation.discovery.api.Dtos.WatchlistCreate;
import com.jobautomation.discovery.api.Dtos.WatchlistEntry;
import com.jobautomation.discovery.api.Dtos.WatchlistUpdate;
import com.jobautomation.discovery.application.WatchlistService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/watchlist")
public class WatchlistController {

  private final WatchlistService service;

  public WatchlistController(WatchlistService service) {
    this.service = service;
  }

  @GetMapping
  public List<WatchlistEntry> list(@AuthenticationPrincipal Jwt jwt) {
    return service.list(jwt.getSubject());
  }

  /** Adds a company after checking that its board exists. */
  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  public WatchlistEntry create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody WatchlistCreate request) {
    return service.create(jwt.getSubject(), request);
  }

  @PutMapping("/{id}")
  public WatchlistEntry update(@AuthenticationPrincipal Jwt jwt, @PathVariable String id, @Valid @RequestBody WatchlistUpdate request) {
    return service.update(jwt.getSubject(), id, request);
  }

  /** Removes the company from the watchlist. Jobs already found stay unless {@code deleteJobs=true}. */
  @DeleteMapping("/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void delete(@AuthenticationPrincipal Jwt jwt, @PathVariable String id, @RequestParam(defaultValue = "false") boolean deleteJobs) {
    service.delete(jwt.getSubject(), id, deleteJobs);
  }
}
