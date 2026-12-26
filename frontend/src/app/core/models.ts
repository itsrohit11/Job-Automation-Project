/** Shapes of the user-profile-service API (see docs/API_DOCUMENTATION.md). Dates are ISO yyyy-MM-dd strings. */

export interface Bullet {
  id?: string | null;
  text: string;
}

export interface Profile {
  fullName: string | null;
  headline: string | null;
  email: string | null;
  phone: string | null;
  city: string | null;
  country: string | null;
  linkedinUrl: string | null;
  githubUrl: string | null;
  portfolioUrl: string | null;
  summary: string | null;
  noticePeriodDays: number | null;
}

export interface Education {
  id?: string;
  institution: string;
  degree: string;
  fieldOfStudy: string | null;
  startDate: string | null;
  endDate: string | null;
  grade: string | null;
  description: string | null;
  sortOrder?: number | null;
}

export interface Employment {
  id?: string;
  company: string;
  title: string;
  location: string | null;
  employmentType: string | null;
  startDate: string;
  endDate: string | null;
  current: boolean;
  summary: string | null;
  technologies: string | null;
  sortOrder?: number | null;
  bullets: Bullet[];
}

export interface Project {
  id?: string;
  name: string;
  role: string | null;
  url: string | null;
  startDate: string | null;
  endDate: string | null;
  summary: string | null;
  technologies: string | null;
  sortOrder?: number | null;
  bullets: Bullet[];
}

export interface Certification {
  id?: string;
  name: string;
  issuer: string | null;
  issueDate: string | null;
  expiryDate: string | null;
  credentialId: string | null;
  credentialUrl: string | null;
  sortOrder?: number | null;
}

export const SKILL_CATEGORIES = ['LANGUAGE', 'FRAMEWORK', 'DATABASE', 'CLOUD', 'DEVOPS', 'AI_ML', 'MESSAGING', 'TESTING', 'TOOL', 'OTHER'] as const;
export const PROFICIENCIES = ['BEGINNER', 'INTERMEDIATE', 'ADVANCED', 'EXPERT'] as const;
export type SkillCategory = (typeof SKILL_CATEGORIES)[number];
export type Proficiency = (typeof PROFICIENCIES)[number];

export interface Skill {
  id?: string;
  name: string;
  category: SkillCategory;
  proficiency: Proficiency;
  yearsExperience: number | null;
}

export interface MasterResumeDocument {
  generatedAt?: string;
  personal: Profile;
  education: Education[];
  employment: Employment[];
  projects: Project[];
  certifications: Certification[];
  skills: Skill[];
}

export interface SnapshotSummary {
  id: string;
  versionNumber: number;
  label: string | null;
  contentSha256: string;
  sourceFileName: string | null;
  createdAt: string;
}

export interface SnapshotDetail {
  summary: SnapshotSummary;
  document: MasterResumeDocument;
}

export interface ImportResult {
  education: number;
  employment: number;
  projects: number;
  certifications: number;
  skills: number;
}

export interface RolePreference {
  category: string;
  title: string;
  enabled: boolean;
}

export const WORK_MODES = ['REMOTE', 'HYBRID', 'ONSITE'] as const;

export interface Preferences {
  minSalary: number | null;
  maxSalary: number | null;
  salaryCurrency: string | null;
  minExperienceYears: number | null;
  maxExperienceYears: number | null;
  postedWithinDays: number | null;
  roles: RolePreference[];
  locations: string[];
  workModes: string[];
  requiredSkills: string[];
  optionalSkills: string[];
  companySizes: string[];
  companyTypes: string[];
  industries: string[];
  employmentTypes: string[];
  excludedCompanies: string[];
  excludedTitles: string[];
  excludedKeywords: string[];
}

export interface AuthTokens {
  accessToken: string;
  refreshToken: string;
  tokenType: string;
  expiresIn: number;
}

export interface UserInfo {
  id: string;
  username: string;
  role: string;
}

// ---- Phase 3: job discovery and scheduler ---------------------------------------------------------------------

export interface PageDto<T> {
  items: T[];
  page: number;
  size: number;
  totalItems: number;
  totalPages: number;
}

export type WorkModeValue = 'REMOTE' | 'HYBRID' | 'ONSITE' | 'UNKNOWN';
export type JobStatusValue = 'ACTIVE' | 'CLOSED';

export interface JobSummary {
  id: string;
  companyName: string;
  title: string;
  location: string | null;
  workMode: WorkModeValue;
  department: string | null;
  employmentType: string | null;
  applyUrl: string;
  postedAt: string | null;
  firstSeenAt: string;
  lastSeenAt: string;
  status: JobStatusValue;
  matchedRole: string | null;
  matchedSkills: string[];
}

export interface JobListingInfo {
  source: string;
  boardToken: string;
  externalId: string;
  url: string;
  lastSeenAt: string;
}

export interface JobDetail {
  job: JobSummary;
  description: string | null;
  companyId: string | null;
  closedAt: string | null;
  listings: JobListingInfo[];
}

export type SourceTypeValue = 'GREENHOUSE' | 'LEVER' | 'LEVER_EU' | 'WORKDAY';

