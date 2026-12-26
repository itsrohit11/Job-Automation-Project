package com.jobautomation.userprofile.resume;

import com.jobautomation.common.web.ApiException;
import com.jobautomation.userprofile.profile.Certification;
import com.jobautomation.userprofile.profile.Dtos;
import com.jobautomation.userprofile.profile.Education;
import com.jobautomation.userprofile.profile.Employment;
import com.jobautomation.userprofile.profile.Profile;
import com.jobautomation.userprofile.profile.ProfileService;
import com.jobautomation.userprofile.profile.Project;
import com.jobautomation.userprofile.profile.Repositories;
import com.jobautomation.userprofile.profile.Skill;
import jakarta.persistence.EntityManager;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/** Assembles the master resume from the profile, stores immutable snapshots, and imports a whole document. */
@Service
public class MasterResumeService {

  private static final Logger log = LoggerFactory.getLogger(MasterResumeService.class);
  private static final Pattern UUID_PATTERN = Pattern.compile("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");

  public record SnapshotSummary(String id, int versionNumber, String label, String contentSha256, String sourceFileName, Instant createdAt) {}

  public record SnapshotDetail(SnapshotSummary summary, MasterResumeDocument document) {}

  public record ImportResult(int education, int employment, int projects, int certifications, int skills) {}

  private final ProfileService profiles;
  private final Repositories.ProfileRepository profileRepository;
  private final Repositories.EducationRepository education;
  private final Repositories.EmploymentRepository employment;
  private final Repositories.ProjectRepository projects;
  private final Repositories.CertificationRepository certifications;
  private final Repositories.SkillRepository skills;
  private final MasterResumeVersionRepository versions;
  private final JsonMapper jsonMapper;
  private final EntityManager entityManager;

  public MasterResumeService(
      ProfileService profiles,
      Repositories.ProfileRepository profileRepository,
      Repositories.EducationRepository education,
      Repositories.EmploymentRepository employment,
      Repositories.ProjectRepository projects,
      Repositories.CertificationRepository certifications,
      Repositories.SkillRepository skills,
      MasterResumeVersionRepository versions,
      JsonMapper jsonMapper,
      EntityManager entityManager) {
    this.profiles = profiles;
    this.profileRepository = profileRepository;
    this.education = education;
    this.employment = employment;
    this.projects = projects;
    this.certifications = certifications;
    this.skills = skills;
    this.versions = versions;
    this.jsonMapper = jsonMapper;
    this.entityManager = entityManager;
  }

  @Transactional
  public MasterResumeDocument assemble(String userId) {
    Profile profile = profiles.findOrEmpty(userId);
    String pid = profile.getId();
    return new MasterResumeDocument(
        Instant.now(),
        profile.toDto(),
        education.findByProfileIdOrderBySortOrderAscStartDateDesc(pid).stream().map(Education::toDto).toList(),
        employment.findByProfileIdOrderBySortOrderAscStartDateDesc(pid).stream().map(Employment::toDto).toList(),
        projects.findByProfileIdOrderBySortOrderAscStartDateDesc(pid).stream().map(Project::toDto).toList(),
        certifications.findByProfileIdOrderBySortOrderAscIssueDateDesc(pid).stream().map(Certification::toDto).toList(),
        skills.findByProfileIdOrderByCategoryAscNameAsc(pid).stream().map(Skill::toDto).toList());
  }

  @Transactional
  public SnapshotSummary createSnapshot(String userId, String label, String sourceFileName) {
    MasterResumeDocument document = assemble(userId);
    String json = jsonMapper.writeValueAsString(document);
    int next = versions.findFirstByUserIdOrderByVersionNumberDesc(userId).map(v -> v.getVersionNumber() + 1).orElse(1);
    MasterResumeVersion saved =
        versions.save(new MasterResumeVersion(userId, next, clean(label), json, sha256(json), clean(sourceFileName)));
    log.atInfo().addKeyValue("version", next).addKeyValue("sha256", saved.getContentSha256()).log("Master resume snapshot created");
    return summary(saved);
  }

  @Transactional(readOnly = true)
  public List<SnapshotSummary> listSnapshots(String userId) {
    return versions.findByUserIdOrderByVersionNumberDesc(userId).stream().map(MasterResumeService::summary).toList();
  }

