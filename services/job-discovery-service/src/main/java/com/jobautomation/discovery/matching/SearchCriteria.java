package com.jobautomation.discovery.matching;

import java.util.List;

/** The part of the user's preferences that the discovery run applies. */
public record SearchCriteria(
    List<String> roles,
    List<String> locations,
    List<String> workModes,
    List<String> requiredSkills,
    List<String> optionalSkills,
    List<String> excludedCompanies,
    List<String> excludedTitles,
    List<String> excludedKeywords,
    Integer postedWithinDays) {

  public SearchCriteria {
    roles = roles == null ? List.of() : List.copyOf(roles);
    locations = locations == null ? List.of() : List.copyOf(locations);
    workModes = workModes == null ? List.of() : List.copyOf(workModes);
    requiredSkills = requiredSkills == null ? List.of() : List.copyOf(requiredSkills);
    optionalSkills = optionalSkills == null ? List.of() : List.copyOf(optionalSkills);
    excludedCompanies = excludedCompanies == null ? List.of() : List.copyOf(excludedCompanies);
    excludedTitles = excludedTitles == null ? List.of() : List.copyOf(excludedTitles);
    excludedKeywords = excludedKeywords == null ? List.of() : List.copyOf(excludedKeywords);
  }
}