export interface WatchlistEntry {
  id: string;
  name: string;
  sourceType: SourceTypeValue;
  sourceLabel: string;
  boardToken: string;
  enabled: boolean;
  notes: string | null;
  lastCheckedAt: string | null;
  lastStatus: 'OK' | 'FAILED' | null;
  lastError: string | null;
  lastJobCount: number | null;
}

export interface WatchlistCreate {
  boardUrl?: string | null;
  sourceType?: SourceTypeValue | null;
  boardToken?: string | null;
  name?: string | null;
  enabled?: boolean | null;
  notes?: string | null;
}

export type RunStatusValue = 'RUNNING' | 'SUCCEEDED' | 'PARTIAL' | 'FAILED' | 'SKIPPED' | 'REQUESTED' | 'TIMED_OUT';

export interface DiscoveryRunSummary {
  id: string;
  trigger: 'MANUAL' | 'SCHEDULED' | 'CATCHUP';
  status: RunStatusValue;
  correlationId: string | null;
  scheduleRunId: string | null;
  startedAt: string;
  finishedAt: string | null;
  durationMs: number | null;
  companiesTotal: number;
  companiesOk: number;
  companiesFailed: number;
  jobsFetched: number;
  jobsMatched: number;
  jobsNew: number;
  jobsUpdated: number;
  jobsClosed: number;
  message: string | null;
}

export interface DiscoveryRunSource {
  companyName: string;
  source: string;
  boardToken: string;
  status: 'OK' | 'FAILED';
  fetched: number;
  matched: number;
  newJobs: number;
  updatedJobs: number;
  closedJobs: number;
  rejected: string | null;
  message: string | null;
  durationMs: number | null;
}

export interface DiscoveryRunDetail {
  run: DiscoveryRunSummary;
  sources: DiscoveryRunSource[];
}

export interface SourceInfo {
  id: string;
  name: string;
  level: 'AUTOMATED' | 'PLANNED' | 'NOT_AUTOMATED';
  description: string;
}

export interface ScheduleView {
  id: string;
  name: string;
  runTimes: string[];
  timezone: string;
  enabled: boolean;
  catchUpHours: number;
  nextRunAt: string | null;
  updatedAt: string;
}

export interface ScheduleUpdate {
  runTimes: string[];
  timezone: string;
  enabled: boolean;
  catchUpHours: number;
}

export interface ScheduleRunView {
  id: string;
  scheduleId: string;
  slotAt: string | null;
  trigger: 'MANUAL' | 'SCHEDULED' | 'CATCHUP';
  status: RunStatusValue;
  requestedAt: string;
  finishedAt: string | null;
  correlationId: string | null;
  discoveryRunId: string | null;
  companiesOk: number | null;
  companiesFailed: number | null;
  jobsFetched: number | null;
  jobsMatched: number | null;
  jobsNew: number | null;
  message: string | null;
}

export interface JobQuery {
  q?: string;
  status?: 'ACTIVE' | 'CLOSED' | 'ALL';
  workMode?: string;
  companyId?: string;
  newSinceDays?: number;
  page?: number;
  size?: number;
  sort?: string;
}

// ---- AI analysis (Phase 4) -----------------------------------------------------------------------------
export type AnalysisStatusValue = 'PENDING' | 'DONE' | 'FAILED';
export type RecommendationValue = 'STRONG_MATCH' | 'CONSIDER' | 'SKIP';

export interface AnalysisSummary {
  id: string;
  jobId: string;
  jobTitle: string | null;
  companyName: string | null;
  status: AnalysisStatusValue;
  score: number | null;
  recommendation: RecommendationValue | null;
  attempts: number;
  errorCode: string | null;
  errorMessage: string | null;
  createdAt: string;
  completedAt: string | null;
}

export interface SkillEvidence {
  skill: string;
  evidence: 'STRONG' | 'PARTIAL' | 'NONE';
  candidateEvidence: string;
  /** false: the model claimed it, but your profile does not show it, so it was set to NONE. */
  verified: boolean;
}

export interface AnalysisResult {
  score: number;
  recommendation: RecommendationValue;
  summary: string;
  confidence: 'LOW' | 'MEDIUM' | 'HIGH';
  seniorityFit: 'UNDER' | 'MATCH' | 'OVER';
  yearsRequired: number;
  locationFit: 'MATCH' | 'MISMATCH' | 'UNKNOWN';
  requiredSkills: SkillEvidence[];
  niceToHave: SkillEvidence[];
  redFlags: string[];
  atsKeywords: string[];
  breakdown: Record<string, number>;
}

export interface AnalysisDetail {
  analysis: AnalysisSummary;
  applyUrl: string | null;
  modelId: string | null;
  promptVersion: string | null;
  result: AnalysisResult | null;
}

export interface AiUsage {
  period: string;
  spentUsd: number;
  budgetUsd: number;
  remainingUsd: number;
  calls: number;
  inputTokens: number;
  outputTokens: number;
  exhausted: boolean;
}

export interface AiStatus {
  apiHost: string;
  model: string;
  promptVersion: string;
  workerEnabled: boolean;
  paused: boolean;
  pausedReason: string | null;
  pausedUntil: string | null;
  pending: number;
  done: number;
  failed: number;
}

export interface AnalysisQuery {
  status?: AnalysisStatusValue | 'ALL';
  minScore?: number;
  sort?: string;
  page?: number;
  size?: number;
}