  @Transactional(readOnly = true)
  public SnapshotDetail getSnapshot(String userId, String id) {
    MasterResumeVersion v =
        versions
            .findByIdAndUserId(id, userId)
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "SNAPSHOT_NOT_FOUND", "No master resume snapshot with id " + id));
    if (!sha256(v.getSnapshotJson()).equals(v.getContentSha256())) {
      log.atError().addKeyValue("snapshotId", id).log("Snapshot content does not match its stored hash");
      throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "SNAPSHOT_CORRUPT", "The stored snapshot failed its integrity check");
    }
    return new SnapshotDetail(summary(v), jsonMapper.readValue(v.getSnapshotJson(), MasterResumeDocument.class));
  }

  /**
   * Replaces the whole profile (personal data and every section) with the given document in one
   * transaction: either everything is imported or nothing changes.
   */
  @Transactional
  public ImportResult importDocument(String userId, MasterResumeDocument doc) {
    validateImport(doc);
    Profile existing = profiles.getOrCreate(userId);
    String pid = existing.getId();

    skills.deleteByProfileId(pid);
    certifications.deleteByProfileId(pid);
    projects.deleteByProfileId(pid);
    employment.deleteByProfileId(pid);
    education.deleteByProfileId(pid);
    entityManager.flush();
    entityManager.clear();

    Profile profile = profileRepository.findById(pid).orElseThrow();
    profile.apply(doc.personal());
    profileRepository.save(profile);

    nullSafe(doc.education()).forEach(d -> education.save(new Education(pid, d)));
    nullSafe(doc.employment()).forEach(d -> employment.save(new Employment(pid, d)));
    nullSafe(doc.projects()).forEach(d -> projects.save(new Project(pid, d)));
    nullSafe(doc.certifications()).forEach(d -> certifications.save(new Certification(pid, d)));
    nullSafe(doc.skills()).forEach(d -> skills.save(new Skill(pid, d)));

    ImportResult result =
        new ImportResult(
            nullSafe(doc.education()).size(),
            nullSafe(doc.employment()).size(),
            nullSafe(doc.projects()).size(),
            nullSafe(doc.certifications()).size(),
            nullSafe(doc.skills()).size());
    log.atInfo()
        .addKeyValue("education", result.education())
        .addKeyValue("employment", result.employment())
        .addKeyValue("projects", result.projects())
        .addKeyValue("certifications", result.certifications())
        .addKeyValue("skills", result.skills())
        .log("Master resume imported");
    return result;
  }

  // ---- validation -----------------------------------------------------------------------------

  private static void validateImport(MasterResumeDocument doc) {
    List<String> errors = new ArrayList<>();
    Set<String> ids = new HashSet<>();
    nullSafe(doc.education()).forEach(d -> checkId(errors, ids, "education", d.id()));
    nullSafe(doc.certifications()).forEach(d -> checkId(errors, ids, "certification", d.id()));
    nullSafe(doc.employment()).forEach(d -> {
      checkId(errors, ids, "employment", d.id());
      nullSafe(d.bullets()).forEach(b -> checkId(errors, ids, "employment bullet", b.id()));
    });
    nullSafe(doc.projects()).forEach(d -> {
      checkId(errors, ids, "project", d.id());
      nullSafe(d.bullets()).forEach(b -> checkId(errors, ids, "project bullet", b.id()));
    });
    Set<String> skillNames = new HashSet<>();
    nullSafe(doc.skills()).forEach(d -> {
      checkId(errors, ids, "skill", d.id());
      if (!skillNames.add(d.name().strip().toLowerCase(Locale.ROOT))) {
        errors.add("skills: \"" + d.name().strip() + "\" appears more than once");
      }
    });
    if (!errors.isEmpty()) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "The master resume document is not valid", errors);
    }
  }

  private static void checkId(List<String> errors, Set<String> seen, String what, String id) {
    if (id == null) {
      return;
    }
    if (!UUID_PATTERN.matcher(id).matches()) {
      errors.add(what + ": id \"" + id + "\" is not a UUID");
    } else if (!seen.add(id.toLowerCase(Locale.ROOT))) {
      errors.add(what + ": id " + id + " is used more than once");
    }
  }

  private static <T> List<T> nullSafe(List<T> list) {
    return list == null ? List.of() : list;
  }

  private static String clean(String value) {
    if (value == null || value.isBlank()) {
      return null;
    }
    String s = value.strip();
    return s.length() > 200 ? s.substring(0, 200) : s;
  }

  private static SnapshotSummary summary(MasterResumeVersion v) {
    return new SnapshotSummary(v.getId(), v.getVersionNumber(), v.getLabel(), v.getContentSha256(), v.getSourceFileName(), v.getCreatedAt());
  }

  static String sha256(String text) {
    try {
      return java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("SHA-256 is not available", e);
    }
  }
}
