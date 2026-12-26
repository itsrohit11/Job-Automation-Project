import { RunStatusValue } from './models';

/** Only http(s) links are ever opened from job data (which comes from outside and is untrusted). */
export function safeHttpUrl(url: string | null | undefined): string | null {
  if (!url) return null;
  try {
    const u = new URL(url);
    return u.protocol === 'https:' || u.protocol === 'http:' ? u.toString() : null;
  } catch {
    return null;
  }
}

export function formatDuration(ms: number | null | undefined): string {
  if (ms === null || ms === undefined) return '';
  if (ms < 1000) return `${ms} ms`;
  const s = Math.round(ms / 100) / 10;
  if (s < 60) return `${s} s`;
  const m = Math.floor(s / 60);
  return `${m} min ${Math.round(s - m * 60)} s`;
}

const REJECTION_LABELS: Record<string, string> = {
  ROLE: 'not one of your roles',
  LOCATION: 'wrong location',
  WORK_MODE: 'wrong work mode',
  EXCLUDED_COMPANY: 'excluded company',
  EXCLUDED_TITLE: 'excluded title',
  EXCLUDED_KEYWORD: 'excluded word',
  TOO_OLD: 'too old',
  MISSING_SKILL: 'none of your required skills',
};

/** "ROLE": 701, "LOCATION": 12  →  "701 not one of your roles, 12 wrong location". */
export function describeRejections(json: string | null | undefined): string {
  if (!json) return '';
  try {
    const parsed = JSON.parse(json) as Record<string, number>;
    return Object.entries(parsed)
      .sort((a, b) => b[1] - a[1])
      .map(([reason, count]) => `${count} ${REJECTION_LABELS[reason] ?? reason.toLowerCase()}`)
      .join(', ');
  } catch {
    return '';
  }
}

export type Tone = 'good' | 'warn' | 'bad' | 'neutral' | 'active';

export function runTone(status: RunStatusValue | string): Tone {
  switch (status) {
    case 'SUCCEEDED':
    case 'OK':
      return 'good';
    case 'PARTIAL':
    case 'SKIPPED':
      return 'warn';
    case 'FAILED':
    case 'TIMED_OUT':
      return 'bad';
    case 'RUNNING':
    case 'REQUESTED':
      return 'active';
    default:
      return 'neutral';
  }
}

export const RUN_STATUS_LABELS: Record<string, string> = {
  RUNNING: 'Running',
  REQUESTED: 'Waiting for answer',
  SUCCEEDED: 'Succeeded',
  PARTIAL: 'Partly succeeded',
  FAILED: 'Failed',
  SKIPPED: 'Skipped',
  TIMED_OUT: 'No answer',
};

export const TRIGGER_LABELS: Record<string, string> = { MANUAL: 'Manual', SCHEDULED: 'Scheduled', CATCHUP: 'Catch-up' };

/** Validates "HH:mm" (24-hour). */
export function isValidTime(value: string): boolean {
  return /^([01]\d|2[0-3]):[0-5]\d$/.test(value.trim());
}

export const WORK_MODE_LABELS: Record<string, string> = { REMOTE: 'Remote', HYBRID: 'Hybrid', ONSITE: 'On-site', UNKNOWN: '' };

/** A moment shown in a given IANA time zone, e.g. "Wed 4 Nov, 09:00". Falls back to the browser zone for an unknown name. */
export function formatInZone(iso: string | null | undefined, timeZone: string | null | undefined): string {
  if (!iso) return '';
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return '';
  const options: Intl.DateTimeFormatOptions = { weekday: 'short', day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit', hour12: false };
  try {
    return new Intl.DateTimeFormat('en-GB', { ...options, timeZone: timeZone ?? undefined }).format(date);
  } catch {
    return new Intl.DateTimeFormat('en-GB', options).format(date);
  }
}

/** Names of the time zones the browser knows (for the schedule's time-zone box). */
export function timeZoneNames(): string[] {
  const intl = Intl as unknown as { supportedValuesOf?: (key: string) => string[] };
  const all = intl.supportedValuesOf ? intl.supportedValuesOf('timeZone') : [];
  return all.length > 0 ? all : ['Asia/Kolkata', 'UTC', 'Europe/London', 'America/New_York'];
}

/** Colour group of a match score: the same cut-offs as the service (75 strong, 55 worth a look). */
export function scoreTone(score: number | null | undefined): 'good' | 'warn' | 'bad' | 'none' {
  if (score === null || score === undefined) return 'none';
  return score >= 75 ? 'good' : score >= 55 ? 'warn' : 'bad';
}

export const RECOMMENDATION_LABELS: Record<string, string> = { STRONG_MATCH: 'Strong match', CONSIDER: 'Worth a look', SKIP: 'Skip' };

/** US dollars with enough decimals for small amounts: "$0.0048", "$4.20". */
export function formatUsd(value: number | null | undefined): string {
  if (value === null || value === undefined || Number.isNaN(value)) return '';
  const digits = Math.abs(value) >= 1 ? 2 : 4;
  return `$${value.toFixed(digits)}`;
}

/** "just now", "45 min ago", "2 h ago", "3 d ago"; a date after 30 days. */
export function timeAgo(iso: string | null | undefined, now = Date.now()): string {
  const then = iso ? Date.parse(iso) : NaN;
  if (Number.isNaN(then)) return '';
  const minutes = Math.floor((now - then) / 60_000);
  if (minutes < 1) return 'just now';
  if (minutes < 60) return `${minutes} min ago`;
  const hours = Math.floor(minutes / 60);
  if (hours < 24) return `${hours} h ago`;
  const days = Math.floor(hours / 24);
  if (days <= 30) return `${days} d ago`;
  return new Intl.DateTimeFormat('en-GB', { day: 'numeric', month: 'short', year: 'numeric' }).format(then);
}

/** "Stripe" → "S", "Morgan Stanley" → "MS". */
export function companyInitials(name: string | null | undefined): string {
  const words = (name ?? '').split(/\s+/).filter(Boolean);
  return words.slice(0, 2).map((w) => w.charAt(0).toUpperCase()).join('') || '?';
}
