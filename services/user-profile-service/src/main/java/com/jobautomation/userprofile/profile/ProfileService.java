package com.jobautomation.userprofile.profile;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The personal-information part of the profile; one profile per user, created on the first save. */
@Service
public class ProfileService {

  private final Repositories.ProfileRepository profiles;

  public ProfileService(Repositories.ProfileRepository profiles) {
    this.profiles = profiles;
  }

  /**
   * Returns the user's profile, or an empty unsaved one when nothing has been saved yet. For reads: a read never
   * writes, so it is safe in a read-only transaction and when several screens load at once on a new installation.
   */
  @Transactional(readOnly = true)
  public Profile findOrEmpty(String userId) {
    return profiles.findByUserId(userId).orElseGet(() -> new Profile(userId));
  }

  /** Returns the user's profile, creating an empty one the first time. For writes only. */
  @Transactional
  public Profile getOrCreate(String userId) {
    return profiles
        .findByUserId(userId)
        .orElseGet(
            () -> {
              try {
                return profiles.saveAndFlush(new Profile(userId));
              } catch (DataIntegrityViolationException raceWithAnotherRequest) {
                return profiles.findByUserId(userId).orElseThrow(() -> raceWithAnotherRequest);
              }
            });
  }

  @Transactional(readOnly = true)
  public Dtos.ProfileDto get(String userId) {
    return findOrEmpty(userId).toDto();
  }

  @Transactional
  public Dtos.ProfileDto update(String userId, Dtos.ProfileDto dto) {
    Profile profile = getOrCreate(userId);
    profile.apply(dto);
    return profiles.save(profile).toDto();
  }
}
