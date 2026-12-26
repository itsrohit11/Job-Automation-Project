package com.jobautomation.userprofile.preferences;

import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/preferences")
public class PreferenceController {

  private final PreferenceService service;

  public PreferenceController(PreferenceService service) {
    this.service = service;
  }

  @GetMapping
  public PreferencesDto get(@AuthenticationPrincipal Jwt jwt) {
    return service.get(jwt.getSubject());
  }

  /** Replaces all preferences with the given document. */
  @PutMapping
  public PreferencesDto replace(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody PreferencesDto dto) {
    return service.replace(jwt.getSubject(), dto);
  }
}
