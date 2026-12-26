import { IconName } from '../shared/icons';

/**
 * Single source of truth for the 17 planned screens (Prompt §6).
 * Used by the router and by the navigation so they can never drift apart.
 * `phase` is the roadmap phase in which the real screen is delivered (DECISION D-12:
 * screens are built alongside their backend phase). Until then a placeholder is shown.
 */
export interface FeatureEntry {
  readonly path: string;
  readonly title: string;
  readonly phase: number;
  readonly description: string;
  readonly implemented: boolean;
  /** Navigation icon. Every screen has its own, so screens can be told apart at a glance. */
  readonly icon: IconName;
  /** Navigation section. */
  readonly group: FeatureGroup;
}

export type FeatureGroup = 'overview' | 'jobs' | 'apply' | 'you' | 'settings';

/** Navigation sections, in display order. Each has its own accent colour for the icon tiles. */
export const FEATURE_GROUPS: readonly { readonly id: FeatureGroup; readonly label: string }[] = [
  { id: 'overview', label: 'Overview' },
  { id: 'jobs', label: 'Find jobs' },
  { id: 'apply', label: 'Apply' },
  { id: 'you', label: 'About you' },
  { id: 'settings', label: 'Settings' },
];

export const FEATURES: readonly FeatureEntry[] = [
  { path: 'dashboard', title: 'Dashboard', phase: 10, description: 'Daily and weekly metrics: jobs discovered, awaiting approval, applications, interviews, offers.', implemented: true, icon: 'space_dashboard', group: 'overview' },
  { path: 'job-discovery', title: 'Job Discovery', phase: 3, description: 'Discovered jobs with search, filters, sorting and pagination.', implemented: true, icon: 'travel_explore', group: 'jobs' },
  { path: 'recommendations', title: 'Recommendations', phase: 4, description: 'Jobs ranked by AI compatibility score with an explanation.', implemented: true, icon: 'wand_stars', group: 'jobs' },
  { path: 'job-details', title: 'Job Details', phase: 3, description: 'Full job description, summary, skill match and gaps.', implemented: true, icon: 'description', group: 'jobs' },
  { path: 'company-intelligence', title: 'Company Intelligence', phase: 5, description: 'Company research with source and date for every data point.', implemented: false, icon: 'domain', group: 'jobs' },
  { path: 'resumes', title: 'Resume Library', phase: 6, description: 'Master resume and job-specific resume versions with PDF preview.', implemented: false, icon: 'contact_page', group: 'apply' },
  { path: 'cover-letters', title: 'Cover Letter Library', phase: 6, description: 'Generated cover letter versions with PDF preview.', implemented: false, icon: 'mail', group: 'apply' },
  { path: 'approvals', title: 'Approval Center', phase: 7, description: 'Approve, reject or request changes for each job individually.', implemented: false, icon: 'task_alt', group: 'apply' },
  { path: 'applications', title: 'Application Tracker', phase: 9, description: 'Application status, interviews, assessments and offers.', implemented: false, icon: 'send', group: 'apply' },
  { path: 'profile', title: 'User Profile', phase: 2, description: 'Personal information, education, employment and projects.', implemented: true, icon: 'person', group: 'you' },
  { path: 'preferences', title: 'Job Preferences', phase: 2, description: 'Roles, locations, salary, work mode and exclusions.', implemented: true, icon: 'tune', group: 'you' },
  { path: 'skills', title: 'Technical Skills', phase: 2, description: 'Verified skills used for matching and resume tailoring.', implemented: true, icon: 'code', group: 'you' },
  { path: 'watchlist', title: 'Company Watchlist', phase: 3, description: 'Companies whose career pages are checked every run.', implemented: true, icon: 'apartment', group: 'jobs' },
  { path: 'notification-settings', title: 'Notification Settings', phase: 9, description: 'Email and in-app notification preferences.', implemented: false, icon: 'notifications', group: 'settings' },
  { path: 'integration-settings', title: 'Integration Settings', phase: 3, description: 'Job sources, Claude configuration and email settings. (Sources today; e-mail follows in Phase 9. The Claude key and the monthly cap are set in the .env file.)', implemented: true, icon: 'hub', group: 'settings' },
  { path: 'scheduler', title: 'Scheduler Configuration', phase: 3, description: 'Run times, manual runs and run history.', implemented: true, icon: 'schedule', group: 'settings' },
  { path: 'system-logs', title: 'System Logs', phase: 3, description: 'Execution history and diagnostics across services.', implemented: true, icon: 'receipt_long', group: 'settings' },
];

/**
 * Screens offered in the navigation. Screens that are not built yet are left out until they work (their address still
 * answers with an explanation). Job Details is left out because a job is opened from a list, never from a menu.
 */
export const NAV_FEATURES: readonly FeatureEntry[] = FEATURES.filter((f) => f.implemented && f.path !== 'job-details');
