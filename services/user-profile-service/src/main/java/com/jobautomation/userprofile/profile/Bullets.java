package com.jobautomation.userprofile.profile;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Merges a requested bullet list into the stored one while keeping the ids of unchanged bullets stable. */
final class Bullets {

  @FunctionalInterface
  interface Factory<B extends Bullet> {
    B create(String id, int position, String text);
  }

  private Bullets() {}

  /**
   * @param trustIds when true (import into an emptied profile) a bullet that carries an id keeps it;
   *     when false (normal edits) an unknown id is ignored and a fresh one is generated, so a client
   *     can never choose the primary key of a new row.
   */
  static <B extends Bullet> void merge(List<B> stored, List<Dtos.BulletDto> requested, boolean trustIds, Factory<B> factory) {
    List<Dtos.BulletDto> wanted = requested == null ? List.of() : requested;
    Map<String, B> byId = new HashMap<>();
    stored.forEach(b -> byId.put(b.getId(), b));

    List<B> result = new ArrayList<>();
    int position = 0;
    for (Dtos.BulletDto dto : wanted) {
      String text = dto.text().strip();
      B existing = dto.id() != null ? byId.get(dto.id()) : null;
      if (existing != null) {
        existing.update(position, text);
        result.add(existing);
      } else {
        result.add(factory.create(trustIds ? dto.id() : null, position, text));
      }
      position++;
    }
    stored.removeIf(b -> !result.contains(b));
    for (B bullet : result) {
      if (!stored.contains(bullet)) {
        stored.add(bullet);
      }
    }
    stored.sort(Comparator.comparingInt(Bullet::getPosition));
  }
}
