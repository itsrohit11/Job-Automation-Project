package com.jobautomation.userprofile.auth;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Creates the single administrator on first start from {@code APP_ADMIN_USERNAME} / {@code APP_ADMIN_PASSWORD}.
 * Refuses weak or placeholder passwords so the example value from .env.example can never be used.
 */
@Component
public class AdminBootstrap implements ApplicationRunner {

  static final int MIN_PASSWORD_LENGTH = 12;

  private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);

  private final AppUserRepository users;
  private final PasswordEncoder passwordEncoder;
  private final AuthProperties properties;

  public AdminBootstrap(AppUserRepository users, PasswordEncoder passwordEncoder, AuthProperties properties) {
    this.users = users;
    this.passwordEncoder = passwordEncoder;
    this.properties = properties;
  }

  @Override
  @Transactional
  public void run(ApplicationArguments args) {
    if (users.count() > 0) {
      return;
    }
    String username = properties.getAdmin().getUsername();
    String password = properties.getAdmin().getPassword();
    validate(username, password);
    users.save(new AppUser(username.trim(), passwordEncoder.encode(password), AppUser.ROLE_ADMIN));
    log.atInfo().addKeyValue("username", username.trim()).log("First start: administrator account created");
  }

  static void validate(String username, String password) {
    if (username == null || username.isBlank()) {
      throw new IllegalStateException("APP_ADMIN_USERNAME is empty");
    }
    if (password == null || password.isBlank()) {
      throw new IllegalStateException(
          "No user exists yet and APP_ADMIN_PASSWORD is not set. Set it in .env (at least " + MIN_PASSWORD_LENGTH + " characters).");
    }
    if (password.toLowerCase().contains("change-me")) {
      throw new IllegalStateException("APP_ADMIN_PASSWORD still contains the 'change-me' placeholder. Choose a real password.");
    }
    if (password.length() < MIN_PASSWORD_LENGTH) {
      throw new IllegalStateException("APP_ADMIN_PASSWORD must be at least " + MIN_PASSWORD_LENGTH + " characters.");
    }
  }
}
