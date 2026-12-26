package com.jobautomation.userprofile.preferences;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JobPreferenceRepository extends JpaRepository<JobPreference, String> {

  Optional<JobPreference> findByUserId(String userId);
}
