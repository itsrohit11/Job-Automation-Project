package com.jobautomation.userprofile.profile;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** Spring Data repositories for the profile aggregate (kept together: they are tiny and always change together). */
public final class Repositories {

  private Repositories() {}

  public interface ProfileRepository extends JpaRepository<Profile, String> {
    Optional<Profile> findByUserId(String userId);
  }

  public interface EducationRepository extends JpaRepository<Education, String> {
    List<Education> findByProfileIdOrderBySortOrderAscStartDateDesc(String profileId);

    Optional<Education> findByIdAndProfileId(String id, String profileId);

    void deleteByProfileId(String profileId);
  }

  public interface EmploymentRepository extends JpaRepository<Employment, String> {
    List<Employment> findByProfileIdOrderBySortOrderAscStartDateDesc(String profileId);

    Optional<Employment> findByIdAndProfileId(String id, String profileId);

    void deleteByProfileId(String profileId);
  }

  public interface ProjectRepository extends JpaRepository<Project, String> {
    List<Project> findByProfileIdOrderBySortOrderAscStartDateDesc(String profileId);

    Optional<Project> findByIdAndProfileId(String id, String profileId);

    void deleteByProfileId(String profileId);
  }

  public interface CertificationRepository extends JpaRepository<Certification, String> {
    List<Certification> findByProfileIdOrderBySortOrderAscIssueDateDesc(String profileId);

    Optional<Certification> findByIdAndProfileId(String id, String profileId);

    void deleteByProfileId(String profileId);
  }

  public interface SkillRepository extends JpaRepository<Skill, String> {
    List<Skill> findByProfileIdOrderByCategoryAscNameAsc(String profileId);

    Optional<Skill> findByIdAndProfileId(String id, String profileId);

    boolean existsByProfileIdAndNameIgnoreCase(String profileId, String name);

    boolean existsByProfileIdAndNameIgnoreCaseAndIdNot(String profileId, String name, String id);

    void deleteByProfileId(String profileId);
  }
}
