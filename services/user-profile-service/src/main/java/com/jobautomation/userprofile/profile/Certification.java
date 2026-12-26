package com.jobautomation.userprofile.profile;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.List;

@Entity
@Table(name = "certification")
public class Certification extends BaseEntity {

  @Column(name = "profile_id", nullable = false, length = 36)
  private String profileId;

  @Column(nullable = false, length = 200)
  private String name;

  @Column(length = 200)
  private String issuer;

  @Column(name = "issue_date")
  private LocalDate issueDate;

  @Column(name = "expiry_date")
  private LocalDate expiryDate;

  @Column(name = "credential_id", length = 200)
  private String credentialId;

  @Column(name = "credential_url", length = 300)
  private String credentialUrl;

  @Column(name = "sort_order", nullable = false)
  private int sortOrder;

  protected Certification() {}

  public Certification(String profileId, Dtos.CertificationDto dto) {
    super(dto.id());
    this.profileId = profileId;
    apply(dto);
  }

  public void apply(Dtos.CertificationDto dto) {
    List<String> errors = Rules.newErrors();
    Rules.dateRange(errors, "certification", dto.issueDate(), dto.expiryDate());
    Rules.throwIfAny(errors);
    this.name = dto.name().strip();
    this.issuer = Rules.clean(dto.issuer());
    this.issueDate = dto.issueDate();
    this.expiryDate = dto.expiryDate();
    this.credentialId = Rules.clean(dto.credentialId());
    this.credentialUrl = Rules.clean(dto.credentialUrl());
    this.sortOrder = dto.sortOrder() != null ? dto.sortOrder() : 0;
    touch();
  }

  public Dtos.CertificationDto toDto() {
    return new Dtos.CertificationDto(getId(), name, issuer, issueDate, expiryDate, credentialId, credentialUrl, sortOrder);
  }
}
