package com.jobautomation.discovery.matching;

/** Why a job was not kept. Counted per run and company so you can see what your filters do. */
public enum Rejection {
  ROLE,
  LOCATION,
  WORK_MODE,
  EXCLUDED_COMPANY,
  EXCLUDED_TITLE,
  EXCLUDED_KEYWORD,
  TOO_OLD,
  MISSING_SKILL
}
