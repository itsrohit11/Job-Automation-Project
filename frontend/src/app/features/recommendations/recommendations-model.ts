import { WORK_MODE_LABELS } from '../../core/format';
import { MarkedJob } from '../../core/job-marks.service';
import { AnalysisSummary, JobSummary } from '../../core/models';

/** One line of the list: the analysis, completed with facts of the job that the analysis service does not know. */
export interface Row {
  readonly jobId: string;
  readonly title: string;
  readonly company: string;
  readonly score: number | null;
  readonly place: string;
  readonly job: JobSummary | null;
  /** When the job was found; the moment it was queued for analysis if the job itself is not known here. */
  readonly foundAt: string | null;
  /** Shown instead of the place when there is no score: "waiting", "failed: …". */
  readonly note: string;
}

export interface RowFilter {
  readonly text: string;
  readonly remote: boolean;
  readonly recent: boolean;
}

const DAY_MS = 86_400_000;

export function toRow(a: AnalysisSummary, job: JobSummary | undefined): Row {
  return {
    jobId: a.jobId,
    title: a.jobTitle ?? job?.title ?? 'Untitled job',
    company: a.companyName ?? job?.companyName ?? '',
    score: a.score,
    place: placeOf(job),
    job: job ?? null,
    foundAt: job?.firstSeenAt ?? a.createdAt,
    note: a.status === 'PENDING' ? 'Waiting to be analysed' : a.status === 'FAILED' ? `Failed: ${a.errorMessage ?? a.errorCode ?? 'unknown reason'}` : '',
  };
}

/** A shortlisted job. Its score is known only when it is among the analyses that are loaded. */
export function shortlistRow(m: MarkedJob, loaded: ReadonlyMap<string, Row>, job: JobSummary | undefined): Row {
  return loaded.get(m.jobId) ?? { jobId: m.jobId, title: m.title, company: m.company, score: null, place: placeOf(job), job: job ?? null, foundAt: job?.firstSeenAt ?? null, note: '' };
}

function placeOf(job: JobSummary | undefined): string {
  return [job?.location, WORK_MODE_LABELS[job?.workMode ?? 'UNKNOWN']].filter(Boolean).join(' · ');
}

export function filterRows(rows: readonly Row[], f: RowFilter, now = Date.now()): Row[] {
  const text = f.text.trim().toLowerCase();
  return rows.filter(
    (r) =>
      (!text || `${r.title} ${r.company} ${r.place}`.toLowerCase().includes(text)) &&
      (!f.remote || r.job?.workMode === 'REMOTE' || r.job?.workMode === 'HYBRID') &&
      (!f.recent || (r.foundAt !== null && now - Date.parse(r.foundAt) < DAY_MS)),
  );
}
