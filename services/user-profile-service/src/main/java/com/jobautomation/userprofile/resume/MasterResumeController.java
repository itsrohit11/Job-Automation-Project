package com.jobautomation.userprofile.resume;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/master-resume")
public class MasterResumeController {

  public record SnapshotRequest(@Size(max = 200) String label, @Size(max = 255) String sourceFileName) {}

  private final MasterResumeService service;

  public MasterResumeController(MasterResumeService service) {
    this.service = service;
  }

  /** The current master resume, assembled live from the profile. */
  @GetMapping
  public MasterResumeDocument get(@AuthenticationPrincipal Jwt jwt) {
    return service.assemble(jwt.getSubject());
  }

  @PostMapping("/snapshots")
  @ResponseStatus(HttpStatus.CREATED)
  public MasterResumeService.SnapshotSummary createSnapshot(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody(required = false) SnapshotRequest request) {
    SnapshotRequest r = request != null ? request : new SnapshotRequest(null, null);
    return service.createSnapshot(jwt.getSubject(), r.label(), r.sourceFileName());
  }

  @GetMapping("/snapshots")
  public List<MasterResumeService.SnapshotSummary> listSnapshots(@AuthenticationPrincipal Jwt jwt) {
    return service.listSnapshots(jwt.getSubject());
  }

  @GetMapping("/snapshots/{id}")
  public MasterResumeService.SnapshotDetail getSnapshot(@AuthenticationPrincipal Jwt jwt, @PathVariable String id) {
    return service.getSnapshot(jwt.getSubject(), id);
  }

  /** Replaces the entire profile with the given document (all or nothing). */
  @PostMapping("/import")
  public MasterResumeService.ImportResult importDocument(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody MasterResumeDocument document) {
    return service.importDocument(jwt.getSubject(), document);
  }
}
