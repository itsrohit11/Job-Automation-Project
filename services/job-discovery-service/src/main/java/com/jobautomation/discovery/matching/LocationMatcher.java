package com.jobautomation.discovery.matching;

import com.jobautomation.discovery.sources.WorkMode;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * A location wish matches when all of its words appear in the job's location text: "Mumbai" matches
 * "Mumbai, Maharashtra, India"; "Remote India" matches "Remote - India" and "Bengaluru; Remote, India".
 * A job that is remote counts as containing the word "remote" even when its location text does not say so.
 * With no wishes every location passes.
 */
public final class LocationMatcher {

  private LocationMatcher() {}

  public static boolean matches(String jobLocation, WorkMode workMode, List<String> wishes) {
    if (wishes == null || wishes.isEmpty()) return true;
    Set<String> available = new HashSet<>(Text.tokens(jobLocation));
    if (workMode == WorkMode.REMOTE) available.add("remote");
    for (String wish : wishes) {
      List<String> needed = Text.tokens(wish);
      if (!needed.isEmpty() && available.containsAll(needed)) return true;
    }
    return false;
  }

  /** Work mode wishes; a job whose mode is unknown is never dropped for it (we cannot tell). */
  public static boolean workModeAllowed(WorkMode jobMode, List<String> wishes) {
    if (wishes == null || wishes.isEmpty() || jobMode == WorkMode.UNKNOWN) return true;
    return wishes.stream().anyMatch(w -> w.equalsIgnoreCase(jobMode.name()));
  }
}
