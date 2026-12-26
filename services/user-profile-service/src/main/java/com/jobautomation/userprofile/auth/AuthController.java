package com.jobautomation.userprofile.auth;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

  public record LoginRequest(@NotBlank @Size(max = 100) String username, @NotBlank @Size(max = 200) String password) {}

  public record RefreshRequest(@NotBlank @Size(max = 200) String refreshToken) {}

  private final AuthService service;

  public AuthController(AuthService service) {
    this.service = service;
  }

  @PostMapping("/login")
  public AuthService.TokenPair login(@Valid @RequestBody LoginRequest request) {
    return service.login(request.username().trim(), request.password());
  }

  @PostMapping("/refresh")
  public AuthService.TokenPair refresh(@Valid @RequestBody RefreshRequest request) {
    return service.refresh(request.refreshToken());
  }

  @PostMapping("/logout")
  public ResponseEntity<Void> logout(@Valid @RequestBody RefreshRequest request) {
    service.logout(request.refreshToken());
    return ResponseEntity.noContent().build();
  }

  @GetMapping("/me")
  public AuthService.UserInfo me(@AuthenticationPrincipal Jwt jwt) {
    return service.me(jwt.getSubject());
  }
}
