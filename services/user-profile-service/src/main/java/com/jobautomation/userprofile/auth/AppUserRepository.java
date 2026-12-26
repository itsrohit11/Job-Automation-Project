package com.jobautomation.userprofile.auth;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AppUserRepository extends JpaRepository<AppUser, String> {

  Optional<AppUser> findByUsername(String username);

  /** The single sign-in account (the app has one user; see decision D-10). */
  Optional<AppUser> findFirstByEnabledTrueOrderByCreatedAtAsc();
}
