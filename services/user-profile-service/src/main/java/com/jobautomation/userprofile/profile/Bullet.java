package com.jobautomation.userprofile.profile;

import jakarta.persistence.Column;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;
import java.util.UUID;

/** One verified statement under a job or project; tailoring may select and rephrase it, never invent one. */
@MappedSuperclass
public abstract class Bullet {

  @Id
  @Column(length = 36, nullable = false)
  private String id;

  @Column(nullable = false)
  private int position;

  @Column(nullable = false, length = 1000)
  private String text;

  protected Bullet() {}

  protected Bullet(String id, int position, String text) {
    this.id = id != null ? id : UUID.randomUUID().toString();
    this.position = position;
    this.text = text;
  }

  public void update(int position, String text) {
    this.position = position;
    this.text = text;
  }

  public String getId() {
    return id;
  }

  public int getPosition() {
    return position;
  }

  public String getText() {
    return text;
  }

  public Dtos.BulletDto toDto() {
    return new Dtos.BulletDto(id, text);
  }
}
