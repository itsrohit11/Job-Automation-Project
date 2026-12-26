package com.jobautomation.userprofile.resume;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MasterResumeVersionRepository extends JpaRepository<MasterResumeVersion, String> {

  List<MasterResumeVersion> findByUserIdOrderByVersionNumberDesc(String userId);

  Optional<MasterResumeVersion> findByIdAndUserId(String id, String userId);

  Optional<MasterResumeVersion> findFirstByUserIdOrderByVersionNumberDesc(String userId);
}
